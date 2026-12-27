package com.dcard.lite;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.method.LinkMovementMethod;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.util.Linkify;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.window.BackEvent;
import android.window.OnBackInvokedCallback;
import android.window.OnBackAnimationCallback;
import android.window.OnBackInvokedDispatcher;
import android.webkit.CookieManager;

import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.util.Locale;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

import static com.dcard.lite.Session.*;
import com.dcard.lite.LoginDiagnostic.Stage;
import java.util.concurrent.*;
import android.webkit.JavascriptInterface;
import com.bumptech.glide.Glide;
import com.bumptech.glide.RequestBuilder;
import android.graphics.drawable.Drawable;

public class MainActivity extends Activity {

    private static final int BG = 0xFFF2F4F8;
    private static final int SURFACE = 0xFFFFFFFF;
    private static final int PRIMARY = 0xFF1F6FEB;
    private static final int PRIMARY_SOFT = 0xFFEAF1FE;
    private static final int TEXT = 0xFF1A1D21;
    private static final int TEXT2 = 0xFF5F6672;
    private static final int LINE = 0xFFE3E7EE;
    private static final int TAB_BAR = 0xFFE7ECF5;

    private static final String[][] FORUMS = {
            {"funny", "有趣"}, {"talk", "閒聊"}, {"sex", "西斯"}, {"marvel", "靈異"},
            {"food", "美食"}, {"travel", "旅遊"}, {"music", "音樂"}, {"movie", "電影"},
            {"game", "遊戲"}, {"sport", "運動"}, {"stock", "股票"}, {"work", "工作"},
            {"relationship", "感情"}, {"makeup", "美妝"}, {"hairdressing", "髮型"},
            {"studyabroad", "留學"}, {"pet", "寵物"}, {"girl", "女孩"}, {"boy", "男孩"}
    };

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Deque<Runnable> nav = new ArrayDeque<>();
    private final OkHttpClient client = new OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build();

    private SharedPreferences prefs;
    private FrameLayout content;
    private WebView web;
    private TextView loginStatus;
    private final java.util.ArrayDeque<String> loginTrace = new java.util.ArrayDeque<>();
    private boolean pageFailed;
    private String verifier;
    private String authState;
    private boolean exchanged;
    private JSONArray subscribedCache;
    private Object backCallback;

    final ExecutorService io = Executors.newFixedThreadPool(4);
    private final ExecutorService media = Executors.newFixedThreadPool(2);
    private volatile Session session;
    private Vault vault;
    private int subsGeneration;

    private void disposeWeb() {
        if (web == null) return;
        web.removeJavascriptInterface("native");
        web.stopLoading();
        if (web.getParent() instanceof ViewGroup parent) parent.removeView(web);
        web.destroy();
        web = null;
        loginStatus = null;
        loginTrace.clear();
        authState = verifier = null;
    }

    @Override protected void onDestroy() {
        disposeWeb();
        if (session != null) session.close(false);
        client.dispatcher().cancelAll();
        io.shutdownNow();
        media.shutdownNow();
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);

        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        var bars = androidx.core.view.WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        bars.setAppearanceLightStatusBars(true);
        bars.setAppearanceLightNavigationBars(true);
        prefs = getSharedPreferences("dcard_lite", MODE_PRIVATE);
        content = new FrameLayout(this);
        content.setBackgroundColor(BG);
        setContentView(content);
        setupBackCallback();

        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(content, (v, insets) -> {
            var b = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars()
                    | androidx.core.view.WindowInsetsCompat.Type.displayCutout()
                    | androidx.core.view.WindowInsetsCompat.Type.ime());
            v.setPadding(b.left, b.top, b.right, b.bottom);
            return insets;
        });
        prefs.edit().remove("access_token").remove("refresh_token").remove("expires_at").apply();
        vault = new Vault(getSharedPreferences("credentials", MODE_PRIVATE));
        Session first = session = new Session(vault);
        io.execute(() -> {
            first.restore();
            ui.post(() -> {
                if (isDestroyed() || isFinishing()) return;
                if (first.access().isEmpty()) showLogin();
                else showMain();
            });
        });
    }

    @Override
    public void onBackPressed() {
        handleBack();
    }

    private void handleBack() {
        if (!nav.isEmpty()) {
            nav.pop().run();
            return;
        }
        finish();
    }

    private void setupBackCallback() {
        if (Build.VERSION.SDK_INT < 33) return;
        OnBackInvokedDispatcher d = getOnBackInvokedDispatcher();
        if (backCallback != null) {
            try {
                d.unregisterOnBackInvokedCallback((OnBackInvokedCallback) backCallback);
            } catch (Exception ignored) {
            }
            backCallback = null;
        }
        boolean anim = prefs.getBoolean("predictive_back", true);
        if (Build.VERSION.SDK_INT >= 34 && anim) {
            OnBackAnimationCallback acb =
                    new OnBackAnimationCallback() {
                        @Override
                        public void onBackStarted(BackEvent e) {
                        }

                        @Override
                        public void onBackProgressed(BackEvent e) {
                            try {
                                content.setTranslationX(e.getProgress() * content.getWidth() * 0.25f);
                            } catch (Exception ignored) {
                            }
                        }

                        @Override
                        public void onBackCancelled() {
                            content.setTranslationX(0f);
                        }

                        @Override
                        public void onBackInvoked() {
                            content.setTranslationX(0f);
                            handleBack();
                        }
                    };
            d.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, acb);
            backCallback = acb;
        } else {
            OnBackInvokedCallback cb = new OnBackInvokedCallback() {
                @Override
                public void onBackInvoked() {
                    handleBack();
                }
            };
            d.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb);
            backCallback = cb;
        }
    }

    private void goBack() {
        onBackPressed();
    }

    // ---------------- UI helpers ----------------

    private GradientDrawable rounded(int fill, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private GradientDrawable roundedStroke(int fill, int radiusDp, int strokeColor) {
        GradientDrawable g = rounded(fill, radiusDp);
        g.setStroke(dp(1), strokeColor);
        return g;
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(LINE);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
        return v;
    }

    private TextView pillButton(String text, int bg, int fg) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextSize(13);
        b.setTextColor(fg);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(14), dp(9), dp(14), dp(9));
        b.setBackground(rounded(bg, 20));
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    private LinearLayout toggleRow(String label, final String key, final boolean def) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, dp(4));
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(15);
        t.setTextColor(TEXT);
        row.addView(t, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView state = pillButton("", PRIMARY_SOFT, PRIMARY);
        final Runnable refresh = new Runnable() {
            @Override
            public void run() {
                boolean on = prefs.getBoolean(key, def);
                state.setText(on ? "开" : "关");
                state.setBackground(rounded(on ? PRIMARY : 0xFFE7ECF5, 20));
                state.setTextColor(on ? 0xFFFFFFFF : TEXT2);
            }
        };
        refresh.run();
        state.setOnClickListener(v -> {
            boolean on = prefs.getBoolean(key, def);
            prefs.edit().putBoolean(key, !on).apply();
            refresh.run();
            if ("predictive_back".equals(key)) setupBackCallback();
        });
        row.addView(state);
        return row;
    }

    LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(rounded(SURFACE, 14));
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        return c;
    }

    private void addCard(LinearLayout parent, LinearLayout card) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(12), dp(6), dp(12), dp(6));
        parent.addView(card, lp);
    }

    private TextView tabView(String label) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(14);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(9), 0, dp(9));
        return t;
    }

    private void styleTab(TextView t, boolean active) {
        if (active) {
            t.setBackground(rounded(SURFACE, 18));
            t.setTextColor(PRIMARY);
            t.setTypeface(Typeface.DEFAULT_BOLD);
        } else {
            t.setBackgroundColor(0x00000000);
            t.setTextColor(TEXT2);
            t.setTypeface(Typeface.DEFAULT);
        }
    }

    // ---------------- login ----------------

    private void showLogin() {
        nav.clear();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(20), dp(30), dp(20), dp(20));

        TextView logo = new TextView(this);
        logo.setText("Dcard Lite");
        logo.setTextSize(30);
        logo.setTextColor(PRIMARY);
        logo.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(logo);

        TextView sub = new TextView(this);
        sub.setText("轻量 · 登录后浏览");
        sub.setTextSize(13);
        sub.setTextColor(TEXT2);
        sub.setPadding(0, dp(4), 0, dp(18));
        root.addView(sub);

        loginStatus = new TextView(this);
        loginStatus.setTextSize(11);
        loginStatus.setTextColor(TEXT2);
        loginStatus.setTextIsSelectable(true);
        loginStatus.setText("登录中...");
        root.addView(loginStatus);

        TextView relogin = pillButton("重新登录", PRIMARY, 0xFFFFFFFF);
        relogin.setOnClickListener(v -> {
            disposeWeb();
            showLogin();
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.setMargins(0, dp(10), 0, dp(12));
        LinearLayout actions = new LinearLayout(this);
        actions.addView(relogin);
        TextView copy = pillButton("复制登录诊断", PRIMARY_SOFT, PRIMARY);
        LinearLayout.LayoutParams copyParams = new LinearLayout.LayoutParams(-2, -2);
        copyParams.leftMargin = dp(10);
        actions.addView(copy, copyParams);
        copy.setOnClickListener(v -> copyText("Dcard Lite · 登录诊断\n" + String.join("\n", loginTrace)));
        root.addView(actions, rlp);

        web = new WebView(this);
        web.setBackgroundColor(SURFACE);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        root.addView(web, wlp);

        content.removeAllViews();
        content.addView(root);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setUserAgentString(UA);
        CookieManager.getInstance().setAcceptCookie(true);

        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.addJavascriptInterface(new NativeBridge(web), "native");
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (view != web) return true;
                String target = request.getUrl().toString();
                if (request.isForMainFrame()) return intercept(target);
                return Policy.callback(target) && Policy.trusted(view.getUrl()) && intercept(target);
            }
            @Override public void onPageStarted(WebView view, String url, Bitmap icon) {
                if (view != web || intercept(url)) view.stopLoading();
            }
            @Override public void onPageFinished(WebView view, String url) {
                if (view == web && !exchanged && !pageFailed && Policy.loginPage(url))
                    report(Stage.READY);
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request,
                    android.webkit.WebResourceError error) {
                if (view == web && request.isForMainFrame() && !exchanged && !pageFailed)
                    report(Stage.WEB);
            }
            @Override public void onReceivedHttpError(WebView view, WebResourceRequest request,
                    android.webkit.WebResourceResponse response) {
                if (view == web && request.isForMainFrame() && !exchanged)
                    showDiagnostic(LoginDiagnostic.label(Stage.WEB, response.getStatusCode()));
            }
        });
        startAuthorize();
    }

    // v2.0.15 exposed a Java method called native.postMessage(String).
    // A bridge belongs to one WebView and does not expose any session data.
    public final class NativeBridge {
        private final WebView owner;
        NativeBridge(WebView owner) { this.owner = owner; }

        @JavascriptInterface
        public void postMessage(String raw) {
            if (raw == null || raw.length() > 65536) return;
            ui.post(() -> {
                if (owner != web || exchanged || isDestroyed() || isFinishing()) return;
                String page = owner.getUrl();
                if (!Policy.trusted(page)) return;
                try {
                    JSONObject o = new JSONObject(raw);
                    if (!"authorizationCode".equals(o.optString("type"))) return;
                    report(Stage.BRIDGE);
                    JSONObject payload = o.getJSONObject("payload");
                    String code = payload.optString("code", "");
                    String state = payload.isNull("state") ? "" : payload.optString("state");
                    String redirect = payload.isNull("redirect_uri") ? "" : payload.optString("redirect_uri");
                    if (payload.isNull("code") || code.trim().isEmpty() || !Policy.bridgeRedirect(redirect)) {
                        report(Stage.INVALID);
                        return;
                    }
                    if (!Policy.bridgeState(authState, state, true)) { report(Stage.STATE); return; }
                    if (state.isEmpty()) report(Stage.NO_STATE);
                    exchangeOnce(code, redirect);
                } catch (org.json.JSONException invalid) { report(Stage.INVALID); }
            });
        }
    }

    private boolean intercept(String url) {
        if (exchanged) return true;
        if (!Policy.loginPage(url) && !Policy.callback(url)) {
            report(Stage.NAV);
            return true;
        }
        if (!Policy.callback(url)) return false;
        Uri u = Uri.parse(url);
        report(Stage.URL);
        if (u.getQueryParameter("error") != null) { report(Stage.DENIED); return true; }
        if (u.getQueryParameters("state").size() != 1 || u.getQueryParameters("code").size() != 1) {
            report(Stage.INVALID);
            return true;
        }
        String code = u.getQueryParameter("code");
        String redirect = u.buildUpon().clearQuery().build().toString();
        if (!Policy.valid(authState, u.getQueryParameter("state"), redirect, code)) {
            report(Stage.STATE);
            return true;
        }
        exchangeOnce(code, redirect);
        return true;
    }

    private void exchangeOnce(String code, String redirect) {
        if (exchanged) return;
        exchanged = true;
        report(Stage.EXCHANGE);
        Session owner = session;
        String proof = verifier;
        io.execute(() -> {
            try {
                owner.exchange(code, proof, redirect);
                ui.post(() -> {
                    if (owner != session || isDestroyed() || isFinishing()) return;
                    disposeWeb();
                    showMain();
                });
            } catch (Exception error) {
                String safe = LoginDiagnostic.failure(error);
                ui.post(() -> {
                    if (owner == session && !isDestroyed()) showDiagnostic(safe);
                });
            }
        });
    }

    private void report(Stage stage) {
        showDiagnostic(stage.text);
    }

    // Main-thread only. No URLs, exception text, token responses or WebView data.
    private void showDiagnostic(String safe) {
        if (loginStatus == null) return;
        if (!safe.equals(loginTrace.peekLast())) {
            if (loginTrace.size() >= 12) loginTrace.removeFirst();
            loginTrace.addLast(safe);
        }
        pageFailed = !safe.equals(Stage.START.text) && !safe.equals(Stage.READY.text);
        loginStatus.setText(safe);
    }

    private void startAuthorize() {
        if (web == null) return;
        session.close(false);
        session = new Session(vault);
        loginTrace.clear();
        report(Stage.PREPARE);
        try {
            byte[] raw = new byte[64];
            new SecureRandom().nextBytes(raw);
            verifier = Base64.encodeToString(raw,
                    Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(verifier.getBytes(StandardCharsets.UTF_8));
            String challenge = Base64.encodeToString(digest,
                    Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
            authState = UUID.randomUUID().toString();
            String deviceId = UUID.randomUUID().toString();
            exchanged = false;
            String url = "https://id.dcard.tw/native/authorize"
                    + "?client_id=" + enc(CLIENT_ID)
                    + "&code_challenge=" + enc(challenge)
                    + "&device_id=" + enc(deviceId)
                    + "&mode=login"
                    + "&platform=android"
                    + "&region=TW"
                    + "&scope=" + enc(SCOPES)
                    + "&state=" + enc(authState)
                    + "&ui_locales=zh-TW"
                    + "&appsflyer_id=probe";
            report(Stage.START);
            web.loadUrl(url);
        } catch (Exception t) {
            report(Stage.INIT);
        }
    }

    private TextView chipForForum(final String alias, final String name) {
        TextView chip = new TextView(this);
        SpannableStringBuilder sb = new SpannableStringBuilder(name + "\n#" + alias);
        sb.setSpan(new RelativeSizeSpan(0.72f), name.length(), sb.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new ForegroundColorSpan(TEXT2), name.length(), sb.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        chip.setText(sb);
        chip.setTextSize(15);
        chip.setTextColor(TEXT);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(10), dp(12), dp(10), dp(12));
        chip.setBackground(roundedStroke(SURFACE, 14, LINE));
        chip.setOnClickListener(v -> openForum(alias, name));
        return chip;
    }

    private void loadSubscribedForums(final LinearLayout wrap) {
        Session owner = session;
        int ticket = ++subsGeneration;
        RequestScope scope = new RequestScope();
        scope.untilDetached(wrap);
        io.execute(() -> {
            JSONArray arr = null;
            String err = null;
            String[] paths = {
                    "v2/forums?subscribed=true&nsfw=true",
                    "v2/forums?subscribed=true",
                    "v2/forums?subscribed=true&country=TW&nsfw=true"
            };
            for (String p : paths) {
                try {
                    JSONArray a = new JSONArray(owner.get(p, scope));
                    arr = a;
                    if (a.length() > 0) break;
                } catch (Exception t) {
                    err = String.valueOf(t);
                }
            }
            final JSONArray out = arr;
            final String ferr = err;
            ui.post(() -> {
                if (isDestroyed() || session != owner || ticket != subsGeneration || !wrap.isAttachedToWindow()) return;
                if (out != null) subscribedCache = out;
                renderSubscribedForums(wrap, out, ferr);
            });
        });
    }

    private void renderSubscribedForums(LinearLayout wrap, JSONArray arr, String err) {
        wrap.removeAllViews();
        if (arr == null) {
            TextView tv = new TextView(this);
            tv.setText("追踪看板加载失败: " + cut(String.valueOf(err), 140));
            tv.setTextSize(12);
            tv.setTextColor(TEXT2);
            tv.setPadding(dp(18), dp(6), dp(18), dp(6));
            wrap.addView(tv);
            return;
        }
        if (arr.length() == 0) {
            TextView tv = new TextView(this);
            tv.setText("暂无追踪的看板");
            tv.setTextSize(12);
            tv.setTextColor(TEXT2);
            tv.setPadding(dp(18), dp(6), dp(18), dp(6));
            wrap.addView(tv);
            return;
        }
        for (int i = 0; i < arr.length(); i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int j = i; j < Math.min(i + 2, arr.length()); j++) {
                JSONObject f = arr.optJSONObject(j);
                if (f == null) continue;
                String alias = f.optString("alias", "");
                if (alias.isEmpty()) continue;
                String name = f.optString("name", alias);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lp.setMargins(dp(6), dp(5), dp(6), dp(5));
                row.addView(chipForForum(alias, name), lp);
            }
            wrap.addView(row);
        }
    }

    private void showMain() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.addView(makeHeader("Dcard Lite", false));
        root.addView(divider());

        ScrollView sv = new ScrollView(this);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(0, dp(6), 0, dp(20));

        LinearLayout searchCard = card();
        TextView sLabel = new TextView(this);
        sLabel.setText("搜索文章");
        sLabel.setTextSize(13);
        sLabel.setTextColor(TEXT2);
        searchCard.addView(sLabel);
        LinearLayout sRow = new LinearLayout(this);
        sRow.setOrientation(LinearLayout.HORIZONTAL);
        sRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText sInput = new EditText(this);
        sInput.setHint("输入关键字");
        sInput.setTextSize(15);
        sInput.setSingleLine(true);
        sInput.setBackground(null);
        sRow.addView(sInput, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView sGo = pillButton("搜索", PRIMARY, 0xFFFFFFFF);
        sGo.setOnClickListener(v -> {
            String q = String.valueOf(sInput.getText()).trim();
            if (!q.isEmpty()) openSearch(q);
        });
        sRow.addView(sGo);
        searchCard.addView(sRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addCard(wrap, searchCard);

        LinearLayout aliasCard = card();
        TextView label = new TextView(this);
        label.setText("进入看板");
        label.setTextSize(13);
        label.setTextColor(TEXT2);
        aliasCard.addView(label);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        final EditText input = new EditText(this);
        input.setHint("看板 alias，如 funny");
        input.setTextSize(15);
        input.setSingleLine(true);
        input.setBackground(null);
        row.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView go = pillButton("进入", PRIMARY, 0xFFFFFFFF);
        go.setOnClickListener(v -> {
            String a = String.valueOf(input.getText()).trim();
            if (!a.isEmpty()) openForum(a, a);
        });
        row.addView(go);
        aliasCard.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addCard(wrap, aliasCard);

        final LinearLayout subWrap = new LinearLayout(this);
        subWrap.setOrientation(LinearLayout.VERTICAL);

        LinearLayout subHead = new LinearLayout(this);
        subHead.setOrientation(LinearLayout.HORIZONTAL);
        subHead.setGravity(Gravity.CENTER_VERTICAL);
        TextView subLabel = new TextView(this);
        subLabel.setText("我追踪的看板");
        subLabel.setTextSize(13);
        subLabel.setTextColor(TEXT2);
        subLabel.setTypeface(Typeface.DEFAULT_BOLD);
        subLabel.setPadding(dp(18), dp(16), 0, dp(4));
        subHead.addView(subLabel, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView refresh = pillButton("刷新", PRIMARY_SOFT, PRIMARY);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.setMargins(0, dp(12), dp(18), 0);
        refresh.setOnClickListener(v -> {
            subscribedCache = null;
            loadSubscribedForums(subWrap);
        });
        subHead.addView(refresh, rlp);
        wrap.addView(subHead);
        wrap.addView(subWrap);
        if (subscribedCache != null) {
            renderSubscribedForums(subWrap, subscribedCache, null);
        } else {
            TextView subLoading = new TextView(this);
            subLoading.setText("加载中…");
            subLoading.setTextSize(12);
            subLoading.setTextColor(TEXT2);
            subLoading.setPadding(dp(18), dp(6), 0, dp(6));
            subWrap.addView(subLoading);
            loadSubscribedForums(subWrap);
        }

        TextView sec = new TextView(this);
        sec.setText("热门看板");
        sec.setTextSize(13);
        sec.setTextColor(TEXT2);
        sec.setTypeface(Typeface.DEFAULT_BOLD);
        sec.setPadding(dp(18), dp(16), 0, dp(4));
        wrap.addView(sec);

        for (int i = 0; i < FORUMS.length; i += 2) {
            LinearLayout row2 = new LinearLayout(this);
            row2.setOrientation(LinearLayout.HORIZONTAL);
            for (int j = i; j < Math.min(i + 2, FORUMS.length); j++) {
                final String alias = FORUMS[j][0];
                final String name = FORUMS[j][1];
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                clp.setMargins(dp(6), dp(5), dp(6), dp(5));
                row2.addView(chipForForum(alias, name), clp);
            }
            wrap.addView(row2);
        }

        LinearLayout setCard = card();
        TextView setLabel = new TextView(this);
        setLabel.setText("设置");
        setLabel.setTextSize(13);
        setLabel.setTextColor(TEXT2);
        setCard.addView(setLabel);
        setCard.addView(toggleRow("预测性返回", "predictive_back", true));
        setCard.addView(toggleRow("返回不重载", "back_no_reload", true));
        addCard(wrap, setCard);

        TextView logout = pillButton("清除登录态", SURFACE, TEXT2);
        logout.setBackground(roundedStroke(SURFACE, 20, LINE));
        logout.setOnClickListener(v -> {

            logout.setEnabled(false);
            session.close(true);
            subscribedCache = null;
            nav.clear();
            content.removeAllViews();
            client.dispatcher().cancelAll();
            Glide.get(this).clearMemory();
            media.execute(() -> Glide.get(getApplicationContext()).clearDiskCache());
            android.webkit.WebStorage.getInstance().deleteAllData();
            CookieManager.getInstance().removeAllCookies(removed -> {
                CookieManager.getInstance().flush();
                if (!isDestroyed() && !isFinishing()) showLogin();
            });
        });
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.setMargins(dp(18), dp(24), dp(18), 0);
        wrap.addView(logout, llp);

        sv.addView(wrap);
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        content.removeAllViews();
        content.addView(root);
    }

    private void openSearch(String q) {
        nav.push(this::showMain);
        showSearch(q);
    }

    private void showSearch(final String query) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.addView(makeHeader("搜索", true));
        root.addView(divider());

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(12), dp(8), dp(12), dp(8));
        final EditText input = new EditText(this);
        input.setTextSize(15);
        input.setSingleLine(true);
        input.setBackground(roundedStroke(SURFACE, 12, LINE));
        input.setPadding(dp(12), dp(8), dp(12), dp(8));
        input.setHint("输入关键字");
        input.setText(query);
        bar.addView(input, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView go = pillButton("搜索", PRIMARY, 0xFFFFFFFF);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        glp.setMargins(dp(8), 0, 0, 0);
        bar.addView(go, glp);
        root.addView(bar);

        final String[] active = {query};
        Feed feed = new Feed(this, root, null, session, id -> openPost(id, () -> showSearch(active[0])));
        go.setOnClickListener(v -> {
            String term = input.getText().toString().trim();
            if (term.isEmpty()) return;
            active[0] = term;
            feed.reset(term, false);
        });
        content.removeAllViews();
        content.addView(root);
        feed.reset(query, false);
    }

    private void openForum(String alias, String name) {
        nav.push(this::showMain);
        showPosts(alias, name, true);
    }

    private void showPosts(String alias, String name, boolean hot) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.addView(makeHeader(name + " · #" + alias, true));
        root.addView(divider());

        final boolean[] popular = {hot};

        LinearLayout tabBar = new LinearLayout(this);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setPadding(dp(4), dp(4), dp(4), dp(4));
        tabBar.setBackground(rounded(TAB_BAR, 22));
        final TextView tabHot = tabView("热门");
        final TextView tabNew = tabView("最新");
        tabBar.addView(tabHot, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tabBar.addView(tabNew, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.setMargins(dp(14), dp(10), dp(14), dp(2));
        root.addView(tabBar, tlp);

        Feed feed = new Feed(this, root, alias, session,
                id -> openPost(id, () -> showPosts(alias, name, popular[0])));
        Runnable reset = () -> {
            styleTab(tabHot, popular[0]);
            styleTab(tabNew, !popular[0]);
            feed.reset("", popular[0]);
        };
        tabHot.setOnClickListener(v -> { if (!popular[0]) { popular[0] = true; reset.run(); } });
        tabNew.setOnClickListener(v -> { if (popular[0]) { popular[0] = false; reset.run(); } });
        content.removeAllViews();
        content.addView(root);
        reset.run();
    }

    private void openPost(long id, Runnable reload) {
        if (prefs.getBoolean("back_no_reload", true)) {
            View previous = content.getChildAt(0);
            nav.push(() -> {
                content.removeAllViews();
                content.addView(previous);
            });
        } else nav.push(reload);
        showDetail(id);
    }

    private void showDetail(final long id) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.addView(makeHeader("文章", true));
        root.addView(divider());
        final TextView loading = new TextView(this);
        loading.setText("加载中...");
        loading.setTextSize(13);
        loading.setTextColor(TEXT2);
        loading.setGravity(Gravity.CENTER);
        loading.setPadding(dp(12), dp(24), dp(12), dp(24));
        root.addView(loading);
        content.removeAllViews();
        content.addView(root);

        Session owner = session;
        RequestScope scope = new RequestScope();
        scope.untilDetached(root);
        io.execute(() -> {
            try {
                JSONObject p = new JSONObject(owner.get("v2/posts/" + id, scope));
                ui.post(() -> {
                    if (isDestroyed() || !root.isAttachedToWindow()) return;
                    root.removeView(loading);
                    ScrollView sv = new ScrollView(this);

                    LinearLayout wrap = new LinearLayout(this);
                    wrap.setOrientation(LinearLayout.VERTICAL);
                    wrap.setPadding(0, dp(8), 0, dp(20));

                    LinearLayout main = card();
                    final String postTitle = p.optString("title", "");
                    TextView title = new TextView(this);
                    title.setText(postTitle);
                    title.setTextSize(20);
                    title.setTextColor(TEXT);
                    title.setTypeface(Typeface.DEFAULT_BOLD);
                    title.setLineSpacing(dp(3), 1f);
                    title.setOnLongClickListener(v -> {
                        showCopyDialog(postTitle);
                        return true;
                    });
                    main.addView(title);

                    TextView meta = new TextView(this);
                    meta.setText(p.optString("forumName", "") + " · "
                            + fmtTime(p.optString("createdAt", ""))
                            + "   ♥ " + p.optInt("likeCount", 0)
                            + "   💬 " + p.optInt("commentCount", 0));
                    meta.setTextSize(12);
                    meta.setTextColor(TEXT2);
                    meta.setPadding(0, dp(6), 0, 0);
                    main.addView(meta);

                    String postContent = p.optString("content", "（无正文）");
                    TextView body = new TextView(this);
                    body.setText(postContent);
                    body.setTextSize(15);
                    body.setTextColor(TEXT);
                    body.setLineSpacing(dp(4), 1f);
                    body.setPadding(0, dp(12), 0, dp(4));
                    enableLinks(body, postContent);
                    main.addView(body);

                    addMedia(p, main);
                    addCard(wrap, main);

                    TextView ch = new TextView(this);

                    ch.setText("正在加载留言…");
                    ch.setTextSize(15);
                    ch.setTextColor(TEXT);
                    ch.setTypeface(Typeface.DEFAULT_BOLD);
                    ch.setPadding(dp(18), dp(14), 0, dp(6));
                    wrap.addView(ch);
                    sv.addView(wrap);
                    root.addView(sv, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

                    io.execute(() -> {
                        try {
                            JSONArray comments = new JSONArray(owner.get("v2/posts/" + id + "/comments", scope));
                            ui.post(() -> {
                                if (isDestroyed() || !root.isAttachedToWindow()) return;
                                ch.setText("留言 " + comments.length());
                                renderComments(comments, wrap);
                            });
                        } catch (Exception e) {
                            ui.post(() -> ch.setText("留言加载失败"));
                        }
                    });
                });
            } catch (Exception t) {
                ui.post(() -> loading.setText("加载失败: " + t));
            }
        });
    }

    private void renderComments(JSONArray comments, LinearLayout wrap) {
        for (int i = 0; i < comments.length(); i++) {
            JSONObject c = comments.optJSONObject(i);
            if (c == null) continue;
            LinearLayout cc = new LinearLayout(this);
            cc.setOrientation(LinearLayout.VERTICAL);
            cc.setBackground(rounded(SURFACE, 14));
            cc.setPadding(dp(16), dp(12), dp(16), dp(12));
            String ccontent = c.optString("content", "");
            TextView ct = new TextView(this);
            ct.setText("B" + c.optInt("floor", 0)
                    + "   ♥ " + c.optInt("likeCount", 0)
                    + "\n" + ccontent);
            ct.setTextSize(14);
            ct.setTextColor(TEXT);
            ct.setLineSpacing(dp(3), 1f);
            enableLinks(ct, ccontent);
            cc.addView(ct);
            addMedia(c, cc);
            addCard(wrap, cc);
        }

    }

    private void addMedia(JSONObject owner, LinearLayout box) {
        Object mm = owner.opt("mediaMeta");
        JSONArray arr = null;
        if (mm instanceof JSONArray) {
            arr = (JSONArray) mm;
        } else if (mm instanceof JSONObject) {
            arr = new JSONArray();
            arr.put((JSONObject) mm);
        }
        if (arr == null) return;
        java.util.LinkedHashMap<String, JSONObject> best = new java.util.LinkedHashMap<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject m = arr.optJSONObject(i);
            if (m == null) continue;
            String key = m.optString("id", "");
            if (key.isEmpty()) key = m.optString("url", "i" + i);
            JSONObject prev = best.get(key);
            if (prev == null) {
                best.put(key, m);
                continue;
            }
            boolean pThumb = "image/thumbnail".equals(prev.optString("type", ""));
            boolean mThumb = "image/thumbnail".equals(m.optString("type", ""));
            if (pThumb && !mThumb) {
                best.put(key, m);
            } else if (!pThumb && !mThumb
                    && m.optInt("width", 0) > prev.optInt("width", 0)) {
                best.put(key, m);
            }
        }
        java.util.ArrayList<JSONObject> imgs = new java.util.ArrayList<>();
        java.util.ArrayList<JSONObject> others = new java.util.ArrayList<>();
        for (JSONObject m : best.values()) {
            String type = m.optString("type", "");
            if (type.equals("image/thumbnail")) continue;
            if (type.startsWith("video/")) {
                others.add(m);
            } else if (type.isEmpty() || type.startsWith("image/")) {
                imgs.add(m);
            }
        }
        if (!imgs.isEmpty()) addImageGrid(imgs, box);
        for (JSONObject m : others) addMediaItem(m, box);
    }

    private void addMediaItem(JSONObject m, LinearLayout box) {
        if (m == null) return;
        String type = m.optString("type", "");
        if (type.equals("video/megapx")) {
            addVideoItem(m, box);
        } else if (type.startsWith("video/")) {
            TextView tv = new TextView(this);
            tv.setTextSize(11);
            tv.setTextColor(TEXT2);
            tv.setText("外部视频(" + type + ")暂不支持播放");
            box.addView(tv);
        }
    }

    private java.util.ArrayList<String> imageCands(JSONObject m) {
        java.util.ArrayList<String> cands = new java.util.ArrayList<>();
        String norm = absUrl(m.optString("normalizedUrl", ""));
        String orig = absUrl(m.optString("url", ""));
        String thumb = absUrl(m.optString("thumbnail", ""));
        if (!norm.isEmpty()) {
            String base = norm.endsWith("/") ? norm.substring(0, norm.length() - 1) : norm;
            String last = base.substring(base.lastIndexOf('/') + 1);
            if (last.indexOf('.') >= 0) {
                cands.add(base);
            } else {
                cands.add(base + "/1280.webp");
                cands.add(base + "/full.webp");
                cands.add(base);
            }
        }
        if (!orig.isEmpty()) cands.add(orig);
        if (!thumb.isEmpty()) cands.add(thumb);
        return cands;
    }

    private java.util.ArrayList<String> thumbCands(JSONObject m) {
        java.util.ArrayList<String> cands = new java.util.ArrayList<>();
        String norm = absUrl(m.optString("normalizedUrl", ""));
        if (!norm.isEmpty()) {
            String base = norm.endsWith("/") ? norm.substring(0, norm.length() - 1) : norm;
            String last = base.substring(base.lastIndexOf('/') + 1);
            if (last.indexOf('.') >= 0) {
                cands.add(base);
            } else {
                cands.add(base + "/640.webp");
                cands.add(base + "/320.webp");
                cands.add(base + "/1280.webp");
                cands.add(base);
            }
        }
        String orig = absUrl(m.optString("url", ""));
        if (!orig.isEmpty()) cands.add(orig);
        String thumb = absUrl(m.optString("thumbnail", ""));
        if (!thumb.isEmpty()) cands.add(thumb);
        return cands;
    }

    private java.util.ArrayList<String> viewerCands(JSONObject m) {
        java.util.ArrayList<String> cands = new java.util.ArrayList<>();
        String orig = absUrl(m.optString("url", ""));
        if (!orig.isEmpty()) cands.add(orig);
        String norm = absUrl(m.optString("normalizedUrl", ""));
        if (!norm.isEmpty()) {
            String base = norm.endsWith("/") ? norm.substring(0, norm.length() - 1) : norm;
            String last = base.substring(base.lastIndexOf('/') + 1);
            if (last.indexOf('.') >= 0) {
                cands.add(base);
            } else {
                cands.add(base + "/full.webp");
                cands.add(base + "/1280.webp");
                cands.add(base);
            }
        }
        String thumb = absUrl(m.optString("thumbnail", ""));
        if (!thumb.isEmpty()) cands.add(thumb);
        return cands;
    }

    private void addImageGrid(java.util.List<JSONObject> imgs, LinearLayout box) {
        int n = imgs.size();
        if (n == 1) {
            JSONObject m = imgs.get(0);
            String type = m.optString("type", "");
            java.util.ArrayList<String> cands = imageCands(m);
            if (cands.isEmpty()) return;
            ImageView iv = new ImageView(this);
            iv.setAdjustViewBounds(true);
            iv.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            iv.setPadding(0, dp(10), 0, dp(4));
            iv.setBackground(rounded(0xFFEEF1F7, 12));
            iv.setClipToOutline(true);
            final java.util.ArrayList<String> vc = viewerCands(m);
            iv.setOnClickListener(v -> openViewer(vc));
            TextView save = pillButton("保存图片", PRIMARY_SOFT, PRIMARY);
            save.setOnClickListener(v -> saveImage(cands, save));
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.setMargins(0, dp(4), 0, dp(2));
            TextView err = new TextView(this);
            err.setTextSize(11);
            err.setTextColor(TEXT2);
            err.setPadding(0, 0, 0, dp(6));
            err.setVisibility(View.GONE);
            box.addView(iv);
            box.addView(save, slp);
            box.addView(err);
            final String dbg = "type=" + type
                    + " · norm=" + cut(m.optString("normalizedUrl", ""), 80)
                    + " · url=" + cut(m.optString("url", ""), 60)
                    + " · thumb=" + cut(m.optString("thumbnail", ""), 60);
            loadImage(cands, iv, err, dbg);
            return;
        }
        int cols = n == 2 ? 2 : 3;
        for (int i = 0; i < n; i += cols) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int j = i; j < Math.min(i + cols, n); j++) {
                JSONObject m = imgs.get(j);
                ImageView iv = new ImageView(this);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(104), 1f);
                lp.setMargins(dp(3), dp(3), dp(3), dp(3));
                iv.setLayoutParams(lp);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setBackground(rounded(0xFFEEF1F7, 10));
                iv.setClipToOutline(true);
                final java.util.ArrayList<String> vc = viewerCands(m);
                iv.setOnClickListener(v -> openViewer(vc));
                row.addView(iv);
                loadImage(thumbCands(m), iv, null, "");
            }
            box.addView(row);
        }
        TextView hint = new TextView(this);
        hint.setText("共 " + n + " 张图 · 点图查看大图与 EXIF");
        hint.setTextSize(11);
        hint.setTextColor(TEXT2);
        hint.setPadding(dp(2), dp(6), 0, dp(4));
        box.addView(hint);
    }

    private void openViewer(final java.util.List<String> cands) {
        final Dialog dlg = new Dialog(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(0xFF000000);
        ScrollView sv = new ScrollView(this);
        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(dp(8), dp(8), dp(8), dp(8));
        final ImageView iv = new ImageView(this);
        iv.setAdjustViewBounds(true);
        iv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        inner.addView(iv);
        final TextView info = new TextView(this);
        info.setTextColor(0xFFE8EAED);
        info.setTextSize(12);
        info.setPadding(0, dp(10), 0, dp(10));
        info.setText("加载中…");
        inner.addView(info);
        sv.addView(inner);
        box.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setPadding(dp(8), dp(4), dp(8), dp(10));
        final TextView save = pillButton("保存图片", 0xFF2A2D31, 0xFFFFFFFF);
        TextView close = pillButton("关闭", 0xFF2A2D31, 0xFFFFFFFF);
        close.setOnClickListener(v -> dlg.dismiss());
        btns.addView(save);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.setMargins(dp(8), 0, 0, 0);
        btns.addView(close, blp);
        box.addView(btns);
        dlg.setContentView(box);
        dlg.show();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT);
            dlg.getWindow().setBackgroundDrawable(rounded(0xFF000000, 0));
        }
        RequestScope request = new RequestScope();
        dlg.setOnDismissListener(d -> request.cancel());
        media.execute(() -> {
            Fetch f = fetchFirst(cands, request);
            if (f.data == null) {
                final String err = String.valueOf(f.error);
                ui.post(() -> info.setText("加载失败: " + cut(err, 300)));
                return;
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(f.data, 0, f.data.length, o);
            final int origW = o.outWidth;
            final int origH = o.outHeight;
            
            int screenW = getResources().getDisplayMetrics().widthPixels;
            int sample = Policy.sample(origW, origH, screenW * 2);
            o.inJustDecodeBounds = false;
            o.inSampleSize = sample;
            final Bitmap bmp = BitmapFactory.decodeByteArray(f.data, 0, f.data.length, o);
            final String infoText = describeImage(f, origW, origH);
            final byte[] data = f.data;
            final String mime0 = f.contentType;
            ui.post(() -> {
                if (!dlg.isShowing() || isDestroyed()) return;
                if (bmp != null) iv.setImageBitmap(bmp);
                info.setText(infoText);
                save.setOnClickListener(v -> {
                    String mime = mime0 == null ? "" : mime0;
                    if (mime.contains(";")) mime = mime.substring(0, mime.indexOf(';')).trim();
                    if (!mime.startsWith("image/")) mime = "image/jpeg";
                    String ext = mime.substring(mime.indexOf('/') + 1);
                    if (ext.equals("jpeg")) ext = "jpg";
                    saveImageBytes(data, mime, ext, save);
                });
            });
        });
    }

    private String describeImage(Fetch f, int w, int h) {
        StringBuilder sb = new StringBuilder();
        String mime = f.contentType == null ? "" : f.contentType;
        if (mime.contains(";")) mime = mime.substring(0, mime.indexOf(';')).trim();
        if (mime.isEmpty()) mime = "image/jpeg";
        sb.append("分辨率: ").append(w).append(" × ").append(h)
                .append("   大小: ").append(String.format(Locale.US, "%.2f MB", f.data.length / 1048576.0))
                .append("   类型: ").append(mime).append('\n');
        try {
            ExifInterface ex = new ExifInterface(new ByteArrayInputStream(f.data));
            String make = ex.getAttribute(ExifInterface.TAG_MAKE);
            String model = ex.getAttribute(ExifInterface.TAG_MODEL);
            if ((make != null && !make.isEmpty()) || (model != null && !model.isEmpty())) {
                sb.append("设备: ").append(make == null ? "" : make).append(' ')
                        .append(model == null ? "" : model).append('\n');
            }
            String dt = ex.getAttribute(ExifInterface.TAG_DATETIME);
            if (dt != null && !dt.isEmpty()) sb.append("拍摄时间: ").append(dt).append('\n');
            String fn = ex.getAttribute(ExifInterface.TAG_F_NUMBER);
            String et = ex.getAttribute(ExifInterface.TAG_EXPOSURE_TIME);
            String iso = ex.getAttribute("PhotographicSensitivity");
            if ((fn != null && !fn.isEmpty()) || (et != null && !et.isEmpty())
                    || (iso != null && !iso.isEmpty())) {
                sb.append("参数: ");
                if (fn != null && !fn.isEmpty()) sb.append("f/").append(fn).append(' ');
                if (et != null && !et.isEmpty()) sb.append(et).append("s ");
                if (iso != null && !iso.isEmpty()) sb.append("ISO ").append(iso);
                sb.append('\n');
            }
            String fl = ex.getAttribute(ExifInterface.TAG_FOCAL_LENGTH);
            if (fl != null && !fl.isEmpty()) sb.append("焦距: ").append(fl).append('\n');
            String sw = ex.getAttribute(ExifInterface.TAG_SOFTWARE);
            if (sw != null && !sw.isEmpty()) sb.append("软件: ").append(sw).append('\n');
            float[] latLng = new float[2];
            if (ex.getLatLong(latLng)) {
                sb.append("位置: ").append(String.format(Locale.US, "%.6f, %.6f",
                        latLng[0], latLng[1])).append('\n');
            }
        } catch (Exception t) {
            sb.append("EXIF: 无（").append(t.getClass().getSimpleName()).append("）\n");
        }
        return sb.toString();
    }

    private void saveImageBytes(final byte[] data, final String mime, final String ext,
                                final TextView btn) {
        btn.setEnabled(false);
        btn.setText("保存中...");
        media.execute(() -> {
            String msg = saveToGallery(data, mime,
                    "dcard_" + System.currentTimeMillis() + "." + ext);
            final String out = msg;
            ui.post(() -> {
                btn.setEnabled(true);
                btn.setText("保存图片");
                Toast.makeText(this, out, Toast.LENGTH_LONG).show();
            });
        });
    }

    private static String videoIdOf(JSONObject m) {
        String[] keys = {"url", "normalizedUrl"};
        for (String k : keys) {
            String s = m.optString(k, "");
            java.util.regex.Matcher mt = java.util.regex.Pattern
                    .compile("/videos/([A-Za-z0-9-]+)").matcher(s);
            if (mt.find()) return mt.group(1);
        }
        String id = m.optString("id", "");
        if (id.matches("[A-Za-z0-9-]{8,}")) return id;
        return "";
    }

    private void addVideoItem(JSONObject m, LinearLayout box) {
        final String vid = videoIdOf(m);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        ImageView poster = new ImageView(this);
        poster.setLayoutParams(new LinearLayout.LayoutParams(0, dp(110), 1f));
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setBackground(rounded(0xFFEEF1F7, 12));
        poster.setClipToOutline(true);
        row.addView(poster);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(12), 0, 0, 0);
        if (vid.isEmpty()) {
            TextView tv = new TextView(this);
            tv.setTextSize(11);
            tv.setTextColor(TEXT2);
            tv.setText("视频: 未找到 videoId\n" + cut(String.valueOf(m), 200));
            col.addView(tv);
        } else {
            TextView save = pillButton("保存视频", PRIMARY_SOFT, PRIMARY);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.setMargins(0, dp(8), 0, 0);
            save.setOnClickListener(v -> saveVideo(vid, save));
            col.addView(save, slp);
        }
        row.addView(col);
        box.addView(row);
        java.util.ArrayList<String> pc = new java.util.ArrayList<>();
        String thumb = absUrl(m.optString("thumbnail", ""));
        if (!thumb.isEmpty()) pc.add(thumb);
        String norm = absUrl(m.optString("normalizedUrl", ""));
        if (!norm.isEmpty()) {
            String base = norm.endsWith("/") ? norm.substring(0, norm.length() - 1) : norm;
            pc.add(base + "/thumbnails/360.webp");
            pc.add(base + "/thumbnails/720.jpeg");
            pc.add(base + "/thumbnails/180.webp");
        }
        String orig = absUrl(m.optString("url", ""));
        if (!orig.isEmpty()) pc.add(orig);
        if (!pc.isEmpty()) {
            TextView perr = new TextView(this);
            perr.setVisibility(View.GONE);
            loadImage(pc, poster, perr, "");
        }
    }

    private JSONObject fetchVideoJson(String vid, Session owner) throws Exception {
        String url = "https://megapx.dcard.tw/v1/videos/" + vid;
        String tok = owner.access();
        String lastErr = "";
        for (int attempt = 0; attempt < 2; attempt++) {
            Request.Builder rb = new Request.Builder()
                    .url(url)
                    .header("User-Agent", UA)
                    .header("Accept", "application/json");
            if (attempt == 0 && !tok.isEmpty()) rb.header("Authorization", "Bearer " + tok);
            try (Response r = owner.client.newCall(rb.build()).execute()) {
                String body = r.body() == null ? "" : r.body().string();
                if (r.code() == 200) return new JSONObject(body);
                lastErr = "HTTP " + r.code() + ": " + cut(body, 200);
                if (r.code() != 401 && r.code() != 403) break;
            }
        }
        throw new Exception(lastErr);
    }

    private void saveVideo(String vid, TextView btn) {
        Session owner = session;
        java.util.concurrent.atomic.AtomicBoolean stopped = new java.util.concurrent.atomic.AtomicBoolean();
        java.util.concurrent.atomic.AtomicReference<okhttp3.Call> active = new java.util.concurrent.atomic.AtomicReference<>();
        btn.setText("正在下载 · 点此取消");
        btn.setOnClickListener(v -> {
            stopped.set(true);
            okhttp3.Call call = active.get();
            if (call != null) call.cancel();
            btn.setText("取消中…");
        });
        media.execute(() -> {
            String msg;
            try {
                String url = fetchVideoJson(vid, owner).optString("url", "");
                if (!url.startsWith("https://")) throw new java.io.IOException("没有可用的视频直链");
                okhttp3.Call call = client.newCall(new Request.Builder().url(url).header("User-Agent",UA).build());
                active.set(call);
                if (stopped.get() || owner != session) call.cancel();
                try (Response r = call.execute()) {
                    if (r.code() != 200) throw new java.io.IOException("HTTP " + r.code());
                    String mime = r.header("Content-Type","").split(";")[0].trim();
                    if ("application/octet-stream".equals(mime)) mime = "video/mp4";
                    if (!mime.startsWith("video/")) throw new java.io.IOException("无效的视频类型");
                    long size = r.body().contentLength();
                    long[] last = {0};
                    msg = Gallery.write(getContentResolver(), r.body().byteStream(), mime,
                            "dcard_" + System.currentTimeMillis() + (mime.endsWith("webm") ? ".webm" : ".mp4"), n -> {
                        if (stopped.get() || owner != session) throw new CancellationException();
                        long now = android.os.SystemClock.elapsedRealtime();
                        if (now-last[0] < 400) return;
                        last[0] = now;
                        String progress = size>0 ? (n*100/size)+"%" : (n/1048576)+" MB";
                        ui.post(() -> btn.setText(progress + " · 点此取消"));
                    });
                }
            } catch (Exception error) {
                msg = stopped.get() ? "已取消" : "视频保存失败，请检查网络、直链和存储空间";
            }
            String result = msg;
            ui.post(() -> {
                if (isDestroyed() || session != owner) return;
                btn.setText("保存视频");
                btn.setOnClickListener(v -> saveVideo(vid,btn));
                Toast.makeText(this,result,Toast.LENGTH_SHORT).show();
            });
        });
    }

    private void enableLinks(TextView tv, final String copySource) {
        tv.setAutoLinkMask(0);
        tv.setLinkTextColor(PRIMARY);
        Linkify.addLinks(tv, Linkify.WEB_URLS);
        tv.setMovementMethod(LinkMovementMethod.getInstance());
        tv.setHighlightColor(0x331F6FEB);
        if (copySource != null && !copySource.isEmpty()) {
            tv.setOnLongClickListener(v -> {
                showCopyDialog(copySource);
                return true;
            });
        }
    }

    private void copyText(String s) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("dcard", s));
        Toast.makeText(this, "已复制", Toast.LENGTH_SHORT).show();
    }

    void showCopyDialog(final String text) {
        final Dialog dlg = new Dialog(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(rounded(SURFACE, 14));
        box.setPadding(dp(16), dp(14), dp(16), dp(12));
        TextView tip = new TextView(this);
        tip.setText("长按下方文本可选择复制，或点「复制全文」");
        tip.setTextSize(12);
        tip.setTextColor(TEXT2);
        box.addView(tip);
        final TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(14);
        tv.setTextColor(TEXT);
        tv.setLineSpacing(dp(3), 1f);
        tv.setTextIsSelectable(true);
        tv.setPadding(0, dp(10), 0, dp(10));
        ScrollView sv = new ScrollView(this);
        sv.addView(tv);
        box.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(220)));
        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        TextView all = pillButton("复制全文", PRIMARY, 0xFFFFFFFF);
        all.setOnClickListener(v -> {
            copyText(text);
            dlg.dismiss();
        });
        TextView close = pillButton("关闭", PRIMARY_SOFT, PRIMARY);
        close.setOnClickListener(v -> dlg.dismiss());
        btns.addView(all);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.setMargins(dp(8), 0, 0, 0);
        btns.addView(close, clp);
        box.addView(btns);
        dlg.setContentView(box);
        dlg.show();
        if (dlg.getWindow() != null) {
            int w = (int) (getResources().getDisplayMetrics().widthPixels * 0.9f);
            dlg.getWindow().setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private static String absUrl(String u) {
        if (u == null) return "";
        u = u.trim();
        if (u.isEmpty()) return "";
        if (u.startsWith("http://") || u.startsWith("https://")) return u;
        if (u.startsWith("//")) return "https:" + u;
        if (u.startsWith("/")) return "https://www.dcard.tw" + u;
        int slash = u.indexOf('/');
        String head = slash < 0 ? u : u.substring(0, slash);
        if (head.indexOf('.') >= 0) return "https://" + u;
        return "https://www.dcard.tw/" + u;
    }

    // ---------------- download ----------------

    private static class Fetch {
        byte[] data;
        String contentType;
        String error;
    }

    private Fetch fetchFirst(java.util.List<String> urls, RequestScope scope) {
        StringBuilder log = new StringBuilder();
        for (String url : urls) {
            try {
                Request req = new Request.Builder()
                        .url(url)
                        .header("User-Agent", UA)
                        .build();
                try (Response r = scope.track(client.newCall(req)).execute()) {
                    int code = r.code();
                    String ct = r.header("Content-Type", "");
                    if (code != 200 || !ct.startsWith("image/")) continue;
                    long limit = 16L * 1024 * 1024;
                    if (r.body().contentLength() > limit) continue;
                    var source = r.body().source();
                    if (source.request(limit + 1)) continue;
                    byte[] data = source.readByteArray();
                    if (code == 200 && data.length > 0) {
                        Fetch f = new Fetch();
                        f.data = data;
                        f.contentType = ct;
                        return f;
                    }
                    log.append("图片").append(" HTTP ").append(code).append(" ").append(ct).append("; ");
                }
            } catch (Exception t) {
                log.append("图片").append(" ").append(t.getClass().getSimpleName()).append("; ");
            }
        }
        Fetch f = new Fetch();
        f.error = log.length() == 0 ? "图片不可用或大于 16 MiB" : log.toString();
        return f;
    }

    private void saveImage(final java.util.List<String> cands, final TextView btn) {
        btn.setEnabled(false);
        btn.setText("保存中...");
        media.execute(() -> {
            Fetch f = fetchFirst(cands, new RequestScope());
            String msg;
            if (f.data != null) {
                String mime = f.contentType == null ? "" : f.contentType;
                if (mime.contains(";")) mime = mime.substring(0, mime.indexOf(';')).trim();
                if (!mime.startsWith("image/")) mime = "image/jpeg";
                String ext = mime.substring(mime.indexOf('/') + 1);
                if (ext.equals("jpeg")) ext = "jpg";
                msg = saveToGallery(f.data, mime, "dcard_" + System.currentTimeMillis() + "." + ext);
            } else {
                msg = "图片下载失败: " + cut(String.valueOf(f.error), 140);
            }
            final String out = msg;
            ui.post(() -> {
                btn.setEnabled(true);
                btn.setText("保存图片");
                Toast.makeText(this, out, Toast.LENGTH_LONG).show();
            });
        });
    }

    private String saveToGallery(byte[] data, String mime, String name) {
        try {
            return Gallery.write(getContentResolver(),new ByteArrayInputStream(data),mime,name,n -> {});
        } catch (Exception e) { return "保存失败，请检查存储空间"; }
    }

    private void loadImage(java.util.List<String> urls, ImageView iv, TextView err, String dbg) {
        RequestBuilder<Drawable> chain = null;
        int width = iv.getAdjustViewBounds() ? 1080 : 420;
        for (int i = urls.size()-1; i>=0; i--) {
            String url = urls.get(i);
            if (!url.startsWith("https://")) continue;
            var model = new com.bumptech.glide.load.model.GlideUrl(url,
                    new com.bumptech.glide.load.model.LazyHeaders.Builder().setHeader("User-Agent",UA).build());
            RequestBuilder<Drawable> request = Glide.with(this).load(model)
                    .override(width, width*2).fitCenter().dontAnimate();
            if (chain != null) request.error(chain);
            chain = request;
        }
        if (chain != null) chain.into(iv);
        iv.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            public void onViewAttachedToWindow(View v) {}
            public void onViewDetachedFromWindow(View v) {
                Glide.with(getApplicationContext()).clear(iv);
                iv.removeOnAttachStateChangeListener(this);
            }
        });
    }

    private LinearLayout makeHeader(String title, boolean showBack) {
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.HORIZONTAL);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setBackgroundColor(SURFACE);
        h.setPadding(dp(10), dp(10), dp(16), dp(10));
        if (showBack) {
            TextView back = new TextView(this);
            back.setText("‹");
            back.setTextSize(26);
            back.setTextColor(TEXT);
            back.setGravity(Gravity.CENTER);
            back.setPadding(dp(10), 0, dp(6), dp(2));
            back.setOnClickListener(v -> goBack());
            h.addView(back);
        }
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(TEXT);
        t.setTextSize(18);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        h.addView(t, lp);
        return h;
    }

    int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private static String cut(String s, int n) {
        return s.length() <= n ? s : s.substring(0, n);
    }

    static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
        } catch (Exception t) {
            return s;
        }
    }

    static String fmtTime(String iso) {
        try {
            Instant inst = Instant.parse(iso);
            DateTimeFormatter f = DateTimeFormatter.ofPattern("MM-dd HH:mm")
                    .withZone(ZoneId.systemDefault());
            return f.format(inst);
        } catch (Exception t) {
            return iso;
        }
    }
}
