/*
 * Haoke Community Edition Extension - Feature 6
 * Monthly Financial Health & Budget Alert Dashboard Activity
 * GNU GPL v3.0
 */
package com.money.manager.ex.haoke;

import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.Calendar;
import java.util.Locale;

public class HaokeHealthDashboardActivity extends HaokeToolBaseActivity {

    private int curYear;
    private int curMonth;
    private TextView monthLabel;
    private LinearLayout reportContainer;

    @Override
    protected String getToolTitle() {
        return HaokeDataStore.tr(this, "月度财务健康体检与预算预警", "Monthly Health & Budget Alerts");
    }

    @Override
    protected void onBuildContent(LinearLayout root) {
        Calendar now = Calendar.getInstance();
        curYear = now.get(Calendar.YEAR);
        curMonth = now.get(Calendar.MONTH) + 1;

        LinearLayout navCard = createCard(root);
        LinearLayout navRow = createHorizontalRow(navCard);
        navRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        Button prevBtn = createStyledButton("<", false);
        prevBtn.setMinWidth(0);
        prevBtn.setMinimumWidth(0);
        prevBtn.setPadding(0, 0, 0, 0);
        LinearLayout.LayoutParams arrowLp = new LinearLayout.LayoutParams(dp(44), dp(40));
        prevBtn.setLayoutParams(arrowLp);

        monthLabel = new TextView(this);
        monthLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        monthLabel.setTypeface(null, Typeface.BOLD);
        monthLabel.setGravity(android.view.Gravity.CENTER);
        monthLabel.setSingleLine(true);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        monthLabel.setLayoutParams(mlp);

        Button nextBtn = createStyledButton(">", false);
        nextBtn.setMinWidth(0);
        nextBtn.setMinimumWidth(0);
        nextBtn.setPadding(0, 0, 0, 0);
        LinearLayout.LayoutParams nextLp = new LinearLayout.LayoutParams(dp(44), dp(40));
        nextLp.setMarginEnd(dp(10));
        nextBtn.setLayoutParams(nextLp);

        Button thisBtn = createStyledButton(HaokeDataStore.tr(this, "本月", "Now"), true);
        thisBtn.setMinWidth(0);
        thisBtn.setMinimumWidth(0);
        thisBtn.setPadding(dp(18), 0, dp(18), 0);
        thisBtn.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)));

        prevBtn.setOnClickListener(v -> {
            curMonth--;
            if (curMonth < 1) { curMonth = 12; curYear--; }
            refresh();
        });
        nextBtn.setOnClickListener(v -> {
            curMonth++;
            if (curMonth > 12) { curMonth = 1; curYear++; }
            refresh();
        });
        thisBtn.setOnClickListener(v -> {
            Calendar c = Calendar.getInstance();
            curYear = c.get(Calendar.YEAR);
            curMonth = c.get(Calendar.MONTH) + 1;
            refresh();
        });

        navRow.addView(prevBtn);
        navRow.addView(monthLabel);
        navRow.addView(nextBtn);
        navRow.addView(thisBtn);

        reportContainer = new LinearLayout(this);
        reportContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(reportContainer);

        refresh();
    }

    private void refresh() {
        monthLabel.setText(String.format(Locale.US, "%04d-%02d", curYear, curMonth));
        int y = curYear;
        int m = curMonth;
        runAsync(() -> {
            HaokeFinanceEngine.MonthlyHealthReport rep = HaokeFinanceEngine.analyzeMonth(this, y, m);
            runUi(() -> renderReport(rep));
        });
    }

    private void renderReport(HaokeFinanceEngine.MonthlyHealthReport rep) {
        reportContainer.removeAllViews();

        // 1. Core KPI card
        LinearLayout kpiCard = createCard(reportContainer);
        addSectionTitle(kpiCard, HaokeDataStore.tr(this, "核心健康指标", "Key Health Metrics"));
        addBodyText(kpiCard, String.format(Locale.US, "%s: %s   |   %s: %s",
                HaokeDataStore.tr(this, "本月收入", "Income"), HaokeDataStore.formatMoney(rep.income),
                HaokeDataStore.tr(this, "本月支出", "Expense"), HaokeDataStore.formatMoney(rep.expense)), 15, false);

        TextView savTv = addBodyText(kpiCard, String.format(Locale.US, "%s: %s (%.1f%%)",
                HaokeDataStore.tr(this, "净结余 / 储蓄率", "Net Savings / Rate"),
                HaokeDataStore.formatMoney(rep.netSavings), rep.savingsRatePct), 15, false);
        savTv.setTypeface(null, Typeface.BOLD);
        savTv.setTextColor(rep.netSavings >= 0 ? 0xFF2E7D32 : 0xFFC62828);

        String momStr = rep.prevMonthExpense > 0
                ? String.format(Locale.US, "%+.1f%%", rep.momExpenseDeltaPct)
                : HaokeDataStore.tr(this, "无上月数据", "No prev month");
        addBodyText(kpiCard, HaokeDataStore.tr(this, "支出环比上月：", "MoM Expense Change: ") + momStr, 13, true);
        addBodyText(kpiCard, String.format(Locale.US, "%s: %s (-%s)",
                HaokeDataStore.tr(this, "剔除待报销后真实支出", "Real Spend (Excl. Reimburse)"),
                HaokeDataStore.formatMoney(rep.adjustedRealExpense),
                HaokeDataStore.formatMoney(rep.pendingReimburseAmount)), 13, true);

        if (rep.totalBudget > 0) {
            addBodyText(kpiCard, String.format(Locale.US,
                    HaokeDataStore.tr(this, "剩余 %d 天安全日均可用额度：%s / 天", "%d days left | Daily safe spend: %s / day"),
                    rep.remainingDaysInMonth, HaokeDataStore.formatMoney(rep.dailySafeSpend)), 14, false);

            ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            pb.setMax(100);
            pb.setProgress(Math.min(100, (int) Math.round(rep.totalBudgetUsedPct)));
            pb.setProgressTintList(ColorStateList.valueOf(alertColor(rep.overallAlertLevel)));
            kpiCard.addView(pb);

            TextView bs = addBodyText(kpiCard, String.format(Locale.US,
                    HaokeDataStore.tr(this, "总预算进度：%s / %s (%.1f%%) %s", "Total Budget: %s / %s (%.1f%%) %s"),
                    HaokeDataStore.formatMoney(rep.expense), HaokeDataStore.formatMoney(rep.totalBudget),
                    rep.totalBudgetUsedPct, alertBadge(rep.overallAlertLevel)), 13, false);
            bs.setTextColor(alertColor(rep.overallAlertLevel));
        } else {
            addBodyText(kpiCard, HaokeDataStore.tr(this,
                    "提示：在预算模块设置本月或本年预算后自动启用三色超支预警。",
                    "Tip: Set a monthly or yearly budget to activate traffic-light alerts."), 12, true);
        }

        // 2. Category Budget Alerts card
        if (!rep.budgetRows.isEmpty()) {
            LinearLayout bCard = createCard(reportContainer);
            addSectionTitle(bCard, HaokeDataStore.tr(this, "分类预算红橙绿预警", "Category Budget Alerts"));
            for (HaokeFinanceEngine.CategoryBudgetRow row : rep.budgetRows) {
                TextView tv = addBodyText(bCard, String.format(Locale.US, "%s  %s / %s (%.1f%%) %s",
                        row.categoryName, HaokeDataStore.formatMoney(row.actualSpent),
                        HaokeDataStore.formatMoney(row.budgetAmount), row.usedPct, alertBadge(row.alertLevel)), 13, false);
                tv.setTextColor(alertColor(row.alertLevel));
                ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
                pb.setMax(100);
                pb.setProgress(Math.min(100, (int) Math.round(row.usedPct)));
                pb.setProgressTintList(ColorStateList.valueOf(alertColor(row.alertLevel)));
                bCard.addView(pb);
            }
        }

        // 3. Top Spending Categories card
        LinearLayout topCard = createCard(reportContainer);
        addSectionTitle(topCard, HaokeDataStore.tr(this, "本月支出 TOP 分类排行", "Top Spending Categories"));
        if (rep.topCategories.isEmpty()) {
            addBodyText(topCard, HaokeDataStore.tr(this, "本月暂无支出记录。", "No expense records in this month."), 13, true);
        } else {
            for (int i = 0; i < rep.topCategories.size(); i++) {
                HaokeFinanceEngine.CategoryShareRow c = rep.topCategories.get(i);
                addBodyText(topCard, String.format(Locale.US, "%d. %s   —   %s (%.1f%%)",
                        i + 1, c.categoryName, HaokeDataStore.formatMoney(c.amount), c.sharePct), 14, false);
            }
        }
    }

    private int alertColor(int level) {
        if (level >= 2) return 0xFFC62828;
        if (level == 1) return 0xFFEF6C00;
        return 0xFF2E7D32;
    }

    private String alertBadge(int level) {
        if (level >= 2) return HaokeDataStore.tr(this, "[红灯超支]", "[EXCEEDED]");
        if (level == 1) return HaokeDataStore.tr(this, "[橙灯预警]", "[WARNING]");
        return HaokeDataStore.tr(this, "[绿灯安全]", "[SAFE]");
    }
}
