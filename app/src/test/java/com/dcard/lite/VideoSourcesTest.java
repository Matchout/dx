package com.dcard.lite;

import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class VideoSourcesTest {
    @Test public void parseNestedStreamsAndSkipPosters() throws Exception {
        VideoSources sources=new VideoSources();
        sources.add(new JSONObject().put("thumbnail","https://example.org/poster.webp")
                .put("url","https://megapx.dcard.tw/v1/videos/12345"),false);
        assertTrue(sources.list().isEmpty());
        sources.add(new JSONObject().put("streams",new JSONArray()
                .put(new JSONObject().put("hlsUrl","https://example.org/stream?x=3"))
                .put(new JSONObject().put("url","https://example.org/manifest.mpd"))),true);
        assertEquals(2,sources.list().size());
        assertEquals("application/x-mpegURL",sources.list().get(0).mime);
        assertEquals("application/dash+xml",sources.list().get(1).mime);
    }
    @Test public void rejectLocalAndDuplicateUrls() throws Exception {
        VideoSources sources=new VideoSources();
        sources.add(new JSONObject().put("url","file:///private.mp4")
                .put("sources",new JSONArray().put("https://example.org/a.mp4?key=abc")
                        .put("https://example.org/a.mp4?key=abc").put("http://example.org/b.mp4")),true);
        assertEquals(1,sources.list().size());
        assertEquals("https://example.org/a.mp4?key=abc",sources.list().get(0).url);
    }
}
