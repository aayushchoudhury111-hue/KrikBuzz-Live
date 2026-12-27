package com.krikbuzz.push;

import java.security.Security;
import java.util.concurrent.TimeUnit;
import nl.martijndwars.webpush.Notification;
import nl.martijndwars.webpush.PushService;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.apache.http.util.EntityUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class WebPushSender {
    private static final Logger LOG=LoggerFactory.getLogger(WebPushSender.class);
    private final String publicKey;
    private final PushService service;

    public WebPushSender(@Value("${app.push.public-key:}") String publicKey,
                         @Value("${app.push.private-key:}") String privateKey,
                         @Value("${app.push.subject:}") String subject) {
        this.publicKey=publicKey;
        PushService configured=null;
        if (!publicKey.isBlank() && !privateKey.isBlank() && !subject.isBlank()) {
            try {
                Security.addProvider(new BouncyCastleProvider());
                configured=new PushService(publicKey,privateKey,subject);
            } catch (Exception e) {
                LOG.warn("Web push disabled: invalid VAPID configuration ({})",e.getClass().getSimpleName());
            }
        }
        service=configured;
    }
    public boolean enabled() { return service!=null; }
    public String publicKey() { return publicKey; }
    public int send(PushStore.Subscription sub,String payload) throws Exception {
        if (!enabled() || !PushConfiguration.endpointAllowed(sub.endpoint()))
            throw new IllegalArgumentException("Push unavailable");
        var notification=new Notification(sub.endpoint(),sub.p256dh(),sub.auth(),
                payload.getBytes(java.nio.charset.StandardCharsets.UTF_8),60);
        var future=service.sendAsync(notification);
        try {
            var response=future.get(10,TimeUnit.SECONDS);
            int status=response.getStatusLine().getStatusCode();
            EntityUtils.consumeQuietly(response.getEntity());
            return status;
        } finally { if (!future.isDone()) future.cancel(true); }
    }
}
