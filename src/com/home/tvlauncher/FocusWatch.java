package com.home.tvlauncher;

import android.view.View;
import android.view.ViewTreeObserver;

/**
 * A focus listener that lives only while its view is on screen (1.3.1).
 * A look change calls recreate(), and Android keeps the same window for the new screen. A listener added straight
 * to the window's ViewTreeObserver stays there after the old screen is gone and keeps that whole screen (views,
 * photos) in memory: one more per look change. This one is added when the view is attached and removed when it
 * is detached, so the old screen can go.
 */
final class FocusWatch {
    private FocusWatch() { }

    static void on(View view, final ViewTreeObserver.OnGlobalFocusChangeListener l) {
        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { v.getViewTreeObserver().addOnGlobalFocusChangeListener(l); }
            @Override public void onViewDetachedFromWindow(View v) { v.getViewTreeObserver().removeOnGlobalFocusChangeListener(l); }
        });
        if (view.isAttachedToWindow()) view.getViewTreeObserver().addOnGlobalFocusChangeListener(l);
    }
}
