/*
 * Haoke Community Edition Extension - Feature 8
 * Reimburse / Lend / Borrow Tracker Activity
 * GNU GPL v3.0
 */
package com.money.manager.ex.haoke;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.text.InputType;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import com.money.manager.ex.domainmodel.Account;
import com.money.manager.ex.utils.MmxDate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class HaokeReimburseActivity extends HaokeToolBaseActivity {

    private TextView summaryText;
    private LinearLayout listContainer;
    private int filterMode = 0; // 0=pending, 1=settled, 2=all

    @Override
    protected String getToolTitle() {
        return HaokeDataStore.tr(this, "报销、借出与借入往来追踪", "Reimburse & Loan Tracker");
    }

    @Override
    protected void onBuildContent(LinearLayout root) {
        LinearLayout topCard = createCard(root);
        summaryText = addBodyText(topCard, "", 14, false);
        summaryText.setTypeface(null, Typeface.BOLD);

        LinearLayout row = createHorizontalRow(topCard);
        Button addBtn = createStyledButton(HaokeDataStore.tr(this, "新增报销/借还", "Add Entry"), true);
        Button fPending = createStyledButton(HaokeDataStore.tr(this, "待核销", "Pending"), false);
        Button fSettled = createStyledButton(HaokeDataStore.tr(this, "已核销", "Settled"), false);
        Button fAll = createStyledButton(HaokeDataStore.tr(this, "全部", "All"), false);

        addBtn.setOnClickListener(v -> openAddDialog());
        fPending.setOnClickListener(v -> { filterMode = 0; refresh(); });
        fSettled.setOnClickListener(v -> { filterMode = 1; refresh(); });
        fAll.setOnClickListener(v -> { filterMode = 2; refresh(); });

        row.addView(addBtn);
        row.addView(fPending);
        row.addView(fSettled);
        row.addView(fAll);

        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(listContainer);

        refresh();
    }

    private void refresh() {
        runAsync(() -> {
            List<HaokeDataStore.ReimburseItem> items = HaokeFinanceEngine.loadReimburseItems(this);
            runUi(() -> renderItems(items));
        });
    }

    private void renderItems(List<HaokeDataStore.ReimburseItem> items) {
        double pRmb = 0, pLend = 0, pBorrow = 0;
        for (HaokeDataStore.ReimburseItem i : items) {
            if (!"settled".equals(i.status)) {
                if ("reimburse".equals(i.kind)) pRmb += i.expectedAmount;
                else if ("lend".equals(i.kind)) pLend += i.expectedAmount;
                else if ("borrow".equals(i.kind)) pBorrow += i.expectedAmount;
            }
        }
        summaryText.setText(String.format(Locale.US,
                HaokeDataStore.tr(this, "待报销：%s  |  借出应收：%s  |  借入应付：%s",
                        "Reimburse: %s  |  Receivable: %s  |  Payable: %s"),
                HaokeDataStore.formatMoney(pRmb),
                HaokeDataStore.formatMoney(pLend),
                HaokeDataStore.formatMoney(pBorrow)));

        listContainer.removeAllViews();
        int shown = 0;
        for (HaokeDataStore.ReimburseItem item : items) {
            if (filterMode == 0 && "settled".equals(item.status)) continue;
            if (filterMode == 1 && !"settled".equals(item.status)) continue;
            shown++;

            LinearLayout card = createCard(listContainer);
            addSectionTitle(card, String.format(Locale.US, "[%s] %s  —  %s",
                    HaokeFinanceEngine.kindLabel(this, item.kind),
                    item.counterparty, HaokeDataStore.formatMoney(item.expectedAmount)));
            addBodyText(card, String.format(Locale.US, "%s: %s  |  %s",
                    HaokeDataStore.tr(this, "日期", "Date"), item.createdDate,
                    "settled".equals(item.status)
                            ? HaokeDataStore.tr(this, "已核销 ", "Settled ") + item.settledDate
                            : HaokeDataStore.tr(this, "待核销", "Pending")), 12, true);
            if (item.note != null && !item.note.isEmpty()) {
                addBodyText(card, item.note, 13, false);
            }

            LinearLayout btnRow = createHorizontalRow(card);
            if (!"settled".equals(item.status)) {
                Button settleBtn = createStyledButton(HaokeDataStore.tr(this, "一键核销到账", "One-Click Settle"), true);
                settleBtn.setOnClickListener(v -> openSettleDialog(item));
                btnRow.addView(settleBtn);
            }
            Button delBtn = createStyledButton(HaokeDataStore.tr(this, "删除", "Delete"), false);
            delBtn.setOnClickListener(v -> runAsync(() -> {
                HaokeFinanceEngine.deleteReimburseItem(this, item.id);
                refresh();
            }));
            btnRow.addView(delBtn);
        }

        if (shown == 0) {
            addBodyText(listContainer, HaokeDataStore.tr(this, "当前筛选下暂无记录。", "No entries in this view."), 13, true);
        }
    }

    private void openAddDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(10), dp(16), dp(4));

        Spinner kindSp = new Spinner(this);
        kindSp.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{
                        HaokeDataStore.tr(this, "待报销（公司/项目垫付）", "Reimburse"),
                        HaokeDataStore.tr(this, "借出 / 应收款", "Lent (Receivable)"),
                        HaokeDataStore.tr(this, "借入 / 应付款", "Borrowed (Payable)")
                }));
        box.addView(kindSp);

        EditText cpEd = new EditText(this);
        cpEd.setHint(HaokeDataStore.tr(this, "对方公司/姓名", "Counterparty"));
        box.addView(cpEd);

        EditText amtEd = new EditText(this);
        amtEd.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        amtEd.setHint(HaokeDataStore.tr(this, "金额", "Amount"));
        box.addView(amtEd);

        EditText noteEd = new EditText(this);
        noteEd.setHint(HaokeDataStore.tr(this, "事由备注（如：上海出差高铁票）", "Note"));
        box.addView(noteEd);

        new AlertDialog.Builder(this)
                .setTitle(HaokeDataStore.tr(this, "新增往来记录", "Add Entry"))
                .setView(box)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    double amt;
                    try { amt = Double.parseDouble(amtEd.getText().toString().trim()); } catch (Exception e) { amt = 0; }
                    if (amt <= 0) {
                        toast(HaokeDataStore.tr(this, "请输入大于 0 的金额。", "Enter amount > 0."));
                        return;
                    }
                    HaokeDataStore.ReimburseItem item = new HaokeDataStore.ReimburseItem();
                    int sel = kindSp.getSelectedItemPosition();
                    item.kind = sel == 1 ? "lend" : (sel == 2 ? "borrow" : "reimburse");
                    String cp = cpEd.getText().toString().trim();
                    item.counterparty = cp.isEmpty() ? HaokeDataStore.tr(this, "未命名对象", "Unnamed") : cp;
                    item.expectedAmount = amt;
                    item.note = noteEd.getText().toString().trim();
                    runAsync(() -> {
                        HaokeFinanceEngine.addReimburseItem(this, item);
                        refresh();
                    });
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void openSettleDialog(HaokeDataStore.ReimburseItem item) {
        runAsync(() -> {
            List<Account> accts = HaokeDataStore.loadOpenAccounts(this);
            long defAcct = HaokeDataStore.findDefaultAccountId(this);
            runUi(() -> {
                if (accts.isEmpty()) return;
                LinearLayout box = new LinearLayout(this);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setPadding(dp(16), dp(10), dp(16), dp(4));

                List<String> names = new ArrayList<>();
                int sel = 0;
                for (int i = 0; i < accts.size(); i++) {
                    names.add(accts.get(i).getName());
                    if (accts.get(i).getId() == defAcct) sel = i;
                }
                addBodyText(box, HaokeDataStore.tr(this, "收/付款账户", "Account"), 12, true);
                Spinner sp = new Spinner(this);
                sp.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, names));
                sp.setSelection(sel);
                box.addView(sp);

                addBodyText(box, HaokeDataStore.tr(this, "实际核销金额", "Settle Amount"), 12, true);
                EditText amtEd = new EditText(this);
                amtEd.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                amtEd.setText(HaokeDataStore.formatMoney(item.expectedAmount));
                box.addView(amtEd);

                new AlertDialog.Builder(this)
                        .setTitle(HaokeDataStore.tr(this, "一键核销并生成冲抵交易", "One-Click Settle"))
                        .setView(box)
                        .setPositiveButton(android.R.string.ok, (d, w) -> {
                            long acctId = accts.get(sp.getSelectedItemPosition()).getId();
                            double amt = item.expectedAmount;
                            try { amt = Double.parseDouble(amtEd.getText().toString().trim()); } catch (Exception ignored) {}
                            double finalAmt = amt;
                            runAsync(() -> {
                                boolean ok = HaokeFinanceEngine.settleReimburseItem(
                                        this, item.id, acctId, finalAmt, new MmxDate().toIsoDateString());
                                runUi(() -> {
                                    toast(ok
                                            ? HaokeDataStore.tr(this, "核销成功，已生成冲抵交易！", "Settled & transaction created!")
                                            : HaokeDataStore.tr(this, "核销失败。", "Settle failed."));
                                    refresh();
                                });
                            });
                        })
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
            });
        });
    }
}
