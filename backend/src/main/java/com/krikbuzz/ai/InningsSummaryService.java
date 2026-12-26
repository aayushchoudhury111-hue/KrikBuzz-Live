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
 static List<String> highlights(List<BallEntity> ballsInInnings) {
  if(ballsInInnings.isEmpty()) return List.of();
  var innings=GameScorecard.innings(ballsInInnings.getFirst().innings,ballsInInnings);
  String top=innings.batting().stream().max(Comparator.comparingInt(GameScorecard.Batting::runs))
    .map(b->"Top scorer: "+b.name()+" made "+b.runs()+" runs from "+b.balls()+" balls.")
    .orElse("No batting figures recorded.");
  String best=innings.bowling().stream().max(Comparator.comparingInt(GameScorecard.Bowling::wickets)
    .thenComparingInt(b->-b.runs()))
    .map(b->"Best bowling figures: "+b.name()+", "+b.wickets()+" wickets for "+b.runs()+" runs.")
    .orElse("No bowling figures recorded.");
  String biggest=innings.overs().stream().max(Comparator.comparingInt(GameScorecard.Over::runs))
    .map(o->"Highest-scoring over: "+o.number()+", "+o.runs()+" runs.")
    .orElse("No overs recorded.");
  return List.of("Innings score: "+innings.runs()+"/"+innings.wickets()+". "+top,best,biggest);
 }
}
