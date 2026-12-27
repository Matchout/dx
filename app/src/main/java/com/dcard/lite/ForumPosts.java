package com.dcard.lite;

import java.util.HashSet;
import org.json.*;

/** One forum/tab traversal. Only the UI thread commits responses. */
final class ForumPosts {
    private enum Stage { HOT, INDEX, LATEST, END }

    private final String alias;
    private final HashSet<Long> seen = new HashSet<>();
    private final HashSet<String> cursors = new HashSet<>();
    private Stage stage;
    private String before = "";
    private boolean duplicatePage;

    ForumPosts(String encodedAlias, boolean hot) {
        alias = encodedAlias;
        stage = hot ? Stage.HOT : Stage.LATEST;
    }

    boolean indexing() { return stage == Stage.INDEX; }
    boolean done() { return stage == Stage.END; }

    String path() {
        if (done()) throw new IllegalStateException();
        if (indexing()) return "v2/posts/infinityIndex?forum=" + alias;
        return "v2/forums/" + alias + "/posts?limit=20&popular=" + (stage == Stage.HOT)
                + (before.isEmpty() ? "" : "&before=" + before);
    }

    interface IndexLookup { String get() throws Exception; }

    static FeedPage lookup(IndexLookup lookup) {
        try {
            long id = new JSONObject(lookup.get()).optLong("id");
            if (id > 0) return new FeedPage(Long.toString(id));
        } catch (Exception ignored) {
            // The optional index must not cause automatic footer retries.
        }
        return new FeedPage("");
    }

    static FeedPage parse(String json) throws JSONException {
        JSONArray array = new JSONArray(json);
        FeedPage page = new FeedPage("");
        for (int i = 0; i < array.length(); i++) {
            JSONObject post = array.optJSONObject(i);
            if (post == null || post.optLong("id") <= 0) continue;
            page.posts.add(post);
            page.next = Long.toString(post.optLong("id"));
        }
        return page;
    }

    // True means continue the same load without publishing an intermediate empty page.
    boolean accept(FeedPage page) {
        if (done()) return false;
        if (stage == Stage.HOT && page.posts.isEmpty()) {
            stage = Stage.INDEX;
            return true;
        }
        if (indexing()) {
            stage = Stage.LATEST;
            cursors.clear();
            duplicatePage = false;
        } else {
            // Advance by the raw last ID even if that post was already on the hot list.
            page.posts.removeIf(post -> !seen.add(post.optLong("id")));
            if (page.posts.isEmpty() && duplicatePage) page.next = "";
            duplicatePage = page.posts.isEmpty();
        }
        before = page.next;
        if (before.isEmpty() || !cursors.add(before)) stage = Stage.END;
        return !done() && page.posts.isEmpty();
    }
}
