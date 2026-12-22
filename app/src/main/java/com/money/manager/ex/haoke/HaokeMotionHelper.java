/*
 * Haoke Community Edition - Compositor-Only Motion & Reduced-Motion Helper
 * GNU GPL v3.0
 */
package com.money.manager.ex.haoke;

import android.content.Context;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.interpolator.view.animation.FastOutSlowInInterpolator;

public final class HaokeMotionHelper {

    private static final DecelerateInterpolator PRESS_DOWN_INTERP = new DecelerateInterpolator(1.5f);
    private static final FastOutSlowInInterpolator RELEASE_INTERP = new FastOutSlowInInterpolator();

    private HaokeMotionHelper() {}

    public static boolean isReducedMotion(Context ctx) {
        if (ctx == null) return false;
        try {
            float scale = Settings.Global.getFloat(
                    ctx.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1.0f);
            return scale <= 0.01f;
        } catch (Exception ignored) {
            return false;
        }
    }

    /**
     * Compositor-only press feedback (scaleX/scaleY only) with instant ACTION_CANCEL recovery.
     */
    public static void attachPressScale(View view, float pressedScale) {
        if (view == null) return;
        view.setOnTouchListener((v, event) -> {
            if (isReducedMotion(v.getContext())) {
                return false;
            }
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                v.animate().cancel();
                v.animate()
                        .scaleX(pressedScale)
                        .scaleY(pressedScale)
                        .setDuration(90)
                        .setInterpolator(PRESS_DOWN_INTERP)
                        .start();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                v.animate().cancel();
                v.animate()
                        .scaleX(1.0f)
                        .scaleY(1.0f)
                        .setDuration(140)
                        .setInterpolator(RELEASE_INTERP)
                        .start();
            }
            return false;
        });
    }

    /**
     * Gentle first-paint entrance stagger (translationY + alpha only).
     */
    public static void playEntrance(View view, int index) {
        if (view == null || isReducedMotion(view.getContext())) return;
        float offsetPx = 10f * view.getResources().getDisplayMetrics().density;
        view.animate().cancel();
        view.setAlpha(0f);
        view.setTranslationY(offsetPx);
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(Math.min(index, 5) * 35L)
                .setDuration(220)
                .setInterpolator(RELEASE_INTERP)
                .start();
    }

    /**
     * Subtle crossfade pulse when toggling balance privacy visibility.
     */
    public static void pulsePrivacySwap(View... views) {
        if (views == null) return;
        for (View v : views) {
            if (v == null || isReducedMotion(v.getContext())) continue;
            v.animate().cancel();
            v.setAlpha(0.35f);
            v.animate()
                    .alpha(1f)
                    .setDuration(160)
                    .setInterpolator(RELEASE_INTERP)
                    .start();
        }
    }
}
