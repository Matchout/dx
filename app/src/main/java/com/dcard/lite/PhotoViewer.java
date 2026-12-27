package com.dcard.lite;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;
import java.util.function.Consumer;

final class PhotoViewer extends MediaDialog {
    interface Loader {
        void preview(int index, ImageView view);
        void load(int index, RequestScope scope, Consumer<Photo> result);
    }
    static final class Photo {
        final Bitmap bitmap;
        final String info;
        final Consumer<TextView> save;
        Photo(Bitmap bitmap,String info,Consumer<TextView> save) {
            this.bitmap=bitmap; this.info=info; this.save=save;
        }
    }
    private final ViewPager2 pager;
    private final TextView count,details,metadata;
    private final LinearLayout actions;
    private final ScrollView panel;
    private final Loader loader;
    private final int total;
    private Page active;
    private boolean bars=true;

    PhotoViewer(Activity a,int size,int start,Loader loader) {
        super(a);
        this.loader=loader;
        total=size;
        pager=new ViewPager2(a);
        pager.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        pager.setOffscreenPageLimit(1);
        root.addView(pager,new FrameLayout.LayoutParams(-1,-1));
        placeClose();
        count=button("",false);
        count.setMinHeight(dp(36));
        count.setTextSize(14);
        FrameLayout.LayoutParams top=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        top.topMargin=dp(14);
        root.addView(count,top);

        actions=new LinearLayout(a);
        actions.setGravity(Gravity.CENTER);
        actions.setPadding(dp(12),dp(12),dp(12),dp(16));
        FrameLayout.LayoutParams bottom=new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM);
        root.addView(actions,bottom);
        details=button("图片信息",false);
        details.setOnClickListener(v -> toggleInfo());
        actions.addView(details);
        panel=new ScrollView(a);
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(0xf21b1c21);
        bg.setCornerRadius(dp(18));
        panel.setBackground(bg);
        metadata=new TextView(a);
        metadata.setTextSize(14);
        metadata.setTextColor(0xffe3e6ec);
        metadata.setLineSpacing(dp(5),1);
        metadata.setPadding(dp(18),dp(14),dp(18),dp(14));
        metadata.setTextIsSelectable(true);
        panel.addView(metadata);
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM);
        lp.setMargins(dp(16),dp(66),dp(16),dp(78));
        root.addView(panel,lp);
        hideInfo();

        pager.setAdapter(new RecyclerView.Adapter<Page>() {
            @Override public int getItemCount() { return total; }
            @Override public Page onCreateViewHolder(ViewGroup parent,int type) { return new Page(); }
            @Override public void onBindViewHolder(Page page,int position) {
                page.index=position;
                page.thumb.setImageDrawable(null);
                loader.preview(position,page.thumb);
                page.image.setContentDescription("图片 "+(position+1)+"，双击缩放");
            }
            @Override public void onViewAttachedToWindow(Page page) {
                if (page.index==pager.getCurrentItem()) select(page);
            }
            @Override public void onViewDetachedFromWindow(Page page) {
                if (page==active) clearActive();
            }
        });
        pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback(){
            @Override public void onPageSelected(int index) {
                if (active!=null && active.index!=index) clearActive();
                updateCount(index);
                if (pager.getChildAt(0) instanceof RecyclerView list) {
                    RecyclerView.ViewHolder h=list.findViewHolderForAdapterPosition(index);
                    if (h instanceof Page p) select(p);
                }
            }
        });
        pager.setCurrentItem(start,false);
        updateCount(start);
    }

    private void updateCount(int i) { count.setText((i+1)+"  /  "+total); }

    private void select(Page page) {
        if (active==page) return;
        clearActive();
        active=page;
        updateCount(page.index);
        page.load();
    }

    private void clearActive() {
        if (active!=null) {
            if (active.scope!=null) active.scope.cancel();
            active.image.reset();
            active.image.setImageDrawable(null);
            active.thumb.setVisibility(View.VISIBLE);
            active.progress.setVisibility(View.GONE);
            active.retry.setVisibility(View.GONE);
            active=null;
        }
        if (actions.getChildCount()>1) actions.removeViewAt(1);
        metadata.setText("");
        hideInfo();
        details.setEnabled(false);
        details.setAlpha(.55f);
    }

    private void hideInfo() {
        panel.setVisibility(View.GONE);
        details.setText("图片信息");
    }
    private void toggleInfo() {
        if (panel.getVisibility()==View.VISIBLE) { hideInfo(); return; }
        panel.scrollTo(0,0);
        panel.setVisibility(View.VISIBLE);
        details.setText("收起信息");
    }
    private void toggleBars() {
        if (panel.getVisibility()==View.VISIBLE) { hideInfo(); return; }
        bars=!bars;
        for (View v:new View[]{close,count,actions}) {
            v.animate().cancel();
            if (bars) v.setVisibility(View.VISIBLE);
            v.animate().alpha(bars?1:0).setDuration(160).withEndAction(()->{
                if (!bars) v.setVisibility(View.INVISIBLE);
            }).start();
        }
    }

    @Override protected void onStop() {
        clearActive();
        pager.setAdapter(null);
        super.onStop();
    }

    private final class Page extends RecyclerView.ViewHolder {
        final ImageView thumb=new ImageView(host);
        final ZoomPhoto image=new ZoomPhoto(host);
        final ProgressBar progress=new ProgressBar(host);
        final TextView retry=button("图片加载失败 · 重试",false);
        int index;
        RequestScope scope;
        Page() {
            super(new FrameLayout(PhotoViewer.this.host));
            FrameLayout frame=(FrameLayout)itemView;
            frame.setLayoutParams(new RecyclerView.LayoutParams(-1,-1));
            thumb.setScaleType(ImageView.ScaleType.FIT_CENTER);
            frame.addView(thumb,new FrameLayout.LayoutParams(-1,-1));
            frame.addView(image,new FrameLayout.LayoutParams(-1,-1));
            image.setOnClickListener(v -> toggleBars());
            frame.addView(progress,new FrameLayout.LayoutParams(dp(34),dp(34),Gravity.CENTER));
            frame.addView(retry,new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER));
            retry.setOnClickListener(v -> load());
            retry.setVisibility(View.GONE);
            progress.setVisibility(View.GONE);
        }
        void load() {
            if (scope!=null) scope.cancel();
            RequestScope attempt=scope=new RequestScope();
            retry.setVisibility(View.GONE);
            progress.setVisibility(View.VISIBLE);
            loader.load(index,attempt,photo -> {
                if (active!=this || scope!=attempt || host.isDestroyed()) return;
                progress.setVisibility(View.GONE);
                if (photo==null || photo.bitmap==null) {
                    retry.setVisibility(View.VISIBLE);
                    return;
                }
                thumb.setVisibility(View.INVISIBLE);
                image.setImageBitmap(photo.bitmap);
                image.reset();
                metadata.setText(photo.info);
                details.setEnabled(true);
                details.setAlpha(1);
                TextView save=button("保存图片",true);
                save.setOnClickListener(v -> photo.save.accept(save));
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);
                lp.leftMargin=dp(12);
                actions.addView(save,lp);
            });
        }
    }
}
