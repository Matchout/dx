package com.dcard.lite;

import java.io.InterruptedIOException;
import okhttp3.Call;
import android.view.View;

/** Tracks one sequential page load, without cancelling a shared token refresh. */
final class RequestScope {
    private Call active;
    private boolean cancelled;

    synchronized Call track(Call next) throws InterruptedIOException {
        if (cancelled) throw new InterruptedIOException();
        return active = next;
    }

    synchronized void cancel() {
        cancelled = true;
        if (active != null) active.cancel();
        active = null;
    }

    synchronized boolean cancelled() { return cancelled; }

    private View attached;
    private Runnable onDetach;
    private final View.OnAttachStateChangeListener listener = new View.OnAttachStateChangeListener() {
        public void onViewAttachedToWindow(View v) {}
        public void onViewDetachedFromWindow(View v) {
            cancel();
            if (onDetach != null) onDetach.run();
            finish();
        }
    };

    // Both methods are called from the UI thread.
    void untilDetached(View view) {
        untilDetached(view, null);
    }

    void untilDetached(View view, Runnable onDetach) {
        this.onDetach = onDetach;
        attached = view;
        view.addOnAttachStateChangeListener(listener);
    }

    void finish() {
        if (attached != null) attached.removeOnAttachStateChangeListener(listener);
        attached = null;
        onDetach = null;
    }
}
