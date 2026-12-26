package com.krikbuzz.ai;
import static org.junit.jupiter.api.Assertions.*;
import com.krikbuzz.match.*;
import java.time.Duration;
import java.lang.reflect.*;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class AskServiceTest {
 @Test void suggestedCurrentPlayerQuestionsAreGroundedWithoutAProvider(){
  llm.available=false;
  assertEquals("At the crease: A. Rao and V. Iyer.",service.ask("demo","fan","Who are the current batters?").answer());
  assertEquals("Current bowler: M. Khan.",service.ask("demo","fan","Who is the current bowler?").answer());
  assertTrue(service.ask("demo","fan","What is the score?").grounded());
  assertTrue(service.ask("demo","fan","What is the current run rate?").grounded());
  assertEquals(0,llm.calls);
 }
 private static MatchEntity demoMatch(){var match=new MatchEntity("demo","Krikbuzz Live","Mumbai Meteors","Delhi Dynamos","LIVE");match.venueName="Meteors Cricket Ground, Mumbai";match.stadiumType="Open-air cricket ground";return match;}
 private MatchRepository matches;private MatchStateRepository states;private BallRepository balls;private FakeLlm llm;private AskService service;private MatchState state;
 @BeforeEach void setup(){state=new MatchState("demo");state.runs=37;state.wickets=2;state.legalBalls=30;matches=proxy(MatchRepository.class,(method,args)->method.getName().equals("findById")?Optional.of(demoMatch()):method.getName().equals("existsById"));states=proxy(MatchStateRepository.class,(method,args)->method.getName().equals("findById")?Optional.of(state):defaultValue(method));balls=proxy(BallRepository.class,(method,args)->method.getName().equals("findByMatchIdAndGameOrderBySeqAsc")?List.of():defaultValue(method));llm=new FakeLlm(true,"{\"intent\":\"UNSUPPORTED\",\"params\":{}}");service=new AskService(matches,states,balls,llm,new ObjectMapper());}
 @Test void keywordAnswersAreWrittenByJavaWithoutCallingModel(){var answer=service.ask("demo","fan@test.local","What is the score?");assertTrue(answer.grounded());assertEquals("Score: 37/2 in 5.0 overs.",answer.answer());assertEquals(0,llm.calls);}
 @Test void commonMatchQuestionsWorkWithoutAnLlm(){
  llm.available=false;
  assertEquals("Venue: Meteors Cricket Ground, Mumbai.",service.ask("demo","fan","Where is the match happening?").answer());
  assertEquals("Stadium type: Open-air cricket ground.",service.ask("demo","fan","What is the stadium type?").answer());
  assertEquals("At the crease: A. Rao and V. Iyer.",service.ask("demo","fan","Who is batting?").answer());
  assertEquals("Current bowler: M. Khan.",service.ask("demo","fan","Who is the baller?").answer());
  assertEquals(0,llm.calls);
 }
 @Test void unsupportedModelIntentReturnsUngroundedRefusal(){var answer=service.ask("demo","fan@test.local","Tell me a story about the moon");assertFalse(answer.grounded());assertEquals("I can't answer that from this match's data.",answer.answer());assertEquals(1,llm.calls);}
 @Test void missingProviderStillRefusesUnsupportedQuestion(){llm.available=false;var answer=service.ask("demo","fan@test.local","Tell me a prediction");assertFalse(answer.grounded());assertEquals(0,llm.calls);}
 @Test void contributionQuestionUsesTopScorerWithoutProvider(){BallEntity a=new BallEntity();a.striker="Asha";a.nonStriker="Bela";a.bowler="Chandra";a.innings=1;a.runsBat=6;BallEntity b=new BallEntity();b.striker="Bela";b.nonStriker="Asha";b.bowler="Chandra";b.innings=1;b.runsBat=1;BallRepository data=proxy(BallRepository.class,(m,args)->m.getName().equals("findByMatchIdAndGameOrderBySeqAsc")?List.of(a,b):defaultValue(m));llm.available=false;service=new AskService(matches,states,data,llm,new ObjectMapper());var answer=service.ask("demo","fan@test.local","Which batsman has contributed the most?");assertTrue(answer.grounded());assertTrue(answer.answer().contains("Asha, 6"));assertEquals(0,llm.calls);}
 @Test void acceptsFencedIntentWithExtraFieldsAndRefusesPredictions(){BallEntity b=new BallEntity();b.striker="Asha";b.nonStriker="Bela";b.bowler="Chandra";b.innings=1;b.runsBat=4;BallRepository data=proxy(BallRepository.class,(m,args)->m.getName().equals("findByMatchIdAndGameOrderBySeqAsc")?List.of(b):defaultValue(m));llm=new FakeLlm(true,"```json\n{\"intent\":\"TOP_SCORER\",\"params\":{},\"explanation\":\"ignored\"}\n```");service=new AskService(matches,states,data,llm,new ObjectMapper());assertTrue(service.ask("demo","fan@test.local","Identify the greatest batting contribution").grounded());assertEquals(Duration.ofSeconds(5),llm.timeout);assertFalse(service.ask("demo","fan@test.local","Who will win?").grounded());assertEquals(1,llm.calls);}
 private static Object defaultValue(Method method){Class<?> t=method.getReturnType();if(t==boolean.class)return false;if(t==long.class)return 0L;if(t==int.class)return 0;if(Optional.class.isAssignableFrom(t))return Optional.empty();if(List.class.isAssignableFrom(t))return List.of();return null;}
 private static <T>T proxy(Class<T> type,java.util.function.BiFunction<Method,Object[],Object> answer){Object instance=Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},(proxy,method,args)->{if(method.getDeclaringClass()==Object.class)return method.getName().equals("toString")?type.getSimpleName()+"Fake":null;return answer.apply(method,args);});return type.cast(instance);}
 private static final class FakeLlm implements LlmClient {boolean available;final String response;int calls;Duration timeout;FakeLlm(boolean a,String r){available=a;response=r;}public boolean available(){return available;}public Optional<String> complete(String system,String user,Duration timeout){calls++;this.timeout=timeout;return Optional.of(response);}}
}
