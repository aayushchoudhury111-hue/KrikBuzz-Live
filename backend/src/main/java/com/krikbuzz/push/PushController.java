package com.krikbuzz.push;

import com.krikbuzz.auth.UserRepository;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/push")
public class PushController {
    public record Keys(String p256dh,String auth) {}
    public record Subscribe(String endpoint,Keys keys) {}
    public record Unsubscribe(String endpoint) {}
    private final WebPushSender sender;
    private final PushStore store;
    private final UserRepository users;
    public PushController(WebPushSender sender,PushStore store,UserRepository users) {
        this.sender=sender; this.store=store; this.users=users;
    }
    @GetMapping("/config")
    public Map<String,Object> config() {
        return sender.enabled() ? Map.of("enabled",true,"publicKey",sender.publicKey()) : Map.of("enabled",false);
    }
    @PostMapping("/subscribe")
    public Map<String,Boolean> subscribe(Authentication auth,@RequestBody Subscribe body) {
        long user=userId(auth);
        if (!sender.enabled()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Push is unavailable");
        if (body==null || !PushConfiguration.endpointAllowed(body.endpoint()) || body.endpoint().length()>2048
                || body.keys()==null || !PushConfiguration.validKeys(body.keys().p256dh(),body.keys().auth()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid push subscription");
        String hash=PushConfiguration.hash(body.endpoint());
        if (!store.owns(user,hash) && store.count(user)>=5)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Subscription limit reached");
        store.save(user,new PushStore.Subscription(hash,body.endpoint(),body.keys().p256dh(),body.keys().auth()));
        return Map.of("subscribed",true);
    }
    @PostMapping("/unsubscribe")
    public Map<String,Boolean> unsubscribe(Authentication auth,@RequestBody Unsubscribe body) {
        long user=userId(auth);
        if (body==null || !PushConfiguration.endpointAllowed(body.endpoint()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid push subscription");
        store.remove(user,PushConfiguration.hash(body.endpoint()));
        return Map.of("subscribed",false);
    }
    private long userId(Authentication auth) {
        if (auth==null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Login required");
        return users.findByEmail(auth.getName()).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Login required")).id;
    }
}
