package com.krikbuzz.ai;

import com.krikbuzz.match.*;
import java.util.*;
import java.util.regex.*;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.ObjectMapper;

@Service
public class InningsSummaryService {
 private final BallRepository balls;private final InningsSummaryRepository summaries;private final com.krikbuzz.realtime.LiveHub hub;private final ObjectMapper json;
 public InningsSummaryService(BallRepository b,InningsSummaryRepository s,com.krikbuzz.realtime.LiveHub h,ObjectMapper j){balls=b;summaries=s;hub=h;json=j;}
 @Async @Transactional public void generate(String match,int game,int innings){var key=new InningsSummaryKey(match,game,innings);if(summaries.existsById(key))return;List<BallEntity> deliveries=balls.findByMatchIdAndGameOrderBySeqAsc(match,game).stream().filter(b->b.innings==innings).toList();if(deliveries.isEmpty())return;List<String> highlights=highlights(deliveries);List<String> output=highlights;
  List<String> finalHighlights=List.copyOf(output);String text=String.join(" ",finalHighlights);String highlightsJson;try{highlightsJson=json.writeValueAsString(finalHighlights);}catch(Exception e){highlightsJson="[]";}summaries.save(new InningsSummary(match,game,innings,text,highlightsJson));TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){@Override public void afterCommit(){hub.broadcast(match,Map.of("type","innings_summary","game",game,"innings",innings,"text",text,"highlights",finalHighlights));}});}
 private List<String> highlights(List<BallEntity> ballsInInnings){Map<String,Integer> scorers=new HashMap<>(),bowlerRuns=new HashMap<>(),bowlerWickets=new HashMap<>(),overs=new HashMap<>();for(BallEntity b:ballsInInnings){scorers.merge(b.striker,b.runsBat,Integer::sum);bowlerRuns.merge(b.bowler,b.runsBat+b.extras,Integer::sum);if(b.wicketType!=null&&!"run out".equalsIgnoreCase(b.wicketType))bowlerWickets.merge(b.bowler,1,Integer::sum);overs.merge(Integer.toString(b.overNo),b.runsBat+b.extras,Integer::sum);}String top=scorers.entrySet().stream().max(Map.Entry.comparingByValue()).map(e->"Top scorer: "+e.getKey()+" made "+e.getValue()+" runs.").orElse("Top scorer: no batter scored.");String best=bowlerRuns.keySet().stream().max(Comparator.<String>comparingInt(n->bowlerWickets.getOrDefault(n,0)).thenComparingInt(n->-bowlerRuns.getOrDefault(n,0))).map(n->"Best bowler: "+n+" took "+bowlerWickets.getOrDefault(n,0)+" wickets and conceded "+bowlerRuns.getOrDefault(n,0)+" runs.").orElse("Best bowler: no bowling figures are available.");String biggest=overs.entrySet().stream().max(Map.Entry.comparingByValue()).map(e->"Biggest over: over "+e.getKey()+" produced "+e.getValue()+" runs.").orElse("Biggest over: no over was completed.");return List.of(top,best,biggest);}
}
