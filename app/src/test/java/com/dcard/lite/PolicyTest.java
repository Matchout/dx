package com.dcard.lite;

import org.junit.Test;
import static org.junit.Assert.*;

public class PolicyTest {
    @Test public void validateCallback() {
        String url = "https://id.dcard.tw/native/callback";
        assertTrue(Policy.valid("s", "s", url, "a"));
        assertFalse(Policy.valid("s", null, url, "a"));
        assertFalse(Policy.valid("s", "x", url, "a"));
        assertFalse(Policy.valid("s", "s", url + "?x", "a"));
        assertFalse(Policy.callback(url + "/extra"));
        assertFalse(Policy.callback("https://id.dcard.tw.invalid/native/callback"));
        assertFalse(Policy.callback("http://id.dcard.tw/native/callback"));
    }
    @Test public void limitBitmap() {
        assertEquals(1, Policy.sample(800, 600, 1080));
        assertTrue(Policy.sample(800, 60000, 1080) >= 8);
        assertEquals(4, Policy.sample(6000, 4000, 2400));
    }
}
