package com.krikbuzz.push;

import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

@Service
public class WicketPushService {
    private static final Logger LOG=LoggerFactory.getLogger(WicketPushService.class);
    private final PushStore store;
    private final WebPushSender sender;
    private final ObjectMapper json;
    public WicketPushService(PushStore store,WebPushSender sender,ObjectMapper json) {
        this.store=store; this.sender=sender; this.json=json;
    }
    public void send(String match,long seq) {
        if (!sender.enabled()) return;
        // The unique insert commits before network I/O. A second instance cannot send it again.
        if (!store.claim(match,seq)) return;
        String payload=json.writeValueAsString(Map.of("title","Wicket!","body","A wicket fell in the live match.",
                "matchId",match,"seq",seq));
        for (var sub:store.all()) {
            try {
                int status=sender.send(sub,payload);
                if (status==404 || status==410) store.expired(sub.hash());
                else if (status<200 || status>=300) LOG.warn("Wicket push returned HTTP {} for seq={}",status,seq);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt(); return;
            } catch (Exception e) {
                LOG.warn("Wicket push failed for seq={} ({})",seq,e.getClass().getSimpleName());
            }
        }
    }
}
