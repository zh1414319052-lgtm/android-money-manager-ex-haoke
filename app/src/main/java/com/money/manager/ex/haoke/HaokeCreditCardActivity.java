/*
 * Haoke Community Edition Extension - Feature 5
 * Credit Card Billing, Interest-Free & One-Click Repayment Activity
 * GNU GPL v3.0
 */
package com.money.manager.ex.haoke;

import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.text.InputType;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;

import com.money.manager.ex.domainmodel.Account;
import com.money.manager.ex.utils.MmxDate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class HaokeCreditCardActivity extends HaokeToolBaseActivity {

    private TextView bestBanner;
    private LinearLayout cardsContainer;

    @Override
    protected String getToolTitle() {
        return HaokeDataStore.tr(this, "信用卡账单日与一键还款", "Credit Card Center");
    }

    @Override
    protected void onBuildContent(LinearLayout root) {
        LinearLayout topCard = createCard(root);
        bestBanner = addBodyText(topCard, "", 14, false);
        bestBanner.setTypeface(null, Typeface.BOLD);
        bestBanner.setTextColor(0xFF2E7D32);

        Button cfgBtn = createStyledButton(HaokeDataStore.tr(this, "绑定/新增信用卡配置", "Configure Credit Card"), true);
        cfgBtn.setOnClickListener(v -> openConfigDialog(null));
        topCard.addView(cfgBtn);

        cardsContainer = new LinearLayout(this);
        cardsContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(cardsContainer);

        refreshCards();
    }

    private void refreshCards() {
        runAsync(() -> {
            List<HaokeFinanceEngine.CreditCardSummary> list = HaokeFinanceEngine.computeCreditCardSummaries(this);
            runUi(() -> renderCards(list));
        });
    }

    private void renderCards(List<HaokeFinanceEngine.CreditCardSummary> list) {
        cardsContainer.removeAllViews();
        if (list.isEmpty()) {
            bestBanner.setText(HaokeDataStore.tr(this,
                    "暂未配置信用卡账单日，请点击下方按钮绑定信用卡账户。",
                    "No credit cards configured yet. Tap below to bind an account."));
            return;
        }

        for (HaokeFinanceEngine.CreditCardSummary s : list) {
            if (s.isBestCardToday) {
                bestBanner.setText(String.format(Locale.US,
                        HaokeDataStore.tr(this, "★ 今日刷卡最长免息推荐：%s（免息期 %d 天，还款日 %s）",
                                "★ Best Card Today: %s (%d interest-free days, due %s)"),
                        s.accountName, s.interestFreeDaysToday, s.nextDueDateIso));
            }

            LinearLayout card = createCard(cardsContainer);
            String title = s.accountName + (s.isBestCardToday ? HaokeDataStore.tr(this, "  ★今日最优", "  ★Best") : "");
            addSectionTitle(card, title);

            addBodyText(card, String.format(Locale.US,
                    HaokeDataStore.tr(this, "当前欠款：%s  |  已出账单：%s  |  未出账单：%s",
                            "Debt: %s  |  Billed: %s  |  Unbilled: %s"),
                    HaokeDataStore.formatMoney(s.currentDebt),
                    HaokeDataStore.formatMoney(s.billedAmount),
                    HaokeDataStore.formatMoney(s.unbilledAmount)), 13, false);

            addBodyText(card, String.format(Locale.US,
                    HaokeDataStore.tr(this, "账单日/还款日：每月 %d日 / %d日  |  下期还款：%s（余 %d 天）",
                            "Bill/Due Day: %d / %d  |  Next Due: %s (%dd left)"),
                    s.config.billDay, s.config.dueDay, s.nextDueDateIso, s.daysUntilDue), 12, true);

            addBodyText(card, String.format(Locale.US,
                    HaokeDataStore.tr(this, "今日刷卡免息期：%d 天  |  额度使用率：%.1f%%",
                            "Interest-Free Today: %d days  |  Utilization: %.1f%%"),
                    s.interestFreeDaysToday, s.utilizationPct), 12, true);

            if (s.config.creditLimit > 0) {
                ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
                pb.setMax(100);
                pb.setProgress(Math.min(100, (int) Math.round(s.utilizationPct)));
                pb.setProgressTintList(ColorStateList.valueOf(s.utilizationPct >= 80 ? 0xFFC62828 : 0xFF2E7D32));
                card.addView(pb);
            }

            LinearLayout btnRow = createHorizontalRow(card);
            Button repayBtn = createStyledButton(HaokeDataStore.tr(this, "一键还款", "One-Click Repay"), true);
            Button editBtn = createStyledButton(HaokeDataStore.tr(this, "修改配置", "Edit Config"), false);
            repayBtn.setOnClickListener(v -> openRepayDialog(s));
            editBtn.setOnClickListener(v -> openConfigDialog(s.config));
            btnRow.addView(repayBtn);
            btnRow.addView(editBtn);
        }
    }

    private void openConfigDialog(HaokeDataStore.CreditCardConfig existing) {
        runAsync(() -> {
            List<Account> accts = HaokeDataStore.loadOpenAccounts(this);
            runUi(() -> {
                if (accts.isEmpty()) {
                    toast(HaokeDataStore.tr(this, "请先创建一个账户。", "Create an account first."));
                    return;
                }
                LinearLayout box = new LinearLayout(this);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setPadding(dp(16), dp(10), dp(16), dp(4));

                List<String> names = new ArrayList<>();
                int cardIdx = 0;
                int repayIdx = 0;
                for (int i = 0; i < accts.size(); i++) {
                    names.add(accts.get(i).getName());
                    if (existing != null && accts.get(i).getId() == existing.accountId) cardIdx = i;
                    if (existing != null && accts.get(i).getId() == existing.defaultRepayAccountId) repayIdx = i;
                }

                addBodyText(box, HaokeDataStore.tr(this, "信用卡账户", "Card Account"), 12, true);
                Spinner cardSp = new Spinner(this);
                cardSp.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, names));
                cardSp.setSelection(cardIdx);
                box.addView(cardSp);

                addBodyText(box, HaokeDataStore.tr(this, "每月账单日 (1-28)", "Statement Day (1-28)"), 12, true);
                EditText billEd = new EditText(this);
                billEd.setInputType(InputType.TYPE_CLASS_NUMBER);
                billEd.setText(String.valueOf(existing != null ? existing.billDay : 5));
                box.addView(billEd);

                addBodyText(box, HaokeDataStore.tr(this, "每月还款日 (1-28)", "Due Day (1-28)"), 12, true);
                EditText dueEd = new EditText(this);
                dueEd.setInputType(InputType.TYPE_CLASS_NUMBER);
                dueEd.setText(String.valueOf(existing != null ? existing.dueDay : 25));
                box.addView(dueEd);

                addBodyText(box, HaokeDataStore.tr(this, "授信额度", "Credit Limit"), 12, true);
                EditText limEd = new EditText(this);
                limEd.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                limEd.setText(HaokeDataStore.formatMoney(existing != null ? existing.creditLimit : 20000.0));
                box.addView(limEd);

                addBodyText(box, HaokeDataStore.tr(this, "默认还款账户", "Default Repay Account"), 12, true);
                Spinner repaySp = new Spinner(this);
                repaySp.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, names));
                repaySp.setSelection(repayIdx);
                box.addView(repaySp);

                new AlertDialog.Builder(this)
                        .setTitle(HaokeDataStore.tr(this, "配置信用卡参数", "Configure Credit Card"))
                        .setView(box)
                        .setPositiveButton(android.R.string.ok, (d, w) -> {
                            HaokeDataStore.CreditCardConfig cfg = new HaokeDataStore.CreditCardConfig();
                            cfg.accountId = accts.get(cardSp.getSelectedItemPosition()).getId();
                            cfg.defaultRepayAccountId = accts.get(repaySp.getSelectedItemPosition()).getId();
                            try { cfg.billDay = Math.max(1, Math.min(28, Integer.parseInt(billEd.getText().toString().trim()))); } catch (Exception ignored) {}
                            try { cfg.dueDay = Math.max(1, Math.min(28, Integer.parseInt(dueEd.getText().toString().trim()))); } catch (Exception ignored) {}
                            try { cfg.creditLimit = Math.max(0.0, Double.parseDouble(limEd.getText().toString().trim())); } catch (Exception ignored) {}

                            runAsync(() -> {
                                List<HaokeDataStore.CreditCardConfig> all = HaokeFinanceEngine.loadCreditCardConfigs(this);
                                boolean found = false;
                                for (int i = 0; i < all.size(); i++) {
                                    if (all.get(i).accountId == cfg.accountId) {
                                        all.set(i, cfg);
                                        found = true;
                                        break;
                                    }
                                }
                                if (!found) all.add(cfg);
                                HaokeFinanceEngine.saveCreditCardConfigs(this, all);
                                refreshCards();
                            });
                        })
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
            });
        });
    }

    private void openRepayDialog(HaokeFinanceEngine.CreditCardSummary card) {
        runAsync(() -> {
            List<Account> accts = HaokeDataStore.loadOpenAccounts(this);
            runUi(() -> {
                LinearLayout box = new LinearLayout(this);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setPadding(dp(16), dp(10), dp(16), dp(4));

                List<String> names = new ArrayList<>();
                int fromIdx = 0;
                for (int i = 0; i < accts.size(); i++) {
                    names.add(accts.get(i).getName());
                    if (accts.get(i).getId() == card.config.defaultRepayAccountId) fromIdx = i;
                }

                addBodyText(box, HaokeDataStore.tr(this, "转出还款账户", "Pay From Account"), 12, true);
                Spinner fromSp = new Spinner(this);
                fromSp.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, names));
                fromSp.setSelection(fromIdx);
                box.addView(fromSp);

                addBodyText(box, HaokeDataStore.tr(this, "还款金额", "Repay Amount"), 12, true);
                EditText amtEd = new EditText(this);
                amtEd.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                double sug = card.billedAmount > 0 ? card.billedAmount : (card.currentDebt > 0 ? card.currentDebt : 100.0);
                amtEd.setText(HaokeDataStore.formatMoney(sug));
                box.addView(amtEd);

                new AlertDialog.Builder(this)
                        .setTitle(HaokeDataStore.tr(this, "一键还款 -> ", "One-Click Repay -> ") + card.accountName)
                        .setView(box)
                        .setPositiveButton(android.R.string.ok, (d, w) -> {
                            long fromId = accts.get(fromSp.getSelectedItemPosition()).getId();
                            double amt;
                            try { amt = Double.parseDouble(amtEd.getText().toString().trim()); } catch (Exception e) { amt = 0; }
                            if (amt <= 0 || fromId == card.config.accountId) {
                                toast(HaokeDataStore.tr(this, "请输入有效金额并选择不同的转出账户。", "Invalid amount or same account."));
                                return;
                            }
                            double finalAmt = amt;
                            runAsync(() -> {
                                long id = HaokeFinanceEngine.repayCreditCard(this, card.config.accountId, fromId, finalAmt, new MmxDate().toIsoDateString());
                                runUi(() -> {
                                    toast(id > 0
                                            ? HaokeDataStore.tr(this, "还款转账记录已生成！", "Repayment transfer created!")
                                            : HaokeDataStore.tr(this, "还款保存失败。", "Repayment failed."));
                                    refreshCards();
                                });
                            });
                        })
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
            });
        });
    }
}
