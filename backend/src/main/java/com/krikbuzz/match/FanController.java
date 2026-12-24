package com.krikbuzz.match;
import java.util.Map; import org.springframework.http.HttpStatus; import org.springframework.security.core.Authentication; import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/matches/{id}") public class FanController {
 private final PredictionService predictions;private final ChatService chat;private final MatchRepository matches;
 public FanController(PredictionService p,ChatService c,MatchRepository m){predictions=p;chat=c;matches=m;}
 public record PredictionRequest(int innings,int over,String bucket){} public record ChatRequest(String text){}
 @PostMapping("/predictions") @ResponseStatus(HttpStatus.CREATED) Map<String,Object> predict(@PathVariable String id,@RequestBody PredictionRequest r,Authentication a){return predictions.place(id,a.getName(),r.innings(),r.over(),r.bucket());}
 @GetMapping("/leaderboard") Map<String,Object> leaderboard(@PathVariable String id){return predictions.leaderboard(id);}
 @GetMapping("/chat") Map<String,Object> messages(@PathVariable String id){return chat.list(id);}
 @PostMapping("/chat") @ResponseStatus(HttpStatus.CREATED) Map<String,Object> post(@PathVariable String id,@RequestBody ChatRequest r,Authentication a){return chat.post(id,a.getName(),r.text());}
}
