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
    final String uid;
    private final boolean nsfw;
    private final Set<Long> seen = new HashSet<>();
    private final Set<String> cursors = new HashSet<>();

    AuthorPosts(String uid, boolean nsfw) {
        this.uid = uid;
        this.nsfw = nsfw;
    }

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

    String path(String cursor) {
        return "v2/personae/" + encode(uid) + "/posts?nsfw=" + nsfw
                + (cursor.isEmpty() ? "" : "&pageKey=" + encode(cursor));
    }


    private static String key(JSONObject o, String field) {
        Object value = o.opt(field);
        if (!(value instanceof String) || ((String)value).trim().isEmpty()) return "";
        return (String)value;
    }

    private static void collect(LinkedHashMap<Long,JSONObject> items, JSONObject post) {
        if (post == null) return;
        long id;
        try { id = Long.parseLong(post.optString("id", "")); }
        catch (NumberFormatException bad) { return; }
        if (id <= 0) return;
        if (post.opt("title") instanceof String || post.opt("excerpt") instanceof String
                || post.opt("createdAt") instanceof String) items.putIfAbsent(id, post);
    }

    static FeedPage parse(String json) throws org.json.JSONException {
        JSONObject result = new JSONObject(json);
        String next = key(result, "nextKey");
        FeedPage page = new FeedPage(next.equals(key(result, "pageKey")) ? "" : next);
        JSONArray widgets = result.optJSONArray("widgets");
        if (widgets == null) return page;
        LinkedHashMap<Long,JSONObject> items = new LinkedHashMap<>();
        for (int i = 0; i < widgets.length(); i++) {
            JSONObject w = widgets.optJSONObject(i);
            if (w == null) continue;
            for (Iterator<String> it = w.keys(); it.hasNext();) {
                String name = it.next();
                String kind = name.toLowerCase(Locale.ROOT);
                if (kind.matches("ads?|advertisement[s]?|adwidget|adpost|banner|sponsored")) continue;
                Object item = w.opt(name);
                if (item instanceof JSONObject post) collect(items, post);
                else if (item instanceof JSONArray group) {
                    for (int j = 0; j < group.length(); j++) collect(items, group.optJSONObject(j));
                }
            }
        }
        page.posts.addAll(items.values());
        return page;
    }

    // UI thread. A cancelled request or failed refresh must not consume IDs or keys.
    void accept(FeedPage page, String requested) {
        if (requested.isEmpty()) {
            seen.clear();
            cursors.clear();
        } else cursors.add(requested);
        page.posts.removeIf(post -> !seen.add(post.optLong("id")));
        if (page.posts.isEmpty() || cursors.contains(page.next)) page.next = "";
    }
}
