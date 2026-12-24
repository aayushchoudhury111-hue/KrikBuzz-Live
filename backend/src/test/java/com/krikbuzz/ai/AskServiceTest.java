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
 private MatchRepository matches;private MatchStateRepository states;private BallRepository balls;private FakeLlm llm;private AskService service;private MatchState state;
 @BeforeEach void setup(){state=new MatchState("demo");state.runs=37;state.wickets=2;state.legalBalls=30;matches=proxy(MatchRepository.class,(method,args)->method.getName().equals("existsById"));states=proxy(MatchStateRepository.class,(method,args)->method.getName().equals("findById")?Optional.of(state):defaultValue(method));balls=proxy(BallRepository.class,(method,args)->method.getName().equals("findByMatchIdAndGameOrderBySeqAsc")?List.of():defaultValue(method));llm=new FakeLlm(true,"{\"intent\":\"UNSUPPORTED\",\"params\":{}}");service=new AskService(matches,states,balls,llm,new ObjectMapper());}
 @Test void keywordAnswersAreWrittenByJavaWithoutCallingModel(){var answer=service.ask("demo","fan@test.local","What is the score?");assertTrue(answer.grounded());assertEquals("Score: 37/2 in 5.0 overs.",answer.answer());assertEquals(0,llm.calls);}
 @Test void unsupportedModelIntentReturnsUngroundedRefusal(){var answer=service.ask("demo","fan@test.local","Tell me a story about the moon");assertFalse(answer.grounded());assertEquals("I can't answer that from this match's data.",answer.answer());assertEquals(1,llm.calls);}
 @Test void missingProviderStillRefusesUnsupportedQuestion(){llm.available=false;var answer=service.ask("demo","fan@test.local","Tell me a prediction");assertFalse(answer.grounded());assertEquals(0,llm.calls);}
 private static Object defaultValue(Method method){Class<?> t=method.getReturnType();if(t==boolean.class)return false;if(t==long.class)return 0L;if(t==int.class)return 0;if(Optional.class.isAssignableFrom(t))return Optional.empty();if(List.class.isAssignableFrom(t))return List.of();return null;}
 private static <T>T proxy(Class<T> type,java.util.function.BiFunction<Method,Object[],Object> answer){Object instance=Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},(proxy,method,args)->{if(method.getDeclaringClass()==Object.class)return method.getName().equals("toString")?type.getSimpleName()+"Fake":null;return answer.apply(method,args);});return type.cast(instance);}
 private static final class FakeLlm implements LlmClient {boolean available;final String response;int calls;FakeLlm(boolean a,String r){available=a;response=r;}public boolean available(){return available;}public Optional<String> complete(String system,String user,Duration timeout){calls++;return Optional.of(response);}}
}
