package com.dcard.lite;

import android.animation.ObjectAnimator;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

/** Attached inside the page's scrollable area, below its header and tabs. */
final class ScrollActions extends FrameLayout {
    private final View scroller;
    private final ImageButton refresh, top;
    private final String label;
    private final ObjectAnimator spin;
    private boolean busy, showTop, keyboard;
    private Runnable reload;

    ScrollActions(LinearLayout page, View target, String label) {
        super(page.getContext());
        this.label=label;
        scroller=target;
        addView(target,new LayoutParams(-1,-1));
        refresh=button(label,R.drawable.ic_refresh,0xff1f6feb,0xffffffff,56,20);
        top=button("回到顶部",R.drawable.ic_to_top,0xfff9fbff,0xff195fcc,48,88);
        top.setVisibility(INVISIBLE);
        top.setAlpha(0f);
        top.setTranslationY(dp(10));
        top.setOnClickListener(v -> toTop());
        refresh.setOnClickListener(v -> {
            if (!busy && reload!=null && isAttachedToWindow()) reload.run();
        });
        spin=ObjectAnimator.ofFloat(refresh,View.ROTATION,0f,360f);
        spin.setDuration(850);
        spin.setRepeatCount(ObjectAnimator.INFINITE);
        spin.setInterpolator(new LinearInterpolator());
        if (target instanceof RecyclerView list) {
            list.setPadding(0,0,0,dp(148));
            list.setClipToPadding(false);
            list.addOnScrollListener(new RecyclerView.OnScrollListener() {
                @Override public void onScrolled(RecyclerView rv,int dx,int dy) { updateTop(); }
            });
        } else {
            target.setOnScrollChangeListener((v,x,y,oldX,oldY) -> updateTop());
        }
        target.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> updateTop());
        ViewCompat.setOnApplyWindowInsetsListener(this,(v,insets)->{
            keyboard=insets.isVisible(WindowInsetsCompat.Type.ime());
            refresh.setVisibility(keyboard ? INVISIBLE : VISIBLE);
            updateTop();
            return insets;
        });
        page.addView(this,new LinearLayout.LayoutParams(-1,0,1f));
    }

    void onRefresh(Runnable action) { reload=action; }

    void enablePullRefresh(RecyclerView list) {
        final int distance = dp(88);
        list.addOnItemTouchListener(new RecyclerView.SimpleOnItemTouchListener() {
            private float x, y;
            private boolean tracking;

            @Override public boolean onInterceptTouchEvent(RecyclerView view, MotionEvent event) {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    tracking = !busy && !view.canScrollVertically(-1);
                    x = event.getX();
                    y = event.getY();
                } else if (tracking) {
                    float dy = event.getY() - y;
                    if (busy || action == MotionEvent.ACTION_CANCEL || event.getPointerCount() != 1
                            || view.canScrollVertically(-1) || dy < -dp(8)) {
                        tracking = false;
                    } else if (action == MotionEvent.ACTION_UP) {
                        tracking = false;
                        if (dy >= distance && dy > Math.abs(event.getX() - x)) refresh.performClick();
                    }
                    if (!busy) refresh.setRotation(tracking ?
                            270f * Math.max(0f, Math.min(1f, dy / distance)) : 0f);
                }
                return false;
            }
        });
    }

    void loading(boolean value) {
        if (busy==value) return;
        busy=value;
        refresh.setEnabled(!busy);
        refresh.setContentDescription(busy ? "正在刷新" : label);
        refresh.setAlpha(busy ? .78f : 1f);
        updateSpin();
    }

    private int dp(int value) {
        return Math.round(value*getResources().getDisplayMetrics().density);
    }

    private ImageButton button(String description,int icon,int color,int tint,int size,int bottom) {
        ImageButton b=new ImageButton(getContext());
        b.setContentDescription(description);
        b.setTooltipText(description);
        b.setImageResource(icon);
        b.setColorFilter(tint);
        b.setPadding(0,0,0,0);
        GradientDrawable bg=new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(color);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x459ebdff),bg,null));
        b.setElevation(dp(5));
        LayoutParams lp=new LayoutParams(dp(size),dp(size),Gravity.BOTTOM|Gravity.END);
        lp.setMarginEnd(dp(18+(56-size)/2));
        lp.bottomMargin=dp(bottom);
        addView(b,lp);
        return b;
    }

    private void toTop() {
        if (scroller instanceof RecyclerView list) {
            list.stopScroll();
            LinearLayoutManager layout=(LinearLayoutManager)list.getLayoutManager();
            if (layout==null) return;
            if (layout.findFirstVisibleItemPosition()>8) layout.scrollToPositionWithOffset(0,0);
            else list.smoothScrollToPosition(0);
        } else {
            ((ScrollView)scroller).smoothScrollTo(0,0);
        }
    }

    private void updateTop() {
        int offset=scroller instanceof RecyclerView list ? list.computeVerticalScrollOffset() : scroller.getScrollY();
        int threshold=Math.min(dp(220),scroller.getHeight()/2);
        boolean visible=!keyboard && scroller.canScrollVertically(-1) &&
                (offset>=threshold || !scroller.canScrollVertically(1));
        if (visible==showTop) return;
        showTop=visible;
        top.animate().cancel();
        if (visible) top.setVisibility(VISIBLE);
        top.setEnabled(visible);
        top.animate().alpha(visible?1f:0f).translationY(visible?0:dp(10)).setDuration(160)
                .withEndAction(() -> { if (!showTop) top.setVisibility(INVISIBLE); }).start();
    }

    private void updateSpin() {
        if (busy && isAttachedToWindow() && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            if (!spin.isStarted()) spin.start();
        } else {
            spin.cancel();
            refresh.setRotation(0f);
        }
    }
    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateSpin();
        post(this::updateTop);
    }
    @Override protected void onDetachedFromWindow() {
        spin.cancel();
        top.animate().cancel();
        top.setAlpha(showTop?1f:0f);
        top.setTranslationY(showTop?0:dp(10));
        top.setVisibility(showTop?VISIBLE:INVISIBLE);
        super.onDetachedFromWindow();
    }
}
