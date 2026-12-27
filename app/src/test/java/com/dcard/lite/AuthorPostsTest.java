package com.dcard.lite;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class AuthorPostsTest {
    private final AuthorPosts feed = new AuthorPosts("u/a +", true);
    private final JSONObject fixture;

    public AuthorPostsTest() throws Exception {
        try (InputStream input = getClass().getResourceAsStream("/author-pages.json")) {
            assertNotNull(input);
            fixture = new JSONObject(new String(input.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private FeedPage commit(String key, String cursor) throws Exception {
        FeedPage page = AuthorPosts.parse(fixture.getJSONObject(key).toString());
        feed.accept(page, cursor);
        return page;
    }

    private void ids(FeedPage page, long... expected) {
        assertEquals(expected.length, page.posts.size());
        for (int i=0; i<expected.length; i++) assertEquals(expected[i], page.posts.get(i).optLong("id"));
    }

    @Test public void cursorAndUidAreEncodedOnce() {
        assertEquals("v2/personae/u%2Fa%20%2B/posts?nsfw=true", feed.path(""));
        assertEquals("v2/personae/u%2Fa%20%2B/posts?nsfw=true&pageKey=a%2B%2F%3D%20%26%3F",
                feed.path("a+/= &?"));
        assertEquals("v2/personae/u/posts?nsfw=false", new AuthorPosts("u", false).path(""));
    }

    @Test public void orderedPinnedAndMixedWidgets() throws Exception {
        FeedPage first = commit("first", "");
        ids(first,17,18,19,20);
        assertEquals("置顶",first.posts.get(0).optString("title"));
        assertEquals("a+/= &?", first.next);
        FeedPage second = commit("second",first.next);
        ids(second,23);
        assertEquals("B",second.next);
        FeedPage last = commit("cycle",second.next);
        ids(last,24);
        assertEquals("",last.next);
    }

    @Test public void duplicatePageAndStalledCursorStop() throws Exception {
        String key = commit("first","").next;
        FeedPage repeated = commit("duplicate",key);
        ids(repeated);
        assertEquals("",repeated.next);
        assertEquals("",commit("same",key).next);
        assertEquals("",commit("echo","").next);
    }

    @Test public void missingKeysAndEmptyWidgetsStop() throws Exception {
        for (String key : new String[]{"missingKey","emptyKey","nullKey","empty","missing","wrong"})
            assertEquals(key,"",commit(key,"").next);
    }

    @Test public void uncommittedResponseDoesNotAdvanceAndRefreshResets() throws Exception {
        String key = commit("first","").next;
        AuthorPosts.parse(fixture.getJSONObject("second").toString());
        ids(commit("second",key),23);
        ids(commit("first",""),17,18,19,20);
        ids(commit("second",key),23);
    }

    @Test public void anonymousAndNicknameFallback() throws Exception {
        JSONObject p = new JSONObject();
        assertEquals("",AuthorPosts.uid(p));
        for (Object value : new Object[]{JSONObject.NULL, "", "  ", 123, "..", "null"})
            assertEquals("",AuthorPosts.uid(p.put("personaUid",value)));
        assertEquals("abc",AuthorPosts.uid(p.put("personaUid"," abc ")));
        assertEquals("",AuthorPosts.nickname(p));
        assertEquals("昵称",AuthorPosts.nickname(p.put("personaNickname"," 昵称 ")));
    }
}
