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

    void untilDetached(View view) {
        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            public void onViewAttachedToWindow(View v) {}
            public void onViewDetachedFromWindow(View v) {
                cancel();
                v.removeOnAttachStateChangeListener(this);
            }
        });
    }
}
