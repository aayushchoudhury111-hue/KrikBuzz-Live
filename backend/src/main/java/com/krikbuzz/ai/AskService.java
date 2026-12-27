package com.krikbuzz.ai;

import com.krikbuzz.match.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AskService {
 public record Choice(String intent, Map<String,Object> params) {}
 public record Answer(String answer, boolean grounded) {}
 private static final String UNSUPPORTED="I don't have enough information to answer that. I can help with the score, batters, bowlers, captains, wicketkeepers, venue and recorded match statistics.";
 private final MatchRepository matches;
 private final MatchStateRepository states;
 private final BallRepository balls;
 private final AskIntentAssistant intentAssistant;
 private final Map<String,ArrayDeque<Long>> limits=new ConcurrentHashMap<>();

 public AskService(MatchRepository matches, MatchStateRepository states, BallRepository balls) {
  this(matches,states,balls,null);
 }
 @Autowired
 public AskService(MatchRepository matches, MatchStateRepository states, BallRepository balls, AskIntentAssistant intentAssistant) {
  this.matches=matches; this.states=states; this.balls=balls; this.intentAssistant=intentAssistant;
 }
 public Answer ask(String match,String user,String question) {
  HindiQuestions.Language language=HindiQuestions.language(question);
  return HindiQuestions.localize(askInternal(match,user,question,language),language);
 }
 private Answer askInternal(String match,String user,String question,HindiQuestions.Language language) {
  if(question==null||question.isBlank()||question.length()>300)
   throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Question must be 1-300 characters");
  if(!matches.existsById(match)) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Match not found");
  rateLimit(user);
  boolean english=language==HindiQuestions.Language.ENGLISH;
  if(!english && HindiQuestions.prediction(question))return unsupported();
  Choice choice=english?MatchQuestionResolver.resolve(question,List.of()):HindiQuestions.resolve(question);
  if(!english && choice==null && intentAssistant!=null)choice=intentAssistant.resolveHindi(question);
  if(english && choice==null && intentAssistant!=null && !MatchQuestionResolver.mayAskForPlayerStats(question))
   choice=intentAssistant.resolve(question);
  if(choice==null && (!english || !MatchQuestionResolver.mayAskForPlayerStats(question))) return unsupported();
  MatchState state=states.findById(match).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Match not found"));
  switch(choice==null?"":choice.intent()) {
   case "TARGET": return target(state);
   case "CURRENT_OVER": return currentOver(state);
   case "MATCH_PROGRESS": return new Answer(target(state).answer()+" "+currentOver(state).answer(),true);
   case "RUNS_NEEDED": return runsNeeded(state);
   case "CURRENT_BATTERS": return new Answer("At the crease: "+state.striker+" and "+state.nonStriker+".",true);
   case "CURRENT_BOWLER": return new Answer("Current bowler: "+state.bowler+".",true);
   case "WICKETS_COUNT": return new Answer("Wickets: "+state.wickets+".",true);
   case "BATTING_TEAM", "BOWLING_TEAM", "TEAMS_IN_PLAY": {
    MatchEntity info=matches.findById(match).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Match not found"));
    // The simulator starts team A in innings 1 and team B in innings 2.
    if(state.innings!=1&&state.innings!=2)return new Answer("The current innings is unavailable.",false);
    String batting=state.innings==1?info.teamA:info.teamB;
    String bowling=state.innings==1?info.teamB:info.teamA;
    if(batting==null||bowling==null)return new Answer("Team information is unavailable.",false);
    return switch(choice.intent()) {
     case "BATTING_TEAM" -> new Answer("Batting team: "+batting+".",true);
     case "BOWLING_TEAM" -> new Answer("Bowling team: "+bowling+".",true);
     default -> new Answer("Batting: "+batting+". Bowling: "+bowling+".",true);
    };
   }
   case "STRIKER": return new Answer("On strike: "+state.striker+".",true);
   case "NON_STRIKER": return new Answer("Non-striker: "+state.nonStriker+".",true);
   case "CAPTAIN", "WICKETKEEPER": {
    MatchEntity info=matches.findById(match).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Match not found"));
    return roleAnswer(info,choice);
   }
   case "VENUE_DETAILS": {
    MatchEntity info=matches.findById(match).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Match not found"));
    List<String> details=new ArrayList<>();
    if(info.venueName!=null&&!info.venueName.isBlank())details.add("Venue: "+info.venueName);
    if(info.venueCity!=null&&!info.venueCity.isBlank())details.add("City: "+info.venueCity);
    if(info.stadiumType!=null&&!info.stadiumType.isBlank())details.add("Type: "+info.stadiumType);
    return details.isEmpty()?new Answer("Venue details are not recorded for this match.",false)
      :new Answer(String.join(". ",details)+".",true);
   }
   case "VENUE_CAPACITY": return new Answer("Stadium capacity is not recorded for this match.",false);
   case "PITCH": return new Answer("Pitch conditions are not recorded for this match.",false);
   case "VENUE", "VENUE_CITY", "STADIUM_TYPE": {
    MatchEntity info=matches.findById(match).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Match not found"));
    String value=switch(choice.intent()){case "VENUE"->info.venueName;case "VENUE_CITY"->info.venueCity;default->info.stadiumType;};
    String label=switch(choice.intent()){case "VENUE"->"Venue: ";case "VENUE_CITY"->"Venue city: ";default->"Stadium type: ";};
    return value==null||value.isBlank()?new Answer("Venue information is unavailable for this match.",false)
      :new Answer(label+value+".",true);
   }
   case "SCORE", "RUN_RATE", "REQUIRED_RATE": return answer(choice.intent(),choice.params(),state,List.of());
  }
  List<BallEntity> data=balls.findByMatchIdAndGameOrderBySeqAsc(match,state.game).stream()
    .filter(b->b.innings==state.innings && b.seq<=state.lastSeq).toList();
  if(choice==null) choice=MatchQuestionResolver.resolve(question,data);
  if(choice==null && intentAssistant!=null)choice=intentAssistant.resolve(question);
  if(choice==null) return unsupported();
  return answer(choice.intent(),choice.params(),state,data);
 }
 private Answer target(MatchState s) {
  return s.target==null?new Answer("No chase target has been set in this innings.",true)
    :new Answer("Target: "+s.target+" runs.",true);
 }
 private Answer currentOver(MatchState s) {
  int completed=s.legalBalls/6, balls=s.legalBalls%6;
  if(completed>=20)return new Answer("Innings complete: 20.0 overs bowled.",true);
  return new Answer("Current over: "+(completed+1)+" ("+completed+"."+balls+" overs completed).",true);
 }
 private Answer runsNeeded(MatchState s) {
  if(s.target==null)return target(s);
  return new Answer("Need "+Math.max(0,s.target-s.runs)+" runs from "+Math.max(0,120-s.legalBalls)+" balls.",true);
 }
 private Answer roleAnswer(MatchEntity match,Choice choice) {
  boolean captain=choice.intent().equals("CAPTAIN");
  String role=captain?"Captain":"Wicketkeeper";
  String a=captain?match.teamACaptain:match.teamAWicketkeeper;
  String b=captain?match.teamBCaptain:match.teamBWicketkeeper;
  Object requested=choice.params().get("team");
  if(requested instanceof String team) {
   if(team.equals("current")||team.equals("current match")) team="";
   if(!team.isBlank()) {
    boolean isA=matchesTeam(team,match.teamA),isB=matchesTeam(team,match.teamB);
    if(isA==isB)return new Answer("I couldn't identify that team in this match.",false);
    String name=isA?a:b,teamName=isA?match.teamA:match.teamB;
    return name==null||name.isBlank()?new Answer(role+" information is unavailable for "+teamName+".",false)
      :new Answer(teamName+" "+role.toLowerCase(Locale.ROOT)+": "+name+".",true);
   }
  }
  List<String> entries=new ArrayList<>();
  if(a!=null&&!a.isBlank())entries.add(match.teamA+": "+a);
  if(b!=null&&!b.isBlank())entries.add(match.teamB+": "+b);
  return entries.isEmpty()?new Answer(role+" information is unavailable for this match.",false)
    :new Answer(role+" — "+String.join("; ",entries)+".",true);
 }
 private boolean matchesTeam(String requested,String name) {
  if(name==null)return false;
  String team=name.toLowerCase(Locale.ROOT).trim();
  String query=requested.toLowerCase(Locale.ROOT).replaceFirst("^the ","").trim();
  return team.equals(query)||Arrays.asList(team.split("\\s+")).contains(query);
 }
 private void rateLimit(String user) {
  long now=System.currentTimeMillis();
  ArrayDeque<Long> q=limits.computeIfAbsent(user,k->new ArrayDeque<>());
  synchronized(q) {
   while(!q.isEmpty()&&q.peekFirst()<now-10_000)q.removeFirst();
   if(q.size()>=5)throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"RATE_LIMITED: wait before asking again");
   q.addLast(now);
  }
 }
 private Answer answer(String intent,Map<String,Object> p,MatchState state,List<BallEntity> data){return switch(intent){case "SCORE"->new Answer("Score: "+state.runs+"/"+state.wickets+" in "+state.legalBalls/6+"."+state.legalBalls%6+" overs.",true);case "RUN_RATE"->new Answer("Run rate: "+(state.legalBalls==0?"0.00":String.format(Locale.ROOT,"%.2f",state.runs*6.0/state.legalBalls))+".",true);case "REQUIRED_RATE"->state.target==null?new Answer("There is no target in this innings.",true):required(state);case "LAST_OVER"->overAnswer(data.stream().mapToInt(b->b.overNo).max().orElse(0),data);case "OVER_RUNS"->{Integer over=integer(p.get("over"));if(over==null||over<1||over>20)yield unsupported();yield overAnswer(over,data);}case "BOUNDARIES"->{long fours=data.stream().filter(b->b.runsBat==4).count(),sixes=data.stream().filter(b->b.runsBat==6).count();yield new Answer("Boundaries: "+fours+" fours and "+sixes+" sixes.",true);}case "EXTRAS"->{int extras=data.stream().mapToInt(b->b.extras).sum();yield new Answer("Extras: "+extras+" runs.",true);}case "TOP_SCORER"->topScorer(data);case "TOP_WICKET_TAKER"->topWickets(data);case "BATTER_STATS"->batter(p,data);case "BOWLER_STATS"->bowler(p,data);case "FALL_OF_WICKETS"->fallOfWickets(data,state);case "PARTNERSHIP"->partnership(data,state);default->unsupported();};}
 private Answer required(MatchState s){int needed=s.target-s.runs,ballsLeft=120-s.legalBalls;if(needed<=0)return new Answer("The target has been reached.",true);if(ballsLeft<=0)return new Answer("No legal balls remain.",true);return new Answer("Required run rate: "+String.format(Locale.ROOT,"%.2f",needed*6.0/ballsLeft)+".",true);}
 private Answer overAnswer(int over,List<BallEntity> data){if(over<1)return new Answer("No overs have been bowled yet.",true);int runs=data.stream().filter(b->b.overNo==over).mapToInt(b->b.runsBat+b.extras).sum();return new Answer("Over "+over+" produced "+runs+" runs.",true);}
 private Answer topScorer(List<BallEntity> data){Map<String,Integer> totals=new HashMap<>();data.forEach(b->totals.merge(b.striker,b.runsBat,Integer::sum));if(totals.isEmpty())return new Answer("No batter has scored yet.",true);int max=totals.values().stream().mapToInt(Integer::intValue).max().orElse(0);List<String> names=totals.entrySet().stream().filter(e->e.getValue()==max).map(Map.Entry::getKey).sorted().toList();return new Answer("Top scorer: "+String.join(" and ",names)+", "+max+(names.size()>1?" each.":"."),true);}
 private Answer topWickets(List<BallEntity> data){Map<String,Integer> totals=new HashMap<>();data.stream().filter(b->b.wicketType!=null&&!b.wicketType.equalsIgnoreCase("run out")).forEach(b->totals.merge(b.bowler,1,Integer::sum));if(totals.isEmpty())return new Answer(data.stream().anyMatch(b->b.wicketType!=null)?"No wickets credited to a bowler.":"No wickets recorded for a bowler.",true);int max=totals.values().stream().mapToInt(Integer::intValue).max().orElse(0);List<String> names=totals.entrySet().stream().filter(e->e.getValue()==max).map(Map.Entry::getKey).sorted().toList();return new Answer("Top wicket taker: "+String.join(" and ",names)+", "+max+(names.size()>1?" each.":"."),true);}
 private Answer batter(Map<String,Object> p,List<BallEntity> data){String name=playerParam(p,data);if(name==null)return unsupported();List<BallEntity> rows=data.stream().filter(b->b.striker.equalsIgnoreCase(name)).toList();int runs=rows.stream().mapToInt(b->b.runsBat).sum();long faced=rows.stream().filter(b->b.legal||"no-ball".equals(b.extraType)).count();return new Answer(name+": "+runs+" runs from "+faced+" balls.",true);}
 private Answer bowler(Map<String,Object> p,List<BallEntity> data){String name=playerParam(p,data);if(name==null)return unsupported();List<BallEntity> rows=data.stream().filter(b->b.bowler.equalsIgnoreCase(name)).toList();int conceded=rows.stream().mapToInt(b->b.runsBat+b.extras).sum();int wickets=(int)rows.stream().filter(b->b.wicketType!=null&&!b.wicketType.equalsIgnoreCase("run out")).count();return new Answer(name+": "+wickets+" wickets, "+conceded+" runs conceded.",true);}
 private Answer fallOfWickets(List<BallEntity> data,MatchState state){List<BallEntity> wickets=data.stream().filter(b->b.wicketType!=null).toList();if(wickets.isEmpty())return new Answer(state.wickets>0?"Wicket details are unavailable.":"No wickets yet.",state.wickets==0);List<String> entries=new ArrayList<>();for(int i=0;i<wickets.size();i++){BallEntity b=wickets.get(i);entries.add(b.runsTotal+"/"+(i+1)+" "+(b.playerOut==null?"":b.playerOut)+" ("+b.overNo+"."+b.ballInOver+")");}return new Answer("Fall of wickets: "+String.join("; ",entries)+".",true);}
 private Answer partnership(List<BallEntity> data,MatchState state){int last=data.stream().filter(b->b.wicketType!=null).mapToInt(data::indexOf).max().orElse(-1);int runs=data.subList(Math.max(0,last+1),data.size()).stream().mapToInt(b->b.runsBat+b.extras).sum();return new Answer("Current partnership: "+runs+" runs between "+state.striker+" and "+state.nonStriker+".",true);}
 private String playerParam(Map<String,Object> p,List<BallEntity> data){Object raw=p.getOrDefault("player",p.get("name"));if(!(raw instanceof String name))return null;return players(data).stream().filter(n->n.equalsIgnoreCase(name.trim())).findFirst().orElse(null);}
 private List<String> players(List<BallEntity> data){Set<String> names=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);for(BallEntity b:data){for(String n:new String[]{b.striker,b.nonStriker,b.bowler})if(n!=null)names.add(n);}return List.copyOf(names);}
 private Integer integer(Object o){if(o instanceof Number n)return n.intValue();if(o instanceof String s)try{return Integer.valueOf(s);}catch(NumberFormatException ignored){}return null;}
 private Answer unsupported(){return new Answer(UNSUPPORTED,false);}
}

