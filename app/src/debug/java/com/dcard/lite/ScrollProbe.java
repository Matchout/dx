package com.dcard.lite;

import android.app.Activity;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

/** Offline interaction checks for the same controls used by the feed and article. */
final class ScrollProbe {
    static void run(Activity a, boolean feed) {
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        View scroller;
        int[] rows = {1};
        if (feed) {
            RecyclerView list = new RecyclerView(a);
            list.setItemAnimator(null);
            list.setLayoutManager(new LinearLayoutManager(a));
            list.setAdapter(new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
                @Override public int getItemCount() { return rows[0]; }
                @Override public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup p,int type) {
                    TextView label = new TextView(a);
                    label.setLayoutParams(new RecyclerView.LayoutParams(-1,180));
                    return new RecyclerView.ViewHolder(label) {};
                }
                @Override public void onBindViewHolder(RecyclerView.ViewHolder h,int pos) {
                    ((TextView)h.itemView).setText("Row " + pos);
                }
            });
            scroller = list;
        } else {
            ScrollView page = new ScrollView(a);
            LinearLayout longContent = new LinearLayout(a);
            longContent.setOrientation(LinearLayout.VERTICAL);
            for (int i=0;i<150;i++) {
                TextView paragraph=new TextView(a);
                paragraph.setText("Article paragraph " + i);
                paragraph.setMinHeight(160);
                longContent.addView(paragraph);
            }
            page.addView(longContent,new FrameLayout.LayoutParams(-1,-2));
            scroller = page;
        }
        ScrollActions actions = new ScrollActions(root, scroller, "刷新");
        int[] requests = {0};
        actions.onRefresh(() -> { requests[0]++; actions.loading(true); });
        a.setContentView(root);
        if (scroller instanceof RecyclerView list) {
            LinearLayoutManager layout = (LinearLayoutManager)list.getLayoutManager();
            list.postDelayed(() -> {
                check(list.getChildCount()==1, "initial loading row");
                rows[0]=21;
                Feed.publishPage(list,0,20);
                list.postDelayed(() -> {
                    check(layout.findFirstVisibleItemPosition()==0 && !list.canScrollVertically(-1),
                            "first batch must start at row 0");
                    Log.i("MediaProbe","First page anchored at 0");
                    layout.scrollToPositionWithOffset(5,-27);
                    list.postDelayed(() -> {
                        int first=layout.findFirstVisibleItemPosition();
                        check(first==5, "fixture scroll");
                        int offset=layout.findViewByPosition(first).getTop();
                        rows[0]=251;
                        Feed.publishPage(list,20,230);
                        list.postDelayed(() -> {
                            check(layout.findFirstVisibleItemPosition()==first
                                    && layout.findViewByPosition(first).getTop()==offset, "append moved list");
                            a.setContentView(new FrameLayout(a));
                            a.setContentView(root);
                            list.postDelayed(() -> {
                                check(layout.findFirstVisibleItemPosition()==first
                                        && layout.findViewByPosition(first).getTop()==offset, "return moved list");
                                Log.i("MediaProbe","Append and reattach kept row and pixel offset");
                                Feed.publishPage(list,0,250);
                            },350);
                        },350);
                    },350);
                },350);
            },400);
        }
        String kind = feed ? "list" : "article";
        actions.postDelayed(() -> {
            View refresh = actions.getChildAt(1);
            View top = actions.getChildAt(2);
            check(refresh.isShown() && !top.isShown(), "initial visibility");
            refresh.performClick();
            refresh.performClick();
            check(requests[0]==1 && !refresh.isEnabled(), "single request");
            actions.loading(false);
            check(refresh.isEnabled(), "refresh enabled");
            if (scroller instanceof RecyclerView rv) rv.scrollToPosition(175);
            else {
                check(scroller.canScrollVertically(1), "fixture must have vertical overflow");
                scroller.scrollTo(0,16000);
            }
            actions.postDelayed(() -> {
                check(scroller.canScrollVertically(-1), "content has not scrolled");
                check(top.isShown(), "top button did not appear");
                top.performClick();
                actions.postDelayed(() -> {
                    check(!scroller.canScrollVertically(-1) && !top.isShown(), "back to top");
                    check(requests[0]==1, "return must not refresh");
                    Log.i("MediaProbe","FAB passed "+kind);
                },1100);
            },650);
        },feed ? 3000 : 850);
    }

    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }
}
