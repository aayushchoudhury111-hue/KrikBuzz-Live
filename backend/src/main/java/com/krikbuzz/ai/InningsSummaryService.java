package com.krikbuzz.ai;

import com.krikbuzz.match.*;
import com.krikbuzz.realtime.LiveHub;
import java.time.Duration;
import java.util.*;
import java.util.regex.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

@Service
public class InningsSummaryService {
    private static final Logger LOG=LoggerFactory.getLogger(InningsSummaryService.class);
    private static final Pattern DIGITS=Pattern.compile("\\d+");
    private static final Set<String> WORDS=Set.of("innings","score","total","runs","run","wickets","wicket",
            "balls","ball","over","overs","top","scorer","best","bowling","figures","highest","scoring",
            "made","scored","faced","took","claimed","recorded","finished","led","with","for","from",
            "in","of","and","the","a","an","at","on","by","was","were","had","to","conceded");
    record Fact(String text, Set<String> names, String subject) {
        Fact(String text,Set<String> names) { this(text,names,null); }
    }
    public record SummaryView(int game,int innings,String summary,List<String> highlights,String source) {}
    record Output(String summary,List<String> highlights,String source) {}
    private final BallRepository balls;
    private final InningsSummaryRepository summaries;
    private final MatchRepository matches;
    private final LiveHub hub;
    private final ObjectMapper json;
    private final LlmClient llm;
    private final CommentaryValidator validator;

    @Autowired
    public InningsSummaryService(BallRepository balls,InningsSummaryRepository summaries,MatchRepository matches,
                                 LiveHub hub,ObjectMapper json,LlmClient llm,CommentaryValidator validator) {
        this.balls=balls; this.summaries=summaries; this.matches=matches; this.hub=hub;
        this.json=json; this.llm=llm; this.validator=validator;
    }

    @Async
    public void generate(String match,int game,int innings) {
        var key=new InningsSummaryKey(match,game,innings);
        if(summaries.existsById(key))return;
        List<BallEntity> deliveries=balls.findByMatchIdAndGameAndInningsOrderBySeqAsc(match,game,innings);
        if(deliveries.isEmpty())return;
        String team=matches.findById(match).map(m->innings==1?m.teamA:m.teamB).orElse(null);
        List<Fact> facts=facts(deliveries,team);
        Output fallback=computed(facts);
        try {
            // A short committed insert claims this innings across instances before any HTTP call.
            summaries.claim(match,game,innings,fallback.summary(),json.writeValueAsString(fallback.highlights()));
        } catch(DataIntegrityViolationException e) {
            if(summaries.existsById(key))return;
            throw e;
        }
        // No surrounding transaction. A crash leaves a readable computed summary.
        Output result=enhance(facts);
        if(!result.source().equals("computed"))
            summaries.updateResult(match,game,innings,result.summary(),json.writeValueAsString(result.highlights()),result.source());
        hub.broadcast(match,Map.of("type","innings_summary","game",game,"innings",innings,
                "text",result.summary(),"summary",result.summary(),"highlights",result.highlights(),"source",result.source()));
    }

    public List<SummaryView> stored(String match,int game) {
        return summaries.findByMatchIdAndGameBetweenOrderByGameDescInningsAsc(match,Math.max(1,game-1),game).stream().map(s->{
            List<String> highlights;
            try { highlights=Arrays.asList(json.readValue(s.highlights,String[].class)); }
            catch(RuntimeException e) { highlights=List.of(); }
            return new SummaryView(s.game,s.innings,s.text,highlights,s.source);
        }).toList();
    }

    /** A read-only preview or fallback from scorecard deliveries. No provider calls. */
    public static SummaryView computedHighlights(int game,int innings,List<BallEntity> deliveries) {
        Output result=computed(facts(deliveries,null));
        return new SummaryView(game,innings,result.summary(),result.highlights(),result.source());
    }

    Output summarize(List<BallEntity> deliveries) { return enhance(facts(deliveries,null)); }
    private static Output computed(List<Fact> facts) {
        List<String> lines=facts.stream().map(Fact::text).toList();
        return new Output(String.join(" ",lines),lines,"computed");
    }

    private Output enhance(List<Fact> facts) {
        Output fallback=computed(facts);
        if(facts.size()!=3 || !llm.available(LlmClient.Purpose.SUMMARY))return fallback;
        try {
            String raw=llm.complete(LlmClient.Purpose.SUMMARY,
                    "Return JSON only: {\"summary\":\"...\",\"highlights\":[\"...\",\"...\",\"...\"]}. "
                    +"Rephrase each of the three supplied facts in the same order, at most 20 words per highlight. "
                    +"Preserve names, numbers, their order and meaning. Add no facts. "
                    +"The summary must be the three highlights joined with spaces.",
                    json.writeValueAsString(fallback.highlights()),Duration.ofSeconds(8)).orElse("");
            var parsed=LlmJson.extract(raw,json,o->o instanceof Map<?,?> m
                    && m.get("summary") instanceof String && m.get("highlights") instanceof List<?>);
            if(parsed.isEmpty())return fallback;
            Map<?,?> object=(Map<?,?>)parsed.get();
            List<?> proposed=(List<?>)object.get("highlights");
            if(proposed.size()!=3)return fallback;
            List<String> accepted=new ArrayList<>();
            boolean allValid=true;
            for(int i=0;i<3;i++) {
                if(proposed.get(i) instanceof String line && valid(line,facts.get(i)))accepted.add(line.trim());
                else { accepted.add(facts.get(i).text()); allValid=false; }
            }
            // Requiring the validated highlights in order also validates the summary's
            // numbers and player associations across all three facts.
            String summary=(String)object.get("summary");
            boolean summaryValid=allValid && normalize(summary).equals(normalize(String.join(" ",accepted)));
            if(!summaryValid)
                summary=fallback.summary();
            else summary=summary.trim();
            return new Output(summary,List.copyOf(accepted),summaryValid ? "ai" :
                    accepted.equals(fallback.highlights()) ? "computed" : "mixed");
        } catch(Exception e) {
            LOG.warn("Innings summary generation failed ({})",e.getClass().getSimpleName());
            return fallback;
        }
    }
    private static String normalize(String text) { return text.trim().replaceAll("\\s+"," "); }
    private boolean valid(String line,Fact fact) {
        String lower=line.trim().toLowerCase(Locale.ROOT);
        if(fact.names().isEmpty() && !fact.text().matches(".*\\d.*"))
            return lower.equals(fact.text().toLowerCase(Locale.ROOT));
        for(String name:fact.names())if(!lower.contains(name.toLowerCase(Locale.ROOT)))return false;
        // Preserve number order, including repeated values, and bind each number
        // to its original unit. Each fact has its own allowed names and numbers.
        if(!digits(line).equals(digits(fact.text())))return false;
        Set<Integer> numbers=new HashSet<>();
        try { for(String n:digits(fact.text()))numbers.add(Integer.parseInt(n)); }
        catch(NumberFormatException e) { return false; }
        if(validator.validateSummaryLine(line,numbers,fact.names()).isEmpty())return false;
        if(fact.subject()!=null) {
            int name=lower.indexOf(fact.subject().toLowerCase(Locale.ROOT));
            String unit=fact.text().contains("Top scorer:")?"runs":"wickets";
            Matcher figure=Pattern.compile("\\b(\\d+) "+unit+"s?\\b").matcher(lower);
            if(name<0 || !figure.find(name+fact.subject().length())
                    || figure.start() - name > fact.subject().length()+25)return false;
        }
        for(String unit:List.of("runs","wickets","balls")) {
            Matcher required=Pattern.compile("(\\d+) "+unit+"\\b").matcher(fact.text().toLowerCase(Locale.ROOT));
            while(required.find())if(!Pattern.compile("(?<!\\d)"+required.group(1)+" "+unit+"?\\b")
                    .matcher(lower).find())return false;
        }
        String remainder=lower;
        for(String name:fact.names())remainder=remainder.replace(name.toLowerCase(Locale.ROOT),"");
        Matcher words=Pattern.compile("[\\p{L}]+").matcher(remainder);
        while(words.find())if(!WORDS.contains(words.group()))return false;
        // The score and over number must retain their cricket notation.
        if(fact.text().contains("/") && !lower.contains(fact.text().substring(fact.text().indexOf(": ")+2,
                fact.text().indexOf(". ")).toLowerCase(Locale.ROOT)))return false;
        if(fact.text().startsWith("Highest-scoring over:") &&
                !Pattern.compile("\\bover\\s*:?\\s*"+digits(fact.text()).getFirst()+"\\b").matcher(lower).find())return false;
        return true;
    }
    private static List<String> digits(String text) {
        return DIGITS.matcher(text).results().map(MatchResult::group).toList();
    }
    static List<String> highlights(List<BallEntity> balls) { return computed(facts(balls,null)).highlights(); }
    private static List<Fact> facts(List<BallEntity> balls,String team) {
        if(balls.isEmpty())return List.of();
        var innings=GameScorecard.innings(balls.getFirst().innings,balls);
        String score=innings.runs()+"/"+innings.wickets();
        String teamLabel=team==null||team.isBlank()?"":" ("+team+")";
        Fact top=innings.batting().stream().max(Comparator.comparingInt(GameScorecard.Batting::runs))
                .map(b->{
                    Set<String> names=new HashSet<>(); names.add(b.name());
                    if(!teamLabel.isEmpty())names.add(team);
                    return new Fact("Innings score: "+score+teamLabel+". Top scorer: "+b.name()+" made "+b.runs()
                            +" runs from "+b.balls()+" balls.",Set.copyOf(names),b.name());
                }).orElse(new Fact("Innings score: "+score+teamLabel+". No batting figures recorded.",
                        teamLabel.isEmpty()?Set.of():Set.of(team)));
        Fact best=innings.bowling().stream().max(Comparator.comparingInt(GameScorecard.Bowling::wickets)
                        .thenComparingInt(b->-b.runs()))
                .map(b->new Fact("Best bowling figures: "+b.name()+", "+b.wickets()+" wickets for "+b.runs()
                        +" runs.",Set.of(b.name()),b.name()))
                .orElse(new Fact("No bowling figures recorded.",Set.of()));
        Fact biggest=innings.overs().stream().max(Comparator.comparingInt(GameScorecard.Over::runs))
                .map(o->new Fact("Highest-scoring over: "+o.number()+", "+o.runs()+" runs.",Set.of()))
                .orElse(new Fact("No overs recorded.",Set.of()));
        return List.of(top,best,biggest);
    }
}
