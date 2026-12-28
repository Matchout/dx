package com.dcard.lite;

import java.util.regex.Pattern;

/** One request only. No headers, token refresh bodies, or persistent logs. */
final class FeedDiagnostic {
    private static final Pattern SECRET = Pattern.compile(
            "(?i)(\"(?:access[_-]?token|refresh[_-]?token|id[_-]?token|token|authorization|cookie|set-cookie|password|client_secret)\"\\s*:\\s*\")[^\"]*");
    private final String prefix;
    private String value;

    FeedDiagnostic(String boardPath) {
        prefix = boardPath == null ? "" : boardPath + " → ";
    }

    void response(int code, String body) {
        int end = Math.min(4000, body.length());
        if (end < body.length() && Character.isHighSurrogate(body.charAt(end - 1))) end--;
        String preview = SECRET.matcher(body.substring(0, end)).replaceAll("$1***");
        value = prefix + "HTTP " + code + " " + preview + (end < body.length() ? "…" : "");
    }

    void failure(Exception error) { value = result(error); }

    String result(Exception error) {
        if (value != null) return value;
        return prefix + "ERR " + (error == null ? "Unknown" : error.getClass().getSimpleName());
    }
}
