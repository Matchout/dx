package com.dcard.lite;

import java.io.*;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;
import org.junit.*;
import static org.junit.Assert.*;

public class ForumPostsTest {
    private JSONObject data;
    private ForumPosts forum;
    private static final String ROOT = "v2/forums/job/posts?limit=20&popular=";

    @Before public void setup() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/forum-pages.json")) {
            data = new JSONObject(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
        forum = new ForumPosts("job", true);
    }

    private FeedPage page(String key) throws Exception {
        return ForumPosts.parse(data.getJSONArray(key).toString());
    }

    private void fallback() throws Exception {
        assertTrue(forum.accept(page("empty")));
        assertEquals("v2/posts/infinityIndex?forum=job", forum.path());
        assertTrue(forum.accept(ForumPosts.lookup(() -> data.getJSONObject("index").toString())));
        assertEquals(ROOT + "false&before=5000000000", forum.path());
    }

    @Test public void shortHotPageThenLatestUsesRawTail() throws Exception {
        assertEquals(ROOT + "true", forum.path());
        FeedPage hot = page("hot");
        assertFalse(forum.accept(hot));
        assertEquals(3, hot.posts.size());
        assertEquals(ROOT + "true&before=80", forum.path());
        fallback();
        FeedPage latest = page("latest");
        assertFalse(forum.accept(latest));
        assertEquals(1, latest.posts.size());
        assertEquals(99L, latest.posts.get(0).getLong("id"));
        assertEquals(ROOT + "false&before=80", forum.path());
        assertFalse(forum.accept(page("older")));
        assertEquals(ROOT + "false&before=64", forum.path());
        assertFalse(forum.accept(page("empty")));
        assertTrue(forum.done());
    }

    @Test public void emptyHotStartsAtIndexAndRefreshStartsOver() throws Exception {
        fallback();
        assertFalse(forum.accept(page("older")));
        assertEquals(ROOT + "false&before=64", forum.path());
        assertEquals(ROOT + "true", new ForumPosts("job", true).path());
        assertEquals("v2/forums/other/posts?limit=20&popular=true", new ForumPosts("other", true).path());
        ForumPosts latest = new ForumPosts("job", false);
        assertEquals(ROOT + "false", latest.path());
        assertFalse(latest.accept(page("empty")));
        assertTrue(latest.done());
        assertEquals(ROOT + "false&before=64", forum.path());
    }

    @Test public void emptyOnBothSidesStops() throws Exception {
        fallback();
        assertFalse(forum.accept(page("empty")));
        assertTrue(forum.done());
    }

    @Test public void failedIndexIsTerminal() throws Exception {
        for (FeedPage index : new FeedPage[] {
                ForumPosts.lookup(() -> { throw new IOException(); }),
                ForumPosts.lookup(() -> data.getJSONObject("invalid").toString()),
                ForumPosts.lookup(() -> "malformed"),
                ForumPosts.lookup(() -> "{}") }) {
            forum = new ForumPosts("job", true);
            assertTrue(forum.accept(page("empty")));
            assertFalse(forum.accept(index));
            assertTrue(forum.done());
        }
    }

    @Test public void repeatedCursorAndLongerCycleStop() throws Exception {
        for (String key : new String[] {"same", "cycle"}) {
            forum = new ForumPosts("job", true);
            fallback();
            forum.accept(page("latest"));
            forum.accept(page("older"));
            assertFalse(forum.accept(page(key)));
            assertTrue(forum.done());
        }
    }

    @Test public void entirelyDuplicatePagesAreBounded() throws Exception {
        forum.accept(page("hot"));
        fallback();
        assertTrue(forum.accept(page("overlap")));
        assertEquals(ROOT + "false&before=95", forum.path());
        assertFalse(forum.accept(page("moreOverlap")));
        assertTrue(forum.done());
    }
}
