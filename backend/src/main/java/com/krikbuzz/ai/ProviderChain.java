package com.krikbuzz.ai;

import java.net.URI;
import java.net.ConnectException;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class ProviderChain implements LlmClient {
 private record Provider(String base,String key,String model,String name) { boolean configured(){return key!=null&&!key.isBlank();} }
 public record Response(List<Choice> choices){}
 public record Choice(Message message){}
 public record Message(String content){}
 private final List<Provider> providers;private final ObjectMapper json;private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofMillis(1500)).build();private final Map<String,Long> cooldownUntil=new ConcurrentHashMap<>();
 public ProviderChain(ObjectMapper json,@Value("${app.llm.provider-1.base-url}")String b1,@Value("${app.llm.provider-1.key:}")String k1,@Value("${app.llm.provider-1.model}")String m1,@Value("${app.llm.provider-2.base-url}")String b2,@Value("${app.llm.provider-2.key:}")String k2,@Value("${app.llm.provider-2.model}")String m2){this.json=json;providers=List.of(new Provider(b1,k1,m1,"provider-1"),new Provider(b2,k2,m2,"provider-2"));}
 @Override public boolean available(){return providers.stream().anyMatch(Provider::configured);}
 @Override public Optional<String> complete(String system,String user,Duration timeout){long deadline=System.nanoTime()+timeout.toNanos();for(int i=0;i<providers.size();i++){Provider provider=providers.get(i);long left=deadline-System.nanoTime();if(left<=0)return Optional.empty();if(!provider.configured()||cooldownUntil.getOrDefault(provider.name,0L)>System.currentTimeMillis())continue;try{String body=json.writeValueAsString(Map.of("model",provider.model,"temperature",0.1,"max_tokens",600,"messages",List.of(Map.of("role","system","content",system),Map.of("role","user","content",user))));String endpoint=provider.base.endsWith("/")?provider.base+"chat/completions":provider.base+"/chat/completions";long attempt=Math.max(1,left/(providers.size()-i));var request=HttpRequest.newBuilder(URI.create(endpoint)).timeout(Duration.ofNanos(attempt)).header("Authorization","Bearer "+provider.key).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build();var response=http.send(request,HttpResponse.BodyHandlers.ofString());if(response.statusCode()==429){cooldownUntil.put(provider.name,System.currentTimeMillis()+30_000);continue;}if(response.statusCode()<200||response.statusCode()>=300)continue;Response decoded=json.readValue(response.body(),Response.class);if(decoded!=null&&decoded.choices()!=null&&!decoded.choices().isEmpty()&&decoded.choices().getFirst().message()!=null)return Optional.ofNullable(decoded.choices().getFirst().message().content());}catch(HttpTimeoutException|ConnectException e){cooldownUntil.put(provider.name,System.currentTimeMillis()+15_000);}catch(InterruptedException e){Thread.currentThread().interrupt();return Optional.empty();}catch(Exception ignored){}}return Optional.empty();}
}
