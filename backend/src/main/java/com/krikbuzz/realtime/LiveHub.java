package com.krikbuzz.realtime;

import tools.jackson.databind.ObjectMapper;
import com.krikbuzz.match.BallEntity;
import com.krikbuzz.match.BallRepository;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;

@Component
public class LiveHub extends TextWebSocketHandler implements MessageListener {
 private final BallRepository balls; private final ObjectMapper json; private final StringRedisTemplate redis; private final boolean redisEnabled;
 private final ConcurrentMap<String,Set<Client>> clients=new ConcurrentHashMap<>(); private final ConcurrentMap<String,Long> lastPing=new ConcurrentHashMap<>();
 private static final class Client{final WebSocketSession session;final Object lock=new Object();final long[] sent;final ArrayDeque<String> pending=new ArrayDeque<>();boolean buffering=true;Client(WebSocketSession s,long n){session=s;sent=new long[]{n};}}
 public LiveHub(BallRepository b,ObjectMapper j,StringRedisTemplate r,@Value("${app.redis.enabled:true}")boolean enabled){balls=b;json=j;redis=r;redisEnabled=enabled;}
 @Override public void afterConnectionEstablished(WebSocketSession raw)throws Exception{String id=param(raw.getUri().getQuery(),"matchId");if(id==null)id="demo";String s=param(raw.getUri().getQuery(),"since");long since=0;boolean replay=s!=null;if(replay)try{since=Long.parseLong(s);}catch(NumberFormatException ignored){}var c=new Client(new ConcurrentWebSocketSessionDecorator(raw,5000,65536),since);clients.computeIfAbsent(id,k->ConcurrentHashMap.newKeySet()).add(c);synchronized(c.lock){if(!replay){BallEntity latest=balls.findTopByMatchIdOrderBySeqDesc(id);c.sent[0]=latest==null?0:latest.seq;}else for(var b:balls.findByMatchIdAndSeqGreaterThanOrderBySeqAsc(id,since))sendSequenced(id,c,wire(b));while(!c.pending.isEmpty()){String payload=c.pending.removeFirst();Map<String,Object> event=json.readValue(payload,Map.class);if(event.get("seq") instanceof Number)sendSequenced(id,c,event);else sendText(c,payload);}c.buffering=false;} }
 @Override public void afterConnectionClosed(WebSocketSession s,CloseStatus status){clients.values().forEach(set->set.removeIf(c->c.session.getId().equals(s.getId())));}
 @Override public void handleMessage(WebSocketSession s,WebSocketMessage<?> m)throws Exception{if(m instanceof PongMessage)lastPing.put(s.getId(),System.currentTimeMillis());}
 public void publish(Map<String,Object> ball){String payload;try{payload=json.writeValueAsString(ball);}catch(Exception e){return;}if(redisEnabled){try{redis.convertAndSend("match:"+ball.get("matchId"),payload);}catch(Exception ignored){fanout(String.valueOf(ball.get("matchId")),payload);}}else fanout(String.valueOf(ball.get("matchId")),payload);}
 @Override public void onMessage(Message message,byte[] pattern){fanout(new String(message.getChannel()),new String(message.getBody()));}
 public void broadcast(String match,Map<String,Object> message){try{String payload=json.writeValueAsString(message);if(redisEnabled)redis.convertAndSend("match:"+match,payload);else fanout("match:"+match,payload);}catch(Exception ignored){}}
 private void fanout(String channel,String payload){String id=channel.startsWith("match:")?channel.substring(6):channel;for(Client c:clients.getOrDefault(id,Set.of()))try{synchronized(c.lock){if(c.buffering){if(c.pending.size()<2048)c.pending.addLast(payload);else close(c);continue;}Map<String,Object> m=json.readValue(payload,Map.class);if(m.get("seq") instanceof Number)sendSequenced(id,c,m);else sendText(c,payload);}}catch(Exception e){close(c);}}
 private void sendSequenced(String id,Client c,Map<String,Object> m)throws Exception{long n=((Number)m.get("seq")).longValue();if(n<=c.sent[0])return;if(n>c.sent[0]+1)for(var b:balls.findByMatchIdAndSeqGreaterThanOrderBySeqAsc(id,c.sent[0])){if(b.seq>=n)break;sendBallDirect(c,wire(b));}sendBallDirect(c,m);}
 private void sendBallDirect(Client c,Map<String,Object> m)throws Exception{long n=((Number)m.get("seq")).longValue();if(n<=c.sent[0])return;sendText(c,json.writeValueAsString(m));c.sent[0]=n;}
 private void sendText(Client c,String text)throws Exception{if(c.session.isOpen())c.session.sendMessage(new TextMessage(text));}
 private void close(Client c){try{c.session.close(CloseStatus.SESSION_NOT_RELIABLE);}catch(Exception ignored){}}
 public boolean hasClients(){return clients.values().stream().flatMap(Collection::stream).anyMatch(c->c.session.isOpen());}
 @Scheduled(fixedRate=20000) public void heartbeat(){String ping;try{ping=json.writeValueAsString(Map.of("type","ping"));}catch(Exception e){return;}for(var group:clients.values())for(Client c:group)try{synchronized(c.lock){sendText(c,ping);}}catch(Exception e){close(c);}}
 public Map<String,Object> wire(BallEntity b){Map<String,Object> ball=new LinkedHashMap<>();ball.put("type","ball");ball.put("seq",b.seq);ball.put("matchId",b.matchId);ball.put("game",b.game);ball.put("innings",b.innings);ball.put("over",b.overNo);ball.put("ballInOver",b.ballInOver);ball.put("striker",b.striker);ball.put("nonStriker",b.nonStriker);ball.put("bowler",b.bowler);ball.put("runsBat",b.runsBat);ball.put("extras",b.extras);ball.put("extraType",b.extraType);ball.put("legal",b.legal);ball.put("wicket",b.wicketType);ball.put("score",score(b));ball.put("commentary",b.commentary);ball.put("createdAt",b.createdAt.toString());return ball;}
 private Map<String,Object> score(BallEntity b){Map<String,Object> s=new HashMap<>();s.put("runs",b.runsTotal);s.put("wickets",b.wicketsTotal);s.put("legalBalls",b.legalBallsTotal);s.put("overs",b.legalBallsTotal/6+"."+b.legalBallsTotal%6);s.put("runRate",b.legalBallsTotal==0?0:Math.round(b.runsTotal*600.0/b.legalBallsTotal)/100.0);s.put("target",b.target);return s;}
 private String param(String q,String key){if(q==null)return null;for(String p:q.split("&")){String[] kv=p.split("=",2);if(kv.length==2&&kv[0].equals(key))return kv[1];}return null;}
}
