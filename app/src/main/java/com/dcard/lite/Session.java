package com.dcard.lite;

import java.io.IOException;
import org.json.JSONObject;
import okhttp3.*;

final class Session {
    static final String UA = "Dcard-X-Android/8.249.1; DcardWebView; "
            + "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) "
            + "Version/4.0 Chrome/131.0.0.0 Mobile Safari/537.36 Mobile";
    static final String CLIENT_ID = "d3044064-d936-4fd9-ba91-86153a845d1f";
    static final String BASIC = "Basic ZDMwNDQwNjQtZDkzNi00ZmQ5LWJhOTEtODYxNTNhODQ1ZDFmOnV4Z2lZRHRuS1pUU0hSVmJVbVhjd0pOTHhYQmdURCsxQkxjRktiUU5aYjg9";
    static final String BASE = "https://www.dcard.tw/";
    static final MediaType JSON_TYPE = MediaType.get("application/json; charset=utf-8");
    static final String SCOPES = "member forum post";
    private final Vault vault;
    final OkHttpClient client;
    private final Object refresh = new Object();
    private volatile JSONObject current = new JSONObject();
    private volatile boolean closed;

    Session(Vault vault) {
        this.vault = vault;
        client = new OkHttpClient.Builder().followRedirects(false)
                .callTimeout(30, java.util.concurrent.TimeUnit.SECONDS).build();
    }

    void restore() {
        JSONObject data = vault.load();
        synchronized (this) { if (!closed) current = data; }
    }

    synchronized void close(boolean logout) {
        closed = true;
        current = new JSONObject();
        if (logout) vault.clear();
        client.dispatcher().cancelAll();
    }

    String access() { return current.optString("access_token", ""); }

    private void obtain(JSONObject body, String retained) throws Exception {
        if (closed) throw new IOException("会话已结束");
        Request request = new Request.Builder().url(BASE + "v2/oauth2/token")
                .header("Authorization", BASIC).header("User-Agent", UA)
                .post(RequestBody.create(body.toString(), JSON_TYPE)).build();
        try (Response r = client.newCall(request).execute()) {
            if (!r.isSuccessful()) {
                String reason = new JSONObjectSafe(r.body().string()).reason;
                if (r.code() == 401 || reason.equals("invalid_grant"))
                    throw new IOException("授权失效，请清除登录态后重新登录");
                throw new IOException("授权失败 HTTP " + r.code());
            }
            JSONObject o = new JSONObject(r.body().string());
            if (o.optString("access_token","").isEmpty() || o.isNull("access_token"))
                throw new IOException("缺少登录凭据");
            if (o.isNull("refresh_token") || o.optString("refresh_token").isEmpty())
                o.put("refresh_token", retained);
            o.put("expires_at", System.currentTimeMillis() + o.optLong("expires_in",900)*1000L);
            String blob = vault.seal(o);
            synchronized (this) {
                if (closed) throw new IOException("会话已结束");
                vault.put(blob);
                current = o;
            }
        }
    }

    private static final class JSONObjectSafe {
        String reason = "";
        JSONObjectSafe(String s) {
            try { reason = new JSONObject(s).optString("error"); }
            catch (Exception ignored) { }
        }
    }

    void exchange(String code, String verifier, String redirect) throws Exception {
        obtain(new JSONObject().put("grant_type","authorization_code").put("code",code)
                .put("code_verifier",verifier).put("redirect_uri",redirect), "");
    }

    private JSONObject tokens(JSONObject rejected) throws Exception {
        synchronized (refresh) {
            JSONObject o = current;
            if (closed) throw new IOException("会话已结束");
            if (rejected != null ? o != rejected :
                    o.optLong("expires_at") > System.currentTimeMillis()+60000) return o;
            String rt = o.optString("refresh_token","");
            if (rt.isEmpty()) throw new IOException("需要重新登录");
            obtain(new JSONObject().put("grant_type","refresh_token")
                    .put("refresh_token",rt).put("scope",SCOPES), rt);
            return current;
        }
    }

    String get(String path) throws Exception {
        JSONObject rejected = null;
        for (int attempt=0; attempt<2; attempt++) {
            JSONObject t = tokens(rejected);
            Request req = new Request.Builder().url(BASE + path).header("User-Agent",UA)
                    .header("Accept","application/json")
                    .header("Authorization","Bearer " + t.getString("access_token")).build();
            try (Response r = client.newCall(req).execute()) {
                if (r.code() == 200) return r.body().string();
                if (r.code() != 401) throw new IOException("HTTP " + r.code());
                rejected = t;
            }
        }
        throw new IOException("登录已失效，请重新登录");
    }
}
