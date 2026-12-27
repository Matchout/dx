package com.dcard.lite;

import android.content.Context;
import android.graphics.Matrix;
import android.view.*;
import android.widget.ImageView;
import android.animation.ValueAnimator;

/** Fit the whole image first. Only claim horizontal drags while zoomed. */
final class ZoomPhoto extends ImageView {
    private float zoom=1, dx, dy, lastX, lastY;
    private final Matrix matrix = new Matrix();
    private final GestureDetector taps;
    private final ScaleGestureDetector pinch;
    private ValueAnimator animation;

    ZoomPhoto(Context context) {
        super(context);
        setScaleType(ScaleType.MATRIX);
        pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                scale(zoom*d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                return true;
            }
        });
        pinch.setQuickScaleEnabled(false);
        taps = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) { return performClick(); }
            @Override public boolean onDoubleTap(MotionEvent e) {
                float x=e.getX(), y=e.getY();
                animation=ValueAnimator.ofFloat(zoom,zoom>1.01f ? 1f : 2.5f);
                animation.setDuration(200);
                animation.addUpdateListener(a -> scale((Float)a.getAnimatedValue(),x,y));
                animation.start();
                return true;
            }
        });
    }

    @Override protected void onSizeChanged(int w,int h,int ow,int oh) {
        super.onSizeChanged(w,h,ow,oh);
        reset();
    }

    void reset() {
        if (animation!=null) animation.cancel();
        zoom=1; dx=dy=0;
        render();
    }

    private void scale(float target,float x,float y) {
        float next=Math.min(8f,Math.max(1f,target));
        dx+=(x-getWidth()/2f-dx)*(1-next/zoom);
        dy+=(y-getHeight()/2f-dy)*(1-next/zoom);
        zoom=next;
        render();
    }

    private void render() {
        if (getDrawable()==null || getWidth()==0 || getHeight()==0) return;
        float w=getDrawable().getIntrinsicWidth(), h=getDrawable().getIntrinsicHeight();
        if (w<=0 || h<=0) return;
        float fit=Math.min(getWidth()/w,getHeight()/h)*zoom;
        float left=(getWidth()-w*fit)/2, top=(getHeight()-h*fit)/2;
        dx=left>=0 ? 0 : Math.max(left,Math.min(-left,dx));
        dy=top>=0 ? 0 : Math.max(top,Math.min(-top,dy));
        matrix.setScale(fit,fit);
        matrix.postTranslate(left+dx,top+dy);
        setImageMatrix(matrix);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int action=e.getActionMasked();
        if (action==MotionEvent.ACTION_DOWN || action==MotionEvent.ACTION_POINTER_DOWN) {
            if (animation!=null) animation.cancel();
            getParent().requestDisallowInterceptTouchEvent(zoom>1.01f || e.getPointerCount()>1);
        }
        pinch.onTouchEvent(e);
        taps.onTouchEvent(e);
        int pointer=action==MotionEvent.ACTION_POINTER_UP && e.getActionIndex()==0 ? 1 : 0;
        float x=e.getX(pointer),y=e.getY(pointer);
        if (action==MotionEvent.ACTION_MOVE && e.getPointerCount()==1 && zoom>1.01f) {
            float old=dx;
            dx+=x-lastX; dy+=y-lastY;
            render();
            if (old==dx && Math.abs(x-lastX)>Math.abs(y-lastY))
                getParent().requestDisallowInterceptTouchEvent(false);
        }
        if (action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL) {
            getParent().requestDisallowInterceptTouchEvent(false);
            if (zoom<=1.01f && (animation==null || !animation.isRunning())) reset();
        }
        lastX=x; lastY=y;
        return true;
    }
}
