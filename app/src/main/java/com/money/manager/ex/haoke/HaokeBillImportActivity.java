/*
 * Haoke Community Edition Extension - Feature 1
 * WeChat / Alipay / Bank CSV Smart Importer Activity
 * GNU GPL v3.0
 */
package com.money.manager.ex.haoke;

import android.app.AlertDialog;
import android.net.Uri;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import com.money.manager.ex.Constants;
import com.money.manager.ex.core.TransactionTypes;
import com.money.manager.ex.domainmodel.Account;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class HaokeBillImportActivity extends HaokeToolBaseActivity {

    private Spinner defaultAccountSpinner;
    private TextView statusText;
    private LinearLayout rowsContainer;

    private final List<Account> accounts = new ArrayList<>();
    private final List<HaokeBillImporter.ParsedRow> parsedRows = new ArrayList<>();
    private Uri currentCsvUri = null;

    private final ActivityResultLauncher<String[]> openCsvLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) {
                    currentCsvUri = uri;
                    parseCurrentFile();
                }
            }
    );

    @Override
    protected String getToolTitle() {
        return HaokeDataStore.tr(this, "微信/支付宝/银行账单智能导入", "Bill Smart CSV Importer");
    }

    @Override
    protected void onBuildContent(LinearLayout root) {
        LinearLayout topCard = createCard(root);
        addSectionTitle(topCard, HaokeDataStore.tr(this, "选择账单与默认入账账户", "Bill File & Default Account"));

        addBodyText(topCard, HaokeDataStore.tr(this, "默认入账账户", "Default Target Account"), 12, true);
        defaultAccountSpinner = new Spinner(this);
        topCard.addView(defaultAccountSpinner);

        LinearLayout btnRow = createHorizontalRow(topCard);
        Button pickBtn = createStyledButton(HaokeDataStore.tr(this, "选择账单 CSV", "Pick CSV Bill"), true);
        Button rulesBtn = createStyledButton(HaokeDataStore.tr(this, "分类规则", "Rules"), false);
        pickBtn.setOnClickListener(v -> openCsvLauncher.launch(new String[]{"text/*", "application/csv", "*/*"}));
        rulesBtn.setOnClickListener(v -> openRulesDialog());
        btnRow.addView(pickBtn);
        btnRow.addView(rulesBtn);

        statusText = addBodyText(topCard,
                HaokeDataStore.tr(this, "支持微信支付、支付宝（自动识别 GBK/UTF-8）及银行 CSV，自动去重。",
                        "Supports WeChat, Alipay (auto GBK/UTF-8), and Bank CSV with deduplication."),
                13, true);

        LinearLayout actionRow = createHorizontalRow(root);
        Button selNonDupBtn = createStyledButton(HaokeDataStore.tr(this, "勾选非重复", "Select New"), false);
        Button importBtn = createStyledButton(HaokeDataStore.tr(this, "导入已勾选（自动先快照）", "Import (Auto Snapshot)"), true);
        selNonDupBtn.setOnClickListener(v -> {
            for (HaokeBillImporter.ParsedRow r : parsedRows) r.selected = !r.duplicate;
            renderPreviewRows();
        });
        importBtn.setOnClickListener(v -> commitImport());
        actionRow.addView(selNonDupBtn);
        actionRow.addView(importBtn);

        rowsContainer = new LinearLayout(this);
        rowsContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(rowsContainer);

        loadAccounts();
    }

    private void loadAccounts() {
        runAsync(() -> {
            List<Account> accts = HaokeDataStore.loadOpenAccounts(this);
            long defId = HaokeDataStore.findDefaultAccountId(this);
            runUi(() -> {
                accounts.clear();
                accounts.addAll(accts);
                List<String> names = new ArrayList<>();
                int sel = 0;
                for (int i = 0; i < accounts.size(); i++) {
                    names.add(accounts.get(i).getName());
                    if (accounts.get(i).getId() != null && accounts.get(i).getId() == defId) sel = i;
                }
                defaultAccountSpinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, names));
                if (!accounts.isEmpty()) defaultAccountSpinner.setSelection(sel);
            });
        });
    }

    private long getSelectedAccountId() {
        int pos = defaultAccountSpinner.getSelectedItemPosition();
        if (pos >= 0 && pos < accounts.size() && accounts.get(pos).getId() != null) {
            return accounts.get(pos).getId();
        }
        return Constants.NOT_SET;
    }

    private void parseCurrentFile() {
        if (currentCsvUri == null) return;
        long defAcct = getSelectedAccountId();
        statusText.setText(HaokeDataStore.tr(this, "正在解析账单编码并查重...", "Parsing CSV & checking duplicates..."));
        runAsync(() -> {
            HaokeBillImporter.ParseResult res = HaokeBillImporter.parseUri(this, currentCsvUri, defAcct);
            runUi(() -> {
                if (res.error != null && !res.error.isEmpty()) {
                    statusText.setText(res.error);
                    toast(res.error);
                    return;
                }
                parsedRows.clear();
                parsedRows.addAll(res.rows);
                statusText.setText(String.format(Locale.US,
                        HaokeDataStore.tr(this,
                                "识别格式：%s | 编码：%s | 有效流水：%d | 跳过不计收支：%d | 重复：%d",
                                "Format: %s | Encoding: %s | Parsed: %d | Neutral: %d | Duplicates: %d"),
                        HaokeBillImporter.formatName(this, res.format),
                        res.detectedEncoding,
                        res.rows.size(), res.skippedNeutral, res.duplicateCount));
                renderPreviewRows();
            });
        });
    }

    private void renderPreviewRows() {
        rowsContainer.removeAllViews();
        int maxDisplay = Math.min(parsedRows.size(), 150);
        for (int i = 0; i < maxDisplay; i++) {
            HaokeBillImporter.ParsedRow r = parsedRows.get(i);
            LinearLayout card = createCard(rowsContainer);
            CheckBox cb = new CheckBox(this);
            String dir = r.type == TransactionTypes.Deposit
                    ? HaokeDataStore.tr(this, "收入 +", "Income +")
                    : HaokeDataStore.tr(this, "支出 -", "Expense -");
            cb.setText(String.format(Locale.US, "%s | %s%.2f | %s", r.isoDate, dir, r.amount, r.payee));
            cb.setChecked(r.selected);
            cb.setOnCheckedChangeListener((buttonView, isChecked) -> r.selected = isChecked);
            card.addView(cb);

            String sub = String.format(Locale.US, "%s: %s  |  %s: %s  |  %s",
                    HaokeDataStore.tr(this, "分类", "Cat"),
                    r.categoryName.isEmpty() ? HaokeDataStore.tr(this, "未匹配", "None") : r.categoryName,
                    HaokeDataStore.tr(this, "账户", "Acct"),
                    r.accountName,
                    r.duplicate ? ("[" + r.duplicateReason + "]") : HaokeDataStore.tr(this, "[待导入]", "[Ready]"));
            addBodyText(card, sub, 12, true);
        }
        if (parsedRows.size() > maxDisplay) {
            addBodyText(rowsContainer,
                    String.format(Locale.US,
                            HaokeDataStore.tr(this, "仅预览前 %d 条，点击导入将处理全部 %d 条勾选记录。",
                                    "Showing first %d rows; import will process all %d selected rows."),
                            maxDisplay, parsedRows.size()),
                    12, true);
        }
    }

    private void commitImport() {
        if (parsedRows.isEmpty()) {
            toast(HaokeDataStore.tr(this, "请先选择账单 CSV 文件。", "Select a CSV bill file first."));
            return;
        }
        long defAcct = getSelectedAccountId();
        runAsync(() -> {
            HaokeBillImporter.ImportSummary sum = HaokeBillImporter.commitImport(this, parsedRows, defAcct);
            runUi(() -> {
                String msg = String.format(Locale.US,
                        HaokeDataStore.tr(this,
                                "导入完成！成功 %d 条，跳过 %d 条，失败 %d 条。\n导入前已自动创建本地安全快照。",
                                "Import done! Imported %d, Skipped %d, Failed %d.\nAuto safety snapshot created."),
                        sum.importedCount, sum.skippedCount, sum.failedCount);
                new AlertDialog.Builder(this)
                        .setTitle(HaokeDataStore.tr(this, "账单导入完成", "Bill Import Result"))
                        .setMessage(msg)
                        .setPositiveButton(android.R.string.ok, (d, w) -> {
                            if (sum.importedCount > 0) parseCurrentFile();
                        })
                        .show();
            });
        });
    }

    private void openRulesDialog() {
        runAsync(() -> {
            List<HaokeDataStore.ImportRule> rules = HaokeDataStore.loadImportRules(this);
            runUi(() -> {
                String[] items = new String[rules.size() + 1];
                items[0] = HaokeDataStore.tr(this, "+ 新增关键词分类规则", "+ Add New Classification Rule");
                for (int i = 0; i < rules.size(); i++) {
                    items[i + 1] = rules.get(i).keyword + "  ->  " + rules.get(i).categoryName;
                }
                new AlertDialog.Builder(this)
                        .setTitle(HaokeDataStore.tr(this, "关键词自动分类规则（点击可删除）", "Auto-Category Rules (Tap to delete)"))
                        .setItems(items, (d, which) -> {
                            if (which == 0) {
                                promptAddRule();
                            } else {
                                int delIdx = which - 1;
                                runAsync(() -> {
                                    List<HaokeDataStore.ImportRule> cur = HaokeDataStore.loadImportRules(this);
                                    if (delIdx >= 0 && delIdx < cur.size()) {
                                        cur.remove(delIdx);
                                        HaokeDataStore.saveImportRules(this, cur);
                                    }
                                    runUi(() -> {
                                        toast(HaokeDataStore.tr(this, "规则已删除", "Rule deleted"));
                                        if (currentCsvUri != null) parseCurrentFile();
                                    });
                                });
                            }
                        })
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
            });
        });
    }

    private void promptAddRule() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(10), dp(16), dp(4));
        EditText kwEdit = new EditText(this);
        kwEdit.setHint(HaokeDataStore.tr(this, "关键词（多个用 | 分隔，如：瑞幸|星巴克）", "Keywords (| separated)"));
        EditText catEdit = new EditText(this);
        catEdit.setHint(HaokeDataStore.tr(this, "目标分类名称（如：餐饮）", "Target Category Name"));
        box.addView(kwEdit);
        box.addView(catEdit);

        new AlertDialog.Builder(this)
                .setTitle(HaokeDataStore.tr(this, "新增自动分类规则", "Add Classification Rule"))
                .setView(box)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    String kw = kwEdit.getText().toString().trim();
                    String cat = catEdit.getText().toString().trim();
                    if (kw.isEmpty() || cat.isEmpty()) return;
                    runAsync(() -> {
                        List<HaokeDataStore.ImportRule> cur = HaokeDataStore.loadImportRules(this);
                        HaokeDataStore.ImportRule r = new HaokeDataStore.ImportRule();
                        r.keyword = kw;
                        r.categoryName = cat;
                        r.enabled = true;
                        cur.add(0, r);
                        HaokeDataStore.saveImportRules(this, cur);
                        runUi(() -> {
                            toast(HaokeDataStore.tr(this, "规则已保存", "Rule saved"));
                            if (currentCsvUri != null) parseCurrentFile();
                        });
                    });
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }
}
