package com.krikbuzz.push;

import java.security.*;
import java.security.interfaces.*;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;
import nl.martijndwars.webpush.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WebPushSenderTest {
    private static byte[] fixed(java.math.BigInteger value) {
        byte[] raw=value.toByteArray(), result=new byte[32];
        int size=Math.min(raw.length,32);
        System.arraycopy(raw,raw.length-size,result,32-size,size);
        return result;
    }
    private static String encode(byte[] data) { return Base64.getUrlEncoder().withoutPadding().encodeToString(data); }
    private static String publicKey(ECPublicKey key) {
        byte[] raw=new byte[65]; raw[0]=4;
        System.arraycopy(fixed(key.getW().getAffineX()),0,raw,1,32);
        System.arraycopy(fixed(key.getW().getAffineY()),0,raw,33,32);
        return encode(raw);
    }
    @Test void acceptsValidVapidAndPreparesEncryptedNotificationWithoutNetwork() throws Exception {
        var generator=KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        var keys=generator.generateKeyPair();
        String pub=publicKey((ECPublicKey)keys.getPublic());
        String priv=encode(fixed(((ECPrivateKey)keys.getPrivate()).getS()));
        assertTrue(new WebPushSender(pub,priv,"mailto:admin@example.com").enabled());
        var service=new PushService(pub,priv,"mailto:admin@example.com");
        byte[] auth=new byte[16]; new SecureRandom().nextBytes(auth);
        var notification=new Notification("https://fcm.googleapis.com/fcm/send/test",pub,encode(auth),"Wicket");
        var request=service.preparePost(notification,Encoding.AES128GCM);
        assertNotNull(request.getEntity());
    }
}
