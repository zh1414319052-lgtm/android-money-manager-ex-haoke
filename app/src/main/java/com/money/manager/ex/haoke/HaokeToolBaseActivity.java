/*
 * Haoke Community Edition Extension - Shared Base Activity & Style C Frosted Mint Helpers
 * GNU GPL v3.0
 */
package com.money.manager.ex.haoke;

import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.widget.AppCompatButton;
import androidx.core.content.ContextCompat;

import com.money.manager.ex.R;
import com.money.manager.ex.common.MmxBaseFragmentActivity;
import com.money.manager.ex.core.UIHelper;

public abstract class HaokeToolBaseActivity extends MmxBaseFragmentActivity {

    protected LinearLayout contentRoot;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_haoke_container);
        setDisplayHomeAsUpEnabled(true);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(getToolTitle());
        }
        contentRoot = findViewById(R.id.haoke_content_root);
        onBuildContent(contentRoot);
    }

    protected abstract String getToolTitle();

    protected abstract void onBuildContent(LinearLayout root);

    protected int dp(int value) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
    }

    protected int resolveAttrColor(int attr, int fallback) {
        TypedValue tv = new TypedValue();
        if (getTheme().resolveAttribute(attr, tv, true)) {
            if (tv.resourceId != 0) {
                try {
                    return ContextCompat.getColor(this, tv.resourceId);
                } catch (Exception ignored) {}
            }
            return tv.data;
        }
        return fallback;
    }

    protected boolean isDarkTheme() {
        return new UIHelper(this).isUsingDarkTheme();
    }

    protected LinearLayout createCard(ViewGroup parent) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        int padH = dp(16);
        int padV = dp(14);
        card.setPadding(padH, padV, padH, padV);

        card.setBackgroundResource(isDarkTheme()
                ? R.drawable.bg_haoke_glass_card_dark
                : R.drawable.bg_haoke_glass_card_light);
        card.setElevation(dp(3));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        card.setLayoutParams(lp);
        if (parent != null) parent.addView(card);
        return card;
    }

    protected TextView addSectionTitle(ViewGroup parent, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(resolveAttrColor(R.attr.haokeInkPrimary, Color.parseColor("#0F2537")));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        tv.setLayoutParams(lp);
        parent.addView(tv);
        return tv;
    }

    protected TextView addBodyText(ViewGroup parent, String text, int sizeSp, boolean secondary) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        tv.setLineSpacing(dp(2), 1.0f);
        tv.setTextColor(resolveAttrColor(
                secondary ? R.attr.haokeInkSecondary : R.attr.haokeInkPrimary,
                secondary ? Color.parseColor("#5C7285") : Color.parseColor("#0F2537")));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        tv.setLayoutParams(lp);
        parent.addView(tv);
        return tv;
    }

    protected Button createStyledButton(String text, boolean primary) {
        AppCompatButton btn = new AppCompatButton(this);
        btn.setText(text);
        btn.setAllCaps(false);
        btn.setStateListAnimator(null);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        btn.setTypeface(null, primary ? Typeface.BOLD : Typeface.NORMAL);
        btn.setMinHeight(dp(40));
        btn.setMinimumHeight(dp(40));

        if (primary) {
            btn.setBackgroundResource(R.drawable.bg_haoke_fab_pill);
            btn.setTextColor(Color.WHITE);
            btn.setElevation(dp(2));
        } else {
            GradientDrawable gd = new GradientDrawable();
            gd.setCornerRadius(dp(20));
            if (isDarkTheme()) {
                gd.setColor(ContextCompat.getColor(this, R.color.haoke_c_glass_pill_dark));
                gd.setStroke(dp(1), ContextCompat.getColor(this, R.color.haoke_c_glass_dark_stroke));
                btn.setTextColor(ContextCompat.getColor(this, R.color.haoke_c_ink_primary_dark));
            } else {
                gd.setColor(ContextCompat.getColor(this, R.color.haoke_c_glass_pill_bg));
                gd.setStroke(dp(1), ContextCompat.getColor(this, R.color.haoke_c_glass_card_stroke));
                btn.setTextColor(ContextCompat.getColor(this, R.color.haoke_c_ink_primary_light));
            }
            btn.setBackground(gd);
        }

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(4), dp(8), dp(4));
        btn.setLayoutParams(lp);
        btn.setPadding(dp(18), dp(8), dp(18), dp(8));
        HaokeMotionHelper.attachPressScale(btn, 0.96f);
        return btn;
    }

    protected LinearLayout createHorizontalRow(ViewGroup parent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        row.setLayoutParams(lp);
        if (parent != null) parent.addView(row);
        return row;
    }

    protected void toast(String msg) {
        HaokeDataStore.MAIN_HANDLER.post(() -> {
            if (!isFinishing()) {
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
            }
        });
    }

    protected void runAsync(Runnable backgroundWork) {
        HaokeDataStore.IO_EXECUTOR.execute(() -> {
            try {
                backgroundWork.run();
            } catch (Exception e) {
                toast("Error: " + e.getMessage());
            }
        });
    }

    protected void runUi(Runnable uiWork) {
        HaokeDataStore.MAIN_HANDLER.post(() -> {
            if (!isFinishing() && !isDestroyed()) {
                uiWork.run();
            }
        });
    }
}
