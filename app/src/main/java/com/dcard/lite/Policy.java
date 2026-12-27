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
        if (!trusted(url)) return false;
        URI u = URI.create(url);
        return "/native/callback".equals(u.getRawPath()) && u.getRawFragment() == null;
    }

    static boolean valid(String expected, String state, String redirect, String code) {
        return expected != null && !expected.isEmpty() && expected.equals(state)
                && code != null && !code.trim().isEmpty() && callback(redirect)
                && URI.create(redirect).getRawQuery() == null;
    }

    static int sample(int w, int h, int width) {
        int n = 1;
        while (w / n > Math.max(1, width) || h / n > 8192
                || (long)(w / n) * (h / n) > 4000000) n *= 2;
        return n;
    }
}
