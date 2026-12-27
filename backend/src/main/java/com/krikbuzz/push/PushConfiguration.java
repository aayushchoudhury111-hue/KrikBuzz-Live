package com.krikbuzz.push;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;

public final class PushConfiguration {
    private PushConfiguration() {}
    public static boolean endpointAllowed(String endpoint) {
        try {
            URI uri=URI.create(endpoint);
            String host=uri.getHost();
            if (!"https".equalsIgnoreCase(uri.getScheme()) || host==null || uri.getUserInfo()!=null
                    || (uri.getPort()!=-1 && uri.getPort()!=443) || uri.getFragment()!=null) return false;
            host=host.toLowerCase(java.util.Locale.ROOT);
            return host.equals("fcm.googleapis.com") || host.equals("web.push.apple.com")
                    || host.endsWith(".push.services.mozilla.com") || host.endsWith(".notify.windows.com");
        } catch (RuntimeException e) { return false; }
    }
    public static boolean validKeys(String publicKey,String auth) {
        try {
            byte[] p=Base64.getUrlDecoder().decode(publicKey), a=Base64.getUrlDecoder().decode(auth);
            return p.length==65 && p[0]==4 && a.length==16;
        } catch (RuntimeException e) { return false; }
    }
    public static String hash(String endpoint) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(endpoint.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
