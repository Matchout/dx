package com.dcard.lite;

import android.app.Activity;
import android.graphics.*;
import android.os.Bundle;
import android.util.Log;
import android.view.*;
import android.widget.ImageView;
import java.util.Collections;
import java.util.function.Consumer;

/** Debug-only activity. No account, intent URLs or network access needed. */
public final class MediaProbe extends Activity {
    private MediaDialog viewer;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String mode=getIntent().getStringExtra("mode");
        if ("list".equals(mode) || "article".equals(mode)) {
            ScrollProbe.run(this,"list".equals(mode));
            return;
        }
        if ("photos".equals(mode)) {
            viewer=new PhotoViewer(this,3,1,new PhotoViewer.Loader(){
                @Override public void preview(int index,ImageView view) { }
                @Override public void load(int index,RequestScope scope,Consumer<PhotoViewer.Photo> result) {
                    Bitmap image=Bitmap.createBitmap(index==1?800:320,index==1?320:800,Bitmap.Config.ARGB_8888);
                    image.eraseColor(index==1?0xff2563eb:0xff099977);
                    result.accept(new PhotoViewer.Photo(image,"Sample",btn -> {}));
                    getWindow().getDecorView().postDelayed(() -> {
                        ZoomPhoto v=shown(viewer.root);
                        if (v==null || v.getDrawable()==null) return;
                        RectF area=new RectF(0,0,v.getDrawable().getIntrinsicWidth(),v.getDrawable().getIntrinsicHeight());
                        v.getImageMatrix().mapRect(area);
                        if (Math.abs(area.centerX()-v.getWidth()/2f)<2 && Math.abs(area.centerY()-v.getHeight()/2f)<2)
                            Log.i("MediaProbe","centered "+index);
                    },700);
                }
            });
        } else {
            if (!"mp4".equals(mode) && !"m3u8".equals(mode) && !"mpd".equals(mode)) {finish();return;}
            VideoViewer video=new VideoViewer(this,Runnable::run,
                    scope -> Collections.singletonList(new VideoSources.Source("asset:///test."+mode,null)));
            video.rendered=() -> Log.i("MediaProbe","first-frame "+mode);
            viewer=video;
        }
        viewer.setOnDismissListener(d -> finish());
        viewer.show();
    }
    private ZoomPhoto shown(View view) {
        if (view instanceof ZoomPhoto z && z.getDrawable()!=null) return z;
        if (view instanceof ViewGroup g) for (int i=0;i<g.getChildCount();i++) {
            ZoomPhoto z=shown(g.getChildAt(i));
            if (z!=null) return z;
        }
        return null;
    }
    @Override protected void onDestroy() {
        if (viewer!=null) viewer.dismiss();
        super.onDestroy();
    }
}
