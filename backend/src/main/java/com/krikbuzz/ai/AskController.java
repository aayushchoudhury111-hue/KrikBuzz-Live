package com.krikbuzz.ai;
import org.springframework.http.HttpStatus; import org.springframework.security.core.Authentication; import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/matches/{id}/ask") public class AskController {private final AskService ask;public AskController(AskService a){ask=a;}public record Question(String question){}@PostMapping @ResponseStatus(HttpStatus.OK) AskService.Answer answer(@PathVariable String id,@RequestBody Question q,Authentication auth){return ask.ask(id,auth.getName(),q.question());}}
