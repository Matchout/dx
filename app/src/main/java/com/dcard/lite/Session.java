package com.dcard.lite;

import java.io.IOException;
import org.json.JSONObject;
import okhttp3.*;
import com.dcard.lite.LoginDiagnostic.*;

final class Session {
    static final String UA = "Dcard-X-Android/8.249.1; DcardWebView; "
            + "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) "
            + "Version/4.0 Chrome/131.0.0.0 Mobile Safari/537.36 Mobile";
    static final String CLIENT_ID = "d3044064-d936-4fd9-ba91-86153a845d1f";
    static final String BASE = "https://www.dcard.tw/";
    static final MediaType JSON_TYPE = MediaType.get("application/json; charset=utf-8");
    // Match the v2.0.15 native client profile for both token grants.
    private static final String BASIC = "Basic ZDMwNDQwNjQtZDkzNi00ZmQ5LWJhOTEtODYxNTNhODQ1ZDFmOnV4Z2lZRHRuS1pUU0hSVmJVbVhjd0pOTHhYQmdURCsxQkxjRktiUU5aYjg9";
    static final String SCOPES = "message message:group message:write message:private member member:write photo email email:write friend friend:write forum forum:write forum:subscribe forum:filter comment:write like match match:write notification report collection collection:write device device:write post post:write post:subscribe poll:write facebook persona persona:write phone phone:write phone:validate config:write config token:revoke facebook:validated admission:filled idcard:filled alumni:filled diploma:filled profile:filled university:filled nidcard:filled profile:validated university:validated nidcard:validated identity:filled identity:validated freshmen:upgraded freshmen:staled intro:filled intro:validated email:validated persona:subscribe idcard topic topic:subscribe feed:subscribe reaction downvote loginVerification loginVerification:verify graduate:queued graduate:accepted petition:signup creator zendesk:write jot:write jot:subscribe jot:react purchase blockingList blockingList:write filterKeyword filterKeyword:write";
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

    static Request tokenRequest(String json) {
        return new Request.Builder().url(BASE + "v2/oauth2/token")
                .header("Authorization", BASIC)
                .header("User-Agent", UA)
                .header("Accept", "application/json")
                .post(RequestBody.create(json, JSON_TYPE)).build();
    }

    private void obtain(JSONObject body, String retained) throws Exception {
        if (closed) throw new IOException("会话已结束");
        Request request = tokenRequest(body.toString());
        try (Response r = client.newCall(request).execute()) {
            String raw = r.body() == null ? "" : r.body().string();
            if (!r.isSuccessful()) {
                String reason = "";
                try { reason = new JSONObject(raw).optString("error"); }
                catch (org.json.JSONException ignored) {}
                throw new Failure(LoginDiagnostic.classify(reason), r.code());
            }
            JSONObject o;
            try { o = new JSONObject(raw); }
            catch (org.json.JSONException invalid) { throw new Failure(Stage.RESPONSE, r.code()); }
            if (o.optString("access_token","").isEmpty() || o.isNull("access_token"))
                throw new Failure(Stage.RESPONSE, r.code());
            if (o.isNull("refresh_token") || o.optString("refresh_token").isEmpty())
                o.put("refresh_token", retained);
            o.put("expires_at", System.currentTimeMillis() + o.optLong("expires_in",900)*1000L);
            String blob;
            try { blob = vault.seal(o); }
            catch (Exception error) { throw new Failure(Stage.STORE, 0); }
            synchronized (this) {
                if (closed) throw new IOException("会话已结束");
                try { vault.put(blob); }
                catch (RuntimeException error) { throw new Failure(Stage.STORE, 0); }
                current = o;
            }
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

    String get(String path, RequestScope scope) throws Exception {
        return get(path, scope, null);
    }

    String get(String path, RequestScope scope, FeedDiagnostic diagnostic) throws Exception {
        JSONObject rejected = null;
        for (int attempt=0; attempt<2; attempt++) {
            JSONObject t = tokens(rejected);
            Request req = new Request.Builder().url(BASE + path).header("User-Agent",UA)
                    .header("Accept","application/json")
                    .header("Authorization","Bearer " + t.getString("access_token")).build();
            try (Response r = scope.track(client.newCall(req)).execute()) {
                if (r.code() == 200) {
                    String body = r.body().string();
                    if (diagnostic != null) diagnostic.response(r.code(), body);
                    return body;
                }
                if (diagnostic != null && (r.code() != 401 || attempt == 1)) {
                    String body = "";
                    try { body = r.peekBody(16000L).string(); }
                    catch (IOException ignored) { }
                    diagnostic.response(r.code(), body);
                }
                if (r.code() != 401) throw new IOException("HTTP " + r.code());
                rejected = t;
            }
        }
        throw new IOException("登录已失效，请重新登录");
    }
}
