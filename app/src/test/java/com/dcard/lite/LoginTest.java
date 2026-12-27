package com.dcard.lite;

import org.junit.Test;
import static org.junit.Assert.*;
import com.dcard.lite.LoginDiagnostic.Stage;
import java.io.IOException;

public class LoginTest {
    @Test public void nativeTokenProfile() {
        okhttp3.Request r = Session.tokenRequest("{}");
        assertEquals("https://www.dcard.tw/v2/oauth2/token", r.url().toString());
        assertEquals("POST", r.method());
        assertTrue(r.header("Authorization").startsWith("Basic "));
        assertEquals("application/json", r.header("Accept"));
        assertEquals(78, Session.SCOPES.split(" ").length);
    }

    @Test public void legacyCallback() {
        assertTrue(Policy.callback("dcard://native/callback?code=example&state=s"));
        assertFalse(Policy.callback("dcard://untrusted/native/callback"));
        assertFalse(Policy.callback("https://untrusted.invalid/native/callback"));
        assertFalse(Policy.valid("s", "wrong", "dcard://native/callback", "a"));
    }

    @Test public void legacyMessages() {
        assertTrue(Policy.bridgeState("expected", "", true));
        assertFalse(Policy.bridgeState("expected", "", false));
        assertFalse(Policy.bridgeState("expected", "other", true));
        assertTrue(Policy.bridgeRedirect(""));
        assertTrue(Policy.bridgeRedirect("https://id.dcard.tw/native/callback"));
        assertFalse(Policy.bridgeRedirect("https://id.dcard.tw.example.org/native/callback"));
        assertFalse(Policy.bridgeRedirect("javascript:alert(1)"));
        assertTrue(Policy.loginPage("https://accounts.google.com/signin"));
        assertFalse(Policy.trusted("https://accounts.google.com/signin"));
        assertFalse(Policy.loginPage("http://www.dcard.tw"));
        assertFalse(Policy.loginPage("https://id.dcard.tw@evil.invalid/"));
    }

    @Test public void neverReflectRemoteText() {
        String sample = "https://test.invalid/?code=secret&state=private";
        assertEquals(Stage.NETWORK.text, LoginDiagnostic.failure(new IOException(sample)));
        assertEquals(Stage.OTHER.text, LoginDiagnostic.failure(new RuntimeException(sample)));
        assertEquals(Stage.SERVER, LoginDiagnostic.classify(sample));
        assertEquals(Stage.CLIENT, LoginDiagnostic.classify("invalid_client"));
        assertEquals(Stage.GRANT, LoginDiagnostic.classify("invalid_grant"));
        assertEquals(Stage.SCOPE, LoginDiagnostic.classify("invalid_scope"));
        assertEquals("T4 服务端拒绝请求 · HTTP 403",
                LoginDiagnostic.failure(new LoginDiagnostic.Failure(Stage.SERVER, 403)));
    }
}
