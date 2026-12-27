package com.krikbuzz.push;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WicketPushServiceTest {
    @ParameterizedTest
    @ValueSource(strings={"http://fcm.googleapis.com/a","https://localhost/a","https://fcm.googleapis.com.evil.test/a",
            "https://user@fcm.googleapis.com/a","https://127.0.0.1/a"})
    void rejectsUnsafeEndpoints(String endpoint) { assertFalse(PushConfiguration.endpointAllowed(endpoint)); }

    @Test void onlyOneInstanceClaimsAndExpiredSubscriptionsAreRemoved() throws Exception {
        var store=mock(PushStore.class); var sender=mock(WebPushSender.class);
        var sub=new PushStore.Subscription("hash","https://fcm.googleapis.com/a","key","auth");
        when(sender.enabled()).thenReturn(true);
        when(store.claim("demo",42)).thenReturn(true,false);
        when(store.all()).thenReturn(List.of(sub));
        when(sender.send(eq(sub),anyString())).thenReturn(410);
        var first=new WicketPushService(store,sender,new ObjectMapper());
        var second=new WicketPushService(store,sender,new ObjectMapper());
        first.send("demo",42); second.send("demo",42);
        verify(sender,times(1)).send(eq(sub),anyString());
        verify(store).expired("hash");
    }

    @Test void disabledPushDoesNotClaimOrSend() {
        var store=mock(PushStore.class); var sender=mock(WebPushSender.class);
        new WicketPushService(store,sender,new ObjectMapper()).send("demo",1);
        verifyNoInteractions(store);
    }
}
