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
    private AuthorPosts author;
    private String query, cursor = "", status = "加载更多";
    private ForumPosts forum;
    private boolean popular, busy, done, failed;
    private String diagnostic;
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
        if (alias != null) actions.enablePullRefresh(view);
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
        forum = newForum();
        diagnostic = null;
        busy = done = failed = false;
        status = "加载更多";
        notifyDataSetChanged();
        load();
    }

    private ForumPosts newForum() {
        return alias == null ? null : new ForumPosts(MainActivity.enc(alias), popular);
    }

    private void load() { load(false); }

    private void load(boolean refresh) {
        if (!view.isAttachedToWindow() || (!refresh && (busy || done))) return;
        if (refresh) {
            generation++;
            if (pending != null) pending.cancel();
        }
        if (refresh && posts.isEmpty()) {
            forum = newForum();
            done = false;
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
        request(refresh, oldStatus, ticket, scope, previous, refresh && !posts.isEmpty() ? newForum() : forum,
                refresh && author != null ? author.fresh() : author);
    }

    private void request(boolean refresh, String oldStatus, int ticket, RequestScope scope,
                         String previous, ForumPosts board, AuthorPosts wall) {
        final boolean index = board != null && board.indexing();
        final String path = board != null ? board.path() : wall != null ? wall.path(previous)
                : "v2/search/all?country=TW&field=all&highlight=true&nsfw=true&platform=android&sort=relevance&since=0&query="
                    + MainActivity.enc(query) + (previous.isEmpty() ? "" : "&nextKey=" + MainActivity.enc(previous));
        host.io.execute(() -> {
            FeedDiagnostic trace = board != null || wall != null
                    ? new FeedDiagnostic(board == null ? null : path) : null;
            try {
                FeedPage result = fetch(path, scope, board != null, index, trace);
                host.runOnUiThread(() -> {
                    if (generation != ticket || host.isDestroyed()) return;
                    if (trace != null) diagnostic = trace.result(null);
                    if (board != null && board.accept(result)) {
                        request(refresh, oldStatus, ticket, scope, previous, board, wall);
                        return;
                    }
                    if (wall != null && wall.accept(result, previous)) {
                        if (!refresh) cursor = result.next;
                        request(refresh, oldStatus, ticket, scope, result.next, board, wall);
                        return;
                    }
                    author = wall;
                    forum = board;
                    pending = null;
                    busy = false;
                    actions.loading(false);
                    ArrayList<JSONObject> page = result.posts;
                    if (refresh) posts.clear();
                    int start = posts.size();
                    posts.addAll(page);
                    cursor = board == null ? result.next : "";
                    done = board != null ? board.done() : cursor.isEmpty() || cursor.equals(previous);
                    status = "加载更多";
                    if (done) {
                        if (!posts.isEmpty()) status = "没有更多了";
                        else if (board != null) status = "暂无帖子（长按复制诊断）";
                        else status = author == null ? "没有结果" : "暂无公开帖子，点此重试";
                    }
                    publishPage(view, start, page.size());
                });
            } catch (Exception e) {
                host.runOnUiThread(() -> {
                    if (generation != ticket || host.isDestroyed()) return;
                    if (trace != null) diagnostic = trace.result(e);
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

    private FeedPage fetch(String path, RequestScope scope, boolean board, boolean index,
                           FeedDiagnostic trace) throws Exception {
        FeedPage page;
        if (index) return ForumPosts.lookup(() -> {
            try { return session.get(path, scope, trace); }
            catch (Exception e) {
                trace.failure(e);
                throw e;
            }
        });
        String json = session.get(path, scope, trace);
        if (board) page = ForumPosts.parse(json);
        else if (trace != null) page = AuthorPosts.parse(json);
        else {
            JSONObject result = new JSONObject(json);
            JSONArray array = result.getJSONArray("items");
            page = new FeedPage(result.isNull("nextKey") ? "" : result.optString("nextKey"));
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                JSONObject hit = item == null ? null : item.optJSONObject("searchPost");
                JSONObject post = hit == null ? null : hit.optJSONObject("post");
                if (post != null && post.optLong("id") > 0) page.posts.add(post);
            }
        }
        for (int i = 0; i < page.posts.size(); i++)
            page.posts.set(i, compact(page.posts.get(i)));
        return page;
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
            if (author != null || alias != null) r.itemView.setOnLongClickListener(v -> {
                String detail = diagnostic;
                host.showCopyDialog(detail == null || detail.isEmpty() ? status : detail);
                return true;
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
