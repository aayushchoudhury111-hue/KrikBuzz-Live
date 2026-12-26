package com.krikbuzz.match;
import com.krikbuzz.sim.SimulatorService; import java.util.*; import org.springframework.http.HttpStatus; import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
@RestController @RequestMapping("/api") public class MatchController {private final MatchRepository matches;private final MatchStateRepository states;private final BallRepository balls;private final SimulatorService simulator;public MatchController(MatchRepository m,MatchStateRepository s,BallRepository b,SimulatorService sim){matches=m;states=s;balls=b;simulator=sim;}
 public record Score(int runs,int wickets,int legalBalls,String overs,double runRate,Integer target){}
 public record PredictionWindow(int game,int innings,int over,boolean open){}
 public record Scorecard(String id,String title,List<String> teams,String status,Score score,List<String> batters,List<String> bowlers,List<InningsFigures.Batter> battingFigures,List<InningsFigures.Bowler> bowlingFigures,List<Map<String,Object>> recentBalls,long lastSeq,int game,PredictionWindow predictionWindow){}
 @GetMapping("/health") Map<String,String> health(){return Map.of("status","ok");}
 @GetMapping("/matches") Map<String,Object> list(){return Map.of("matches",matches.findAll().stream().map(m->Map.of("id",m.id,"title",m.title,"teams",List.of(m.teamA,m.teamB),"status",m.status)).toList());}
 @GetMapping("/matches/{id}") @Transactional(readOnly=true)
 public Scorecard score(@PathVariable String id) {
  MatchEntity m=matches.findById(id).orElseThrow(()->new org.springframework.web.server.ResponseStatusException(HttpStatus.NOT_FOUND,"Match not found"));
  MatchState s=states.findById(id).orElseThrow(()->new org.springframework.web.server.ResponseStatusException(HttpStatus.NOT_FOUND,"Match not found"));
  List<BallEntity> inningsBalls=balls.findByMatchIdAndGameAndInningsOrderBySeqAsc(id,s.game,s.innings).stream().filter(b->b.seq<=s.lastSeq).toList();
  List<BallEntity> recent=balls.findTop20ByMatchIdOrderBySeqDesc(id).stream().filter(b->b.seq<=s.lastSeq).sorted(Comparator.comparingLong(b->b.seq)).toList();
  int openOver=inningsBalls.isEmpty()?1:inningsBalls.getLast().overNo+1;
  return new Scorecard(m.id,m.title,List.of(m.teamA,m.teamB),m.status,new Score(s.runs,s.wickets,s.legalBalls,(s.legalBalls/6)+"."+(s.legalBalls%6),s.legalBalls==0?0.0:Math.round(s.runs*600.0/s.legalBalls)/100.0,s.target),List.of(s.striker,s.nonStriker),List.of(s.bowler),InningsFigures.batting(inningsBalls),InningsFigures.bowling(inningsBalls),recent.stream().map(MatchController::wire).toList(),s.lastSeq,s.game,new PredictionWindow(s.game,s.innings,openOver,true));
 }
 @GetMapping("/matches/{id}/balls") Map<String,Object> ballList(@PathVariable String id,@RequestParam(defaultValue="0")long since){if(!matches.existsById(id))throw new org.springframework.web.server.ResponseStatusException(HttpStatus.NOT_FOUND,"Match not found");return Map.of("balls",balls.findByMatchIdAndSeqGreaterThanOrderBySeqAsc(id,since).stream().map(MatchController::wire).toList());}
 static Map<String,Object> wire(BallEntity b){Map<String,Object> score=new LinkedHashMap<>();score.put("runs",b.runsTotal);score.put("wickets",b.wicketsTotal);score.put("legalBalls",b.legalBallsTotal);score.put("overs",b.legalBallsTotal/6+"."+b.legalBallsTotal%6);score.put("runRate",b.legalBallsTotal==0?0:Math.round(b.runsTotal*600.0/b.legalBallsTotal)/100.0);score.put("target",b.target);Map<String,Object> ball=new LinkedHashMap<>();ball.put("type","ball");ball.put("seq",b.seq);ball.put("matchId",b.matchId);ball.put("game",b.game);ball.put("innings",b.innings);ball.put("over",b.overNo);ball.put("ballInOver",b.ballInOver);ball.put("striker",b.striker);ball.put("nonStriker",b.nonStriker);ball.put("bowler",b.bowler);ball.put("runsBat",b.runsBat);ball.put("extras",b.extras);ball.put("extraType",b.extraType);ball.put("legal",b.legal);ball.put("wicket",b.wicketType);ball.put("score",score);ball.put("commentary",b.commentary);ball.put("commentarySource",b.commentarySource);ball.put("createdAt",b.createdAt.toString());return ball;}
 public record SimRequest(String action,Integer count){} @PostMapping("/matches/{id}/simulate") Map<String,Object> simulate(@PathVariable String id,@RequestBody(required=false)SimRequest r){return simulator.simulate(id,r==null?null:r.action(),r==null?null:r.count());}
}
