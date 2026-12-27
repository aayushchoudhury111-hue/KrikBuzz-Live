package com.krikbuzz.ai;

import com.krikbuzz.match.*;
import com.krikbuzz.realtime.LiveHub;
import java.time.Duration;
import java.util.*;
import java.util.regex.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.ObjectMapper;

@Service
public class InningsSummaryService {
    private static final Logger LOG=LoggerFactory.getLogger(InningsSummaryService.class);
    private static final Pattern DIGITS=Pattern.compile("\\d+");
    private static final Set<String> WORDS=Set.of("innings","score","total","runs","run","wickets","wicket",
            "balls","ball","over","overs","top","scorer","best","bowling","figures","highest","scoring",
            "made","scored","faced","took","claimed","recorded","finished","led","with","for","from",
            "in","of","and","the","a","an","at","on","by","was","were","had","to");
    private record Fact(String text, Set<String> names, List<String> required) {}
    private final BallRepository balls;
    private final InningsSummaryRepository summaries;
    private final LiveHub hub;
    private final ObjectMapper json;
    private final LlmClient llm;
    private final CommentaryValidator validator;

    public InningsSummaryService(BallRepository balls, InningsSummaryRepository summaries, LiveHub hub,
                                ObjectMapper json, LlmClient llm, CommentaryValidator validator) {
        this.balls=balls; this.summaries=summaries; this.hub=hub; this.json=json;
        this.llm=llm; this.validator=validator;
    }

    @Async @Transactional
    public void generate(String match,int game,int innings) {
        var key=new InningsSummaryKey(match,game,innings);
        if(summaries.existsById(key))return;
        List<BallEntity> deliveries=balls.findByMatchIdAndGameOrderBySeqAsc(match,game)
                .stream().filter(b->b.innings==innings).toList();
        if(deliveries.isEmpty())return;
        List<String> output=summarize(deliveries);
        String text=String.join(" ",output);
        String highlightsJson;
        try { highlightsJson=json.writeValueAsString(output); }
        catch(Exception e) { highlightsJson="[]"; }
        summaries.save(new InningsSummary(match,game,innings,text,highlightsJson));
        List<String> published=List.copyOf(output);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() {
                hub.broadcast(match,Map.of("type","innings_summary","game",game,"innings",innings,
                        "text",text,"highlights",published));
            }
        });
    }

    List<String> summarize(List<BallEntity> deliveries) {
        return enhance(facts(deliveries));
    }

    private List<String> enhance(List<Fact> facts) {
        List<String> fallback=facts.stream().map(Fact::text).toList();
        if(!llm.available(LlmClient.Purpose.SUMMARY))return fallback;
        try {
            String raw=llm.complete(LlmClient.Purpose.SUMMARY,
                    "Rewrite each of the three cricket highlights concisely. Preserve every name, number and "
                    +"its meaning exactly. Add no facts. Return JSON {\"highlights\":[\"...\",\"...\",\"...\"]}.",
                    json.writeValueAsString(fallback),Duration.ofSeconds(8)).orElse("");
            var parsed=LlmJson.extract(raw,json,o->summaryArray(o)!=null);
            if(parsed.isEmpty())return fallback;
            List<?> lines=summaryArray(parsed.get());
            if(lines.size()!=facts.size())return fallback;
            List<String> result=new ArrayList<>();
            for(int i=0;i<facts.size();i++) {
                if(!(lines.get(i) instanceof String line) || !valid(line,facts.get(i))) {
                    LOG.warn("Rejected LLM innings summary highlight {}",i+1);
                    return fallback;
                }
                result.add(line.trim());
            }
            return List.copyOf(result);
        } catch(Exception e) {
            LOG.warn("Innings summary generation failed ({})",e.getClass().getSimpleName());
            return fallback;
        }
    }

    private static List<?> summaryArray(Object value) {
        if(value instanceof List<?> list && list.stream().allMatch(v->v instanceof String))return list;
        if(value instanceof Map<?,?> map && map.get("highlights") instanceof List<?> list
                && list.stream().allMatch(v->v instanceof String))return list;
        return null;
    }

    private boolean valid(String line,Fact fact) {
        String lower=line.toLowerCase(Locale.ROOT);
        if(fact.required().isEmpty())return lower.equals(fact.text().toLowerCase(Locale.ROOT));
        for(String name:fact.names())if(!lower.contains(name.toLowerCase(Locale.ROOT)))return false;
        for(String phrase:fact.required()) {
            String required=phrase.toLowerCase(Locale.ROOT);
            String pattern=Pattern.quote(required);
            if(required.startsWith("over: "))pattern="over\\s*:?\\s*"+Pattern.quote(required.substring(6));
            else if(required.endsWith(" balls"))pattern=Pattern.quote(required.substring(0,required.length()-1))+"s?";
            else if(required.endsWith(" runs") || required.endsWith(" wickets"))
                pattern=Pattern.quote(required.substring(0,required.length()-1))+"s?";
            if(!Pattern.compile("(?<![a-z0-9])"+pattern+"(?![a-z0-9])").matcher(lower).find())return false;
        }
        if(!digits(line).equals(digits(fact.text())))return false;
        Set<Integer> numbers=new HashSet<>();
        for(String n:digits(fact.text()))try { numbers.add(Integer.parseInt(n)); }
        catch(NumberFormatException e) { return false; }
        if(validator.validateSummaryLine(lower,numbers,fact.names()).isEmpty())return false;
        String remainder=lower;
        for(String name:fact.names())remainder=remainder.replace(name.toLowerCase(Locale.ROOT),"");
        Matcher words=Pattern.compile("[\\p{L}]+").matcher(remainder);
        while(words.find())if(!WORDS.contains(words.group()))return false;
        return true;
    }
    private static List<String> digits(String text) {
        return DIGITS.matcher(text).results().map(MatchResult::group).toList();
    }
    static List<String> highlights(List<BallEntity> balls) {
        return facts(balls).stream().map(Fact::text).toList();
    }
    private static List<Fact> facts(List<BallEntity> balls) {
        if(balls.isEmpty())return List.of();
        var innings=GameScorecard.innings(balls.getFirst().innings,balls);
        String score=innings.runs()+"/"+innings.wickets();
        Fact top=innings.batting().stream().max(Comparator.comparingInt(GameScorecard.Batting::runs))
                .map(b->new Fact("Innings score: "+score+". Top scorer: "+b.name()+" made "+b.runs()
                        +" runs from "+b.balls()+" balls.",Set.of(b.name()),
                        List.of(score,b.runs()+" runs",b.balls()+" balls")))
                .orElse(new Fact("Innings score: "+score+". No batting figures recorded.",Set.of(),List.of()));
        Fact best=innings.bowling().stream().max(Comparator.comparingInt(GameScorecard.Bowling::wickets)
                        .thenComparingInt(b->-b.runs()))
                .map(b->new Fact("Best bowling figures: "+b.name()+", "+b.wickets()+" wickets for "+b.runs()
                        +" runs.",Set.of(b.name()),List.of(b.wickets()+" wickets",b.runs()+" runs")))
                .orElse(new Fact("No bowling figures recorded.",Set.of(),List.of()));
        Fact biggest=innings.overs().stream().max(Comparator.comparingInt(GameScorecard.Over::runs))
                .map(o->new Fact("Highest-scoring over: "+o.number()+", "+o.runs()+" runs.",Set.of(),
                        List.of("over: "+o.number(),o.runs()+" runs")))
                .orElse(new Fact("No overs recorded.",Set.of(),List.of()));
        return List.of(top,best,biggest);
    }
}
