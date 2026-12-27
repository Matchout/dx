package com.dcard.lite;

import java.net.URI;
import java.util.Set;

final class Policy {
    static final Set<String> ORIGINS = new java.util.HashSet<>(java.util.Arrays.asList("https://id.dcard.tw", "https://www.dcard.tw"));
    static boolean trusted(String url) {
        try {
            URI u = URI.create(url);
            return "https".equals(u.getScheme()) && ORIGINS.contains("https://" + u.getRawAuthority());
        } catch (Exception bad) { return false; }
    }

    static boolean callback(String url) {
        if (!trusted(url) && !nativeCallback(url)) return false;
        if (nativeCallback(url)) return true;
        URI u = URI.create(url);
        return "/native/callback".equals(u.getRawPath()) && u.getRawFragment() == null;
    }

    private static boolean nativeCallback(String url) {
        try {
            URI u = URI.create(url);
            return "dcard".equals(u.getScheme()) && u.getRawFragment() == null &&
                    (("native".equals(u.getRawAuthority()) && "/callback".equals(u.getRawPath())) ||
                     (u.getRawAuthority() == null && "/native/callback".equals(u.getRawPath())));
        } catch (Exception e) { return false; }
    }

    static boolean valid(String expected, String state, String redirect, String code) {
        return expected != null && !expected.isEmpty() && expected.equals(state)
                && code != null && !code.trim().isEmpty() && callback(redirect)
                && URI.create(redirect).getRawQuery() == null;
    }

    // A message redirect is sent to the token endpoint as opaque data, never opened.
    static boolean bridgeRedirect(String redirect) {
        if (redirect == null || redirect.length() > 2048) return false;
        if (redirect.isEmpty()) return true;
        try {
            URI u = URI.create(redirect);
            return u.getRawFragment() == null && u.getRawUserInfo() == null &&
                    (trusted(redirect) || "dcard".equals(u.getScheme()));
        } catch (Exception bad) { return false; }
    }

    static boolean bridgeState(String expected, String supplied, boolean trustedMain) {
        return trustedMain && expected != null && !expected.isEmpty()
                && (supplied == null || supplied.isEmpty() || expected.equals(supplied));
    }

    static boolean loginPage(String url) {
        if (trusted(url)) return true;
        try {
            URI u = URI.create(url);
            if (!"https".equals(u.getScheme())) return false;
            String host = u.getRawAuthority();
            return "accounts.google.com".equals(host) || "appleid.apple.com".equals(host)
                    || "www.facebook.com".equals(host) || "m.facebook.com".equals(host)
                    || "access.line.me".equals(host);
        } catch (Exception bad) { return false; }
    }

    static int sample(int w, int h, int width) {
        int n = 1;
        while (w / n > Math.max(1, width) || h / n > 8192
                || (long)(w / n) * (h / n) > 4000000) n *= 2;
        return n;
    }
}
