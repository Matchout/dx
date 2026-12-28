package com.dcard.lite;

import org.json.JSONArray;
import org.json.JSONObject;
import java.net.URLEncoder;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Set;

/** One instance per author feed. Only commit pages after checking the view generation. */
final class AuthorPosts {
    // Official paging silently skips empty pages that still carry a nextKey. Bound the skips so a
    // broken cursor chain cannot spin forever.
    private static final int MAX_EMPTY_PAGES = 5;
    private static final int MAX_WIDGET_DEPTH = 4;

    final String uid;
    private final boolean nsfw;
    private final Set<Long> seen = new HashSet<>();
    private final Set<String> cursors = new HashSet<>();
    private int emptyPages;

    AuthorPosts(String uid, boolean nsfw) {
        this.uid = uid;
        this.nsfw = nsfw;
    }

    AuthorPosts fresh() { return new AuthorPosts(uid, nsfw); }

    static String uid(JSONObject post) {
        Object value = post.opt("personaUid");
        if (!(value instanceof String)) return "";
        String uid = ((String)value).trim();
        return uid.equals(".") || uid.equals("..") || uid.equalsIgnoreCase("null") ? "" : uid;
    }

    static String nickname(JSONObject post) {
        Object value = post.opt("personaNickname");
        return value instanceof String ? ((String)value).trim() : "";
    }

    private static String encode(String raw) {
        try { return URLEncoder.encode(raw, "UTF-8").replace("+", "%20"); }
        catch (java.io.UnsupportedEncodingException impossible) { throw new AssertionError(impossible); }
    }

    // The official OkHttp interceptor appends lang=<supported locale> to this @woe endpoint.
    String path(String cursor) {
        return "v2/personae/" + encode(uid) + "/posts?nsfw=" + nsfw + "&lang=zh-TW"
                + (cursor.isEmpty() ? "" : "&pageKey=" + encode(cursor));
    }


    private static String key(JSONObject o, String field) {
        Object value = o.opt(field);
        if (!(value instanceof String) || ((String)value).trim().isEmpty()) return "";
        return (String)value;
    }

    private static boolean isPost(JSONObject post) {
        long id;
        try { id = Long.parseLong(post.optString("id", "")); }
        catch (NumberFormatException bad) { return false; }
        if (id <= 0) return false;
        return post.opt("title") instanceof String || post.opt("excerpt") instanceof String
                || post.opt("createdAt") instanceof String;
    }

    private static boolean adKey(String name) {
        String kind = name.toLowerCase(Locale.ROOT);
        return kind.matches("ads?|advertisement[s]?|adwidget|adpost|banner|sponsored");
    }

    // Widgets are normally single-key objects such as {"post": {...}} or
    // {"pinnedPosts": [...]}, but tolerate a few extra wrappers (for example
    // {"data": {"posts": [...]}} or {"type": "post", "data": {...}}).
    private static void walk(LinkedHashMap<Long,JSONObject> items, Object node, int depth) {
        if (node == null || depth > MAX_WIDGET_DEPTH) return;
        if (node instanceof JSONArray array) {
            for (int i = 0; i < array.length(); i++) walk(items, array.opt(i), depth + 1);
            return;
        }
        if (!(node instanceof JSONObject obj)) return;
        if (adKey(obj.optString("type", ""))) return;
        if (isPost(obj)) { items.putIfAbsent(obj.optLong("id"), obj); return; }
        for (Iterator<String> it = obj.keys(); it.hasNext();) {
            String name = it.next();
            if (adKey(name)) continue;
            Object child = obj.opt(name);
            if (child instanceof JSONObject || child instanceof JSONArray)
                walk(items, child, depth + 1);
        }
    }

    static FeedPage parse(String json) throws org.json.JSONException {
        JSONObject result = new JSONObject(json);
        String next = key(result, "nextKey");
        FeedPage page = new FeedPage(next.equals(key(result, "pageKey")) ? "" : next);
        LinkedHashMap<Long,JSONObject> items = new LinkedHashMap<>();
        Object widgets = result.opt("widgets");
        if (widgets instanceof JSONArray || widgets instanceof JSONObject)
            walk(items, widgets, 0);
        page.posts.addAll(items.values());
        return page;
    }

    // UI thread. A cancelled request or failed refresh must not consume IDs or keys.
    // Returns true when the caller should immediately fetch the next page without publishing
    // this empty one (matches the official profile wall pager).
    boolean accept(FeedPage page, String requested) {
        if (requested.isEmpty()) {
            seen.clear();
            cursors.clear();
            emptyPages = 0;
        } else cursors.add(requested);
        boolean emptyPage = page.posts.isEmpty();
        page.posts.removeIf(post -> !seen.add(post.optLong("id")));
        if (page.next.isEmpty() || cursors.contains(page.next)) {
            page.next = "";
            return false;
        }
        if (emptyPage) {
            if (++emptyPages >= MAX_EMPTY_PAGES) {
                page.next = "";
                return false;
            }
            return true;
        }
        emptyPages = 0;
        // A page that only repeated already-seen posts is still treated as the end of the feed.
        if (page.posts.isEmpty()) page.next = "";
        return false;
    }
}
