package com.dcard.lite;

import android.view.*;
import android.widget.*;
import androidx.recyclerview.widget.*;
import org.json.*;
import java.util.ArrayList;
import java.util.function.Consumer;

final class Feed extends RecyclerView.Adapter<Feed.Row> {
    private final MainActivity host;
    private final ArrayList<JSONObject> posts = new ArrayList<>();
    private final RecyclerView view;
    private final ScrollActions actions;
    private final String alias;
    private final AuthorPosts author;
    private String query, cursor = "", status = "加载更多";
    private boolean popular, busy, done, failed;
    private int generation;
    private RequestScope pending;
    private final Consumer<Long> open;
    private final Session session;

    Feed(MainActivity host, LinearLayout root, String alias, Session session, Consumer<Long> open) {
        this(host, root, alias, null, session, open);
    }

    Feed(MainActivity host, LinearLayout root, String alias, AuthorPosts author,
         Session session, Consumer<Long> open) {
        this.author = author;
        this.host = host;
        this.alias = alias;
        this.session = session;
        this.open = open;
        view = new RecyclerView(host);
        view.setLayoutManager(new LinearLayoutManager(host));
        view.setAdapter(this);
        view.setItemAnimator(null);
        actions = new ScrollActions(root, view, author != null ? "刷新作者帖子" : alias == null ? "刷新搜索结果" : "刷新看板");
        actions.onRefresh(() -> load(true));
        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {}
            @Override public void onViewDetachedFromWindow(View v) {
                generation++;
                if (pending != null) pending.cancel();
                pending = null;
                if (!busy) return;
                busy = false;
                actions.loading(false);
                failed = true;
                status = done ? "没有更多了" : "加载已暂停，点此继续";
                notifyItemChanged(posts.size());
            }
        });
    }

    void reset(String q, boolean hot) {
        generation++;
        if (pending != null) pending.cancel();
        actions.loading(false);
        view.stopScroll();
        posts.clear();
        query = q;
        cursor = "";
        popular = hot;
        busy = done = failed = false;
        status = "加载更多";
        notifyDataSetChanged();
        load();
    }

    private void load() { load(false); }

    private void load(boolean refresh) {
        if (!view.isAttachedToWindow() || (!refresh && (busy || done))) return;
        if (refresh) {
            generation++;
            if (pending != null) pending.cancel();
        }
        final String oldStatus = status;
        if (refresh || posts.isEmpty()) actions.loading(true);
        busy = true;
        failed = false;
        status = "加载中…";
        notifyItemChanged(posts.size());
        final int ticket = generation;
        RequestScope scope = pending = new RequestScope();
        final String previous = refresh ? "" : cursor;
        final String path = author != null ? author.path(previous) : alias == null
                ? "v2/search/all?country=TW&field=all&highlight=true&nsfw=true&platform=android&sort=relevance&since=0&query="
                    + MainActivity.enc(query) + (previous.isEmpty() ? "" : "&nextKey=" + MainActivity.enc(previous))
                : "v2/forums/" + MainActivity.enc(alias) + "/posts?limit=20&popular=" + popular
                    + (previous.isEmpty() ? "" : "&before=" + previous);
        host.io.execute(() -> {
            try {
                String json = session.get(path, scope);
                FeedPage result;
                if (author == null) result = parseFeed(json);
                else {
                    result = AuthorPosts.parse(json);
                    for (int i = 0; i < result.posts.size(); i++)
                        result.posts.set(i, compact(result.posts.get(i)));
                }
                host.runOnUiThread(() -> {
                    if (generation != ticket || host.isDestroyed()) return;
                    pending = null;
                    busy = false;
                    actions.loading(false);
                    if (author != null) author.accept(result, previous);
                    ArrayList<JSONObject> page = result.posts;
                    String next = result.next;
                    if (refresh) posts.clear();
                    int start = posts.size();
                    posts.addAll(page);
                    cursor = next;
                    done = cursor.isEmpty() || cursor.equals(previous);
                    status = done ? (posts.isEmpty() ? (author == null ? "没有结果" : "暂无公开帖子，点此重试") : "没有更多了") : "加载更多";
                    publishPage(view, start, page.size());
                });
            } catch (Exception e) {
                host.runOnUiThread(() -> {
                    if (generation != ticket || host.isDestroyed()) return;
                    pending = null;
                    busy = false;
                    actions.loading(false);
                    if (refresh && !posts.isEmpty()) {
                        status = done ? oldStatus : "加载更多";
                        notifyItemChanged(posts.size());
                        if (view.isAttachedToWindow())
                            Toast.makeText(host,"刷新失败，已保留原列表",Toast.LENGTH_SHORT).show();
                        return;
                    }
                    failed = true;
                    status = "加载失败，点此重试";
                    notifyItemChanged(posts.size());
                });
            }
        });
    }

    private static JSONObject compact(JSONObject p) throws JSONException {
        JSONObject small = new JSONObject();
        for (String key : FIELDS) small.put(key, p.opt(key));
        return small;
    }

    private FeedPage parseFeed(String json) throws JSONException {
        ArrayList<JSONObject> page = new ArrayList<>();
        JSONObject result = alias == null ? new JSONObject(json) : null;
        JSONArray array = result == null ? new JSONArray(json) : result.optJSONArray("items");
        if (array == null) throw new IllegalArgumentException();
        for (int i=0; i<array.length(); i++) {
            JSONObject p = array.optJSONObject(i);
            if (result != null && p != null) {
                JSONObject hit = p.optJSONObject("searchPost");
                p = hit == null ? null : hit.optJSONObject("post");
            }
            if (p == null || p.optLong("id") <= 0) continue;
            page.add(compact(p));
        }
        String next = result != null ? (result.isNull("nextKey") ? "" : result.optString("nextKey"))
                : array.length()<20 || page.isEmpty() ? "" : page.get(page.size()-1).getString("id");
        FeedPage parsed = new FeedPage(next);
        parsed.posts.addAll(page);
        return parsed;
    }

    // The only row before the first response is the footer. Retaining that
    // anchor while inserting above it can jump straight to the next page.
    static void publishPage(RecyclerView list, int start, int added) {
        RecyclerView.Adapter<?> adapter = list.getAdapter();
        if (start == 0) {
            list.stopScroll();
            adapter.notifyDataSetChanged();
            ((LinearLayoutManager)list.getLayoutManager()).scrollToPositionWithOffset(0, 0);
        } else {
            if (added > 0) adapter.notifyItemRangeInserted(start, added);
            adapter.notifyItemChanged(start + added);
        }
    }

    private static final String[] FIELDS = {"id","title","excerpt","forumName","likeCount","commentCount","createdAt"};
    @Override public int getItemCount() { return posts.size()+1; }
    @Override public int getItemViewType(int i) { return i == posts.size() ? 1 : 0; }
    @Override public Row onCreateViewHolder(ViewGroup parent, int type) {
        return new Row(host, type);
    }
    @Override public void onViewAttachedToWindow(Row r) {
        if (r.getItemViewType() == 1) scheduleNext(r);
    }

    private void scheduleNext(Row r) {
        if (done || busy || failed) return;
        int ticket = generation;
        int size = posts.size();
        view.post(() -> {
            if (ticket == generation && !failed && posts.size() == size
                    && r.itemView.isAttachedToWindow() && r.getBindingAdapterPosition() == size) load();
        });
    }

    @Override public void onBindViewHolder(Row r, int i) {
        if (i == posts.size()) {
            r.title.setText(status);
            r.itemView.setOnClickListener(v -> {
                if (!busy) load(author != null && done && posts.isEmpty());
            });
            if (r.itemView.isAttachedToWindow()) scheduleNext(r);
            return;
        }
        JSONObject p = posts.get(i);
        String title = p.optString("title"), excerpt = p.optString("excerpt"), forum = p.optString("forumName");
        r.title.setText(title);
        r.excerpt.setText(excerpt);
        r.excerpt.setVisibility(excerpt.isEmpty() ? View.GONE : View.VISIBLE);
        r.meta.setText((forum.isEmpty() ? "" : forum + " · ") + "♥ " + p.optInt("likeCount")
                + "   💬 " + p.optInt("commentCount") + "   " + MainActivity.fmtTime(p.optString("createdAt")));
        r.itemView.setOnClickListener(v -> open.accept(p.optLong("id")));
        r.itemView.setOnLongClickListener(v -> {
            host.showCopyDialog(title + (excerpt.isEmpty() ? "" : "\n" + excerpt));
            return true;
        });
    }

    static final class Row extends RecyclerView.ViewHolder {
        final TextView title, excerpt, meta;
        Row(MainActivity a, int type) {
            super(a.card());
            LinearLayout box = (LinearLayout)itemView;
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(-1,-2);
            lp.setMargins(a.dp(12),a.dp(6),a.dp(12),a.dp(6));
            box.setLayoutParams(lp);
            title = label(box, type==0 ? 16 : 13, type==0 ? 0xff1a1d21 : 0xff1f6feb);
            if (type == 1) title.setGravity(Gravity.CENTER);
            else title.setTypeface(null, android.graphics.Typeface.BOLD);
            excerpt = type == 0 ? label(box,13,0xff5f6672) : null;
            meta = type == 0 ? label(box,11,0xff5f6672) : null;
        }
        TextView label(LinearLayout box, int size, int color) {
            TextView t = new TextView(box.getContext());
            t.setTextColor(color);
            t.setTextSize(size);
            t.setMaxLines(2);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            int pad=Math.round(3*box.getResources().getDisplayMetrics().density);
            t.setPadding(0,pad,0,pad);
            box.addView(t);
            return t;
        }
    }
}
