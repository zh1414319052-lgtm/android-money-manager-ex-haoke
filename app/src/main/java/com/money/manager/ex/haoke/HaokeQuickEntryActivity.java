/*
 * Haoke Community Edition Extension - Feature 3 (+ Feature 7 optional compressed receipt)
 * Quick Entry Templates & Offline Smart Parser Activity
 * GNU GPL v3.0
 */
package com.money.manager.ex.haoke;

import android.app.AlertDialog;
import android.content.ClipboardManager;
import android.content.Context;
import android.net.Uri;
import android.text.InputType;
import android.text.TextUtils;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import com.money.manager.ex.Constants;
import com.money.manager.ex.core.TransactionTypes;
import com.money.manager.ex.domainmodel.Account;
import com.money.manager.ex.domainmodel.Category;
import com.money.manager.ex.utils.MmxDate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class HaokeQuickEntryActivity extends HaokeToolBaseActivity {

    private LinearLayout templateChipRow;
    private EditText smartInput;
    private Spinner typeSpinner;
    private EditText dateEdit;
    private EditText amountEdit;
    private Spinner accountSpinner;
    private Spinner toAccountSpinner;
    private Spinner categorySpinner;
    private EditText payeeEdit;
    private EditText notesEdit;
    private TextView receiptStatusText;

    private final List<Account> accounts = new ArrayList<>();
    private final List<Category> categories = new ArrayList<>();
    private Uri pendingReceiptUri = null;

    private final ActivityResultLauncher<String> pickReceiptLauncher = registerForActivityResult(
            new ActivityResultContracts.GetContent(),
            uri -> {
                if (uri != null) {
                    pendingReceiptUri = uri;
                    receiptStatusText.setText(HaokeDataStore.tr(this,
                            "已选小票图片（保存时自动压缩至 ≤1280px JPEG）",
                            "Receipt selected (auto-compressed <=1280px JPEG on save)"));
                }
            }
    );

    @Override
    protected String getToolTitle() {
        return HaokeDataStore.tr(this, "极速记账与智能识别", "Quick Entry & Smart Parser");
    }

    @Override
    protected void onBuildContent(LinearLayout root) {
        // 1. Templates card
        LinearLayout tplCard = createCard(root);
        addSectionTitle(tplCard, HaokeDataStore.tr(this, "快捷模板（点按填充，长按删除）", "Quick Templates (Tap fill, Long-press delete)"));
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        templateChipRow = new LinearLayout(this);
        templateChipRow.setOrientation(LinearLayout.HORIZONTAL);
        hsv.addView(templateChipRow);
        tplCard.addView(hsv);

        Button saveTplBtn = createStyledButton(HaokeDataStore.tr(this, "将当前表单存为模板", "Save Current as Template"), false);
        saveTplBtn.setOnClickListener(v -> promptSaveTemplate());
        tplCard.addView(saveTplBtn);

        // 2. Smart Parser card
        LinearLayout smartCard = createCard(root);
        addSectionTitle(smartCard, HaokeDataStore.tr(this, "离线智能粘贴识别（零联网）", "Offline Smart Parser (100% Local)"));
        smartInput = new EditText(this);
        smartInput.setHint(HaokeDataStore.tr(this,
                "输入如：昨天 瑞幸咖啡 18.5 微信，或粘贴银行/微信/支付宝扣款短信",
                "e.g. yesterday coffee 5.50 or paste bank/payment SMS"));
        smartInput.setMinLines(2);
        smartCard.addView(smartInput);

        LinearLayout smartBtns = createHorizontalRow(smartCard);
        Button pasteBtn = createStyledButton(HaokeDataStore.tr(this, "粘贴并识别", "Paste & Parse"), true);
        Button parseBtn = createStyledButton(HaokeDataStore.tr(this, "识别文本", "Parse Text"), false);
        pasteBtn.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence txt = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
                if (txt != null) smartInput.setText(txt.toString());
            }
            runSmartParse();
        });
        parseBtn.setOnClickListener(v -> runSmartParse());
        smartBtns.addView(pasteBtn);
        smartBtns.addView(parseBtn);

        // 3. Form card
        LinearLayout formCard = createCard(root);
        addSectionTitle(formCard, HaokeDataStore.tr(this, "交易明细", "Transaction Details"));

        addBodyText(formCard, HaokeDataStore.tr(this, "交易类型", "Type"), 12, true);
        typeSpinner = new Spinner(this);
        ArrayAdapter<String> typeAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{
                        HaokeDataStore.tr(this, "支出 (Withdrawal)", "Withdrawal"),
                        HaokeDataStore.tr(this, "收入 (Deposit)", "Deposit"),
                        HaokeDataStore.tr(this, "转账 (Transfer)", "Transfer")
                });
        typeSpinner.setAdapter(typeAdapter);
        formCard.addView(typeSpinner);

        addBodyText(formCard, HaokeDataStore.tr(this, "日期 (YYYY-MM-DD)", "Date (YYYY-MM-DD)"), 12, true);
        dateEdit = new EditText(this);
        dateEdit.setText(new MmxDate().toIsoDateString());
        formCard.addView(dateEdit);

        addBodyText(formCard, HaokeDataStore.tr(this, "金额", "Amount"), 12, true);
        amountEdit = new EditText(this);
        amountEdit.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        amountEdit.setHint("0.00");
        formCard.addView(amountEdit);

        addBodyText(formCard, HaokeDataStore.tr(this, "账户", "Account"), 12, true);
        accountSpinner = new Spinner(this);
        formCard.addView(accountSpinner);

        addBodyText(formCard, HaokeDataStore.tr(this, "转入账户（仅转账）", "To Account (Transfer)"), 12, true);
        toAccountSpinner = new Spinner(this);
        formCard.addView(toAccountSpinner);

        addBodyText(formCard, HaokeDataStore.tr(this, "分类", "Category"), 12, true);
        categorySpinner = new Spinner(this);
        formCard.addView(categorySpinner);

        addBodyText(formCard, HaokeDataStore.tr(this, "交易对方/商户", "Payee / Merchant"), 12, true);
        payeeEdit = new EditText(this);
        formCard.addView(payeeEdit);

        addBodyText(formCard, HaokeDataStore.tr(this, "备注", "Notes"), 12, true);
        notesEdit = new EditText(this);
        formCard.addView(notesEdit);

        LinearLayout rcptRow = createHorizontalRow(formCard);
        Button pickRcptBtn = createStyledButton(HaokeDataStore.tr(this, "附带小票照片", "Attach Receipt"), false);
        pickRcptBtn.setOnClickListener(v -> pickReceiptLauncher.launch("image/*"));
        receiptStatusText = new TextView(this);
        receiptStatusText.setText(HaokeDataStore.tr(this, "可选，自动压缩省空间", "Optional, auto-compressed"));
        rcptRow.addView(pickRcptBtn);
        rcptRow.addView(receiptStatusText);

        LinearLayout actionRow = createHorizontalRow(root);
        Button saveBtn = createStyledButton(HaokeDataStore.tr(this, "保存记账", "Save"), true);
        Button saveNewBtn = createStyledButton(HaokeDataStore.tr(this, "保存并再记一笔", "Save & New"), false);
        saveBtn.setOnClickListener(v -> saveEntry(false));
        saveNewBtn.setOnClickListener(v -> saveEntry(true));
        actionRow.addView(saveBtn);
        actionRow.addView(saveNewBtn);

        typeSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                boolean isTransfer = (pos == 2);
                toAccountSpinner.setEnabled(isTransfer);
                payeeEdit.setEnabled(!isTransfer);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        loadInitialData();
    }

    private void loadInitialData() {
        runAsync(() -> {
            List<Account> accts = HaokeDataStore.loadOpenAccounts(this);
            List<Category> cats = HaokeDataStore.loadActiveCategories(this);
            List<HaokeDataStore.QuickTemplate> tpls = HaokeDataStore.loadQuickTemplates(this);
            long defAcct = HaokeDataStore.findDefaultAccountId(this);

            runUi(() -> {
                accounts.clear();
                accounts.addAll(accts);
                categories.clear();
                categories.addAll(cats);

                List<String> acctNames = new ArrayList<>();
                int defIdx = 0;
                for (int i = 0; i < accounts.size(); i++) {
                    acctNames.add(accounts.get(i).getName());
                    if (accounts.get(i).getId() != null && accounts.get(i).getId() == defAcct) defIdx = i;
                }
                ArrayAdapter<String> a1 = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, acctNames);
                ArrayAdapter<String> a2 = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, acctNames);
                accountSpinner.setAdapter(a1);
                toAccountSpinner.setAdapter(a2);
                if (!accounts.isEmpty()) {
                    accountSpinner.setSelection(defIdx);
                    toAccountSpinner.setSelection(accounts.size() > 1 ? (defIdx == 0 ? 1 : 0) : 0);
                }

                List<String> catNames = new ArrayList<>();
                catNames.add(HaokeDataStore.tr(this, "（不指定分类）", "(Uncategorized)"));
                for (Category c : categories) catNames.add(c.getName());
                categorySpinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, catNames));

                renderTemplates(tpls);
            });
        });
    }

    private void renderTemplates(List<HaokeDataStore.QuickTemplate> tpls) {
        templateChipRow.removeAllViews();
        for (HaokeDataStore.QuickTemplate t : tpls) {
            String label = t.amount > 0 ? String.format(Locale.US, "%s %.0f", t.name, t.amount) : t.name;
            Button chip = createStyledButton(label, false);
            chip.setOnClickListener(v -> applyTemplate(t));
            chip.setOnLongClickListener(v -> {
                new AlertDialog.Builder(this)
                        .setTitle(HaokeDataStore.tr(this, "删除模板", "Delete Template"))
                        .setMessage(t.name)
                        .setPositiveButton(android.R.string.ok, (d, w) -> runAsync(() -> {
                            List<HaokeDataStore.QuickTemplate> cur = HaokeDataStore.loadQuickTemplates(this);
                            for (int i = cur.size() - 1; i >= 0; i--) {
                                if (t.id.equals(cur.get(i).id)) cur.remove(i);
                            }
                            HaokeDataStore.saveQuickTemplates(this, cur);
                            runUi(() -> renderTemplates(cur));
                        }))
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
                return true;
            });
            templateChipRow.addView(chip);
        }
    }

    private void applyTemplate(HaokeDataStore.QuickTemplate t) {
        if ("Deposit".equalsIgnoreCase(t.trxType)) typeSpinner.setSelection(1);
        else if ("Transfer".equalsIgnoreCase(t.trxType)) typeSpinner.setSelection(2);
        else typeSpinner.setSelection(0);
        if (t.amount > 0) amountEdit.setText(HaokeDataStore.formatMoney(t.amount));
        selectAccountSpinner(accountSpinner, t.accountId);
        selectAccountSpinner(toAccountSpinner, t.toAccountId);
        selectCategorySpinner(t.categoryId);
        payeeEdit.setText(t.payeeName != null ? t.payeeName : "");
        notesEdit.setText(t.notes != null ? t.notes : "");
    }

    private void runSmartParse() {
        String txt = smartInput.getText().toString();
        runAsync(() -> {
            HaokeQuickParser.ParsedEntry p = HaokeQuickParser.parse(this, txt);
            runUi(() -> {
                if (!p.valid) {
                    toast(HaokeDataStore.tr(this, "未识别到有效金额，请补充数字后重试。", "No valid amount detected."));
                    return;
                }
                typeSpinner.setSelection(p.type == TransactionTypes.Deposit ? 1 : (p.type == TransactionTypes.Transfer ? 2 : 0));
                if (!TextUtils.isEmpty(p.isoDate)) dateEdit.setText(p.isoDate);
                amountEdit.setText(HaokeDataStore.formatMoney(p.amount));
                selectAccountSpinner(accountSpinner, p.accountId);
                selectCategorySpinner(p.categoryId);
                payeeEdit.setText(p.payeeName);
                notesEdit.setText(p.notes);
                toast(HaokeDataStore.tr(this, "已离线识别并填充，请核对后保存。", "Parsed offline! Review and save."));
            });
        });
    }

    private void promptSaveTemplate() {
        EditText input = new EditText(this);
        input.setText(payeeEdit.getText().toString());
        input.setHint(HaokeDataStore.tr(this, "如：工作日午餐", "e.g. Work Lunch"));
        new AlertDialog.Builder(this)
                .setTitle(HaokeDataStore.tr(this, "保存为快捷模板", "Save Quick Template"))
                .setView(input)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) return;
                    HaokeDataStore.QuickTemplate t = new HaokeDataStore.QuickTemplate();
                    t.id = "tpl_" + System.currentTimeMillis();
                    t.name = name;
                    int tp = typeSpinner.getSelectedItemPosition();
                    t.trxType = tp == 1 ? "Deposit" : (tp == 2 ? "Transfer" : "Withdrawal");
                    try { t.amount = Double.parseDouble(amountEdit.getText().toString().trim()); } catch (Exception ignored) {}
                    t.accountId = getSelectedAccountId(accountSpinner);
                    t.toAccountId = getSelectedAccountId(toAccountSpinner);
                    t.categoryId = getSelectedCategoryId();
                    t.payeeName = payeeEdit.getText().toString().trim();
                    t.notes = notesEdit.getText().toString().trim();
                    runAsync(() -> {
                        List<HaokeDataStore.QuickTemplate> list = HaokeDataStore.loadQuickTemplates(this);
                        list.add(t);
                        HaokeDataStore.saveQuickTemplates(this, list);
                        runUi(() -> {
                            renderTemplates(list);
                            toast(HaokeDataStore.tr(this, "模板已保存（三端同步）", "Template saved!"));
                        });
                    });
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void saveEntry(boolean keepOpen) {
        double amt;
        try {
            amt = Double.parseDouble(amountEdit.getText().toString().replace(",", "").trim());
        } catch (Exception e) {
            amt = 0.0;
        }
        if (amt <= 0.0) {
            toast(HaokeDataStore.tr(this, "请输入大于 0 的金额。", "Enter an amount > 0."));
            return;
        }
        long acctId = getSelectedAccountId(accountSpinner);
        long toAcctId = getSelectedAccountId(toAccountSpinner);
        long catId = getSelectedCategoryId();
        int tp = typeSpinner.getSelectedItemPosition();
        TransactionTypes type = tp == 1 ? TransactionTypes.Deposit : (tp == 2 ? TransactionTypes.Transfer : TransactionTypes.Withdrawal);
        if (type == TransactionTypes.Transfer && (toAcctId <= 0 || toAcctId == acctId)) {
            toast(HaokeDataStore.tr(this, "转账必须选择不同的目标账户。", "Choose a different destination account."));
            return;
        }
        String isoDate = dateEdit.getText().toString().trim();
        String payee = payeeEdit.getText().toString().trim();
        String notes = notesEdit.getText().toString().trim();
        Uri rcptUri = pendingReceiptUri;
        double finalAmt = amt;

        runAsync(() -> {
            long txId = HaokeDataStore.createStandardTransaction(
                    this, acctId, toAcctId, type, finalAmt, isoDate, payee, catId, "", notes);
            String extra = "";
            if (txId > 0 && rcptUri != null) {
                HaokeReceiptCompressor.CompressResult cr = HaokeReceiptCompressor.compressFromUri(this, rcptUri, txId, payee);
                if (cr.ok) {
                    extra = " (" + HaokeDataStore.formatFileSize(cr.originalBytes) + " -> "
                            + HaokeDataStore.formatFileSize(cr.compressedBytes) + ")";
                }
            }
            String msgExtra = extra;
            runUi(() -> {
                if (txId <= 0) {
                    toast(HaokeDataStore.tr(this, "保存失败，请检查是否已创建账户。", "Save failed. Check open accounts."));
                    return;
                }
                toast(HaokeDataStore.tr(this, "记账成功", "Transaction saved") + msgExtra);
                if (keepOpen) {
                    smartInput.setText("");
                    amountEdit.setText("");
                    payeeEdit.setText("");
                    notesEdit.setText("");
                    pendingReceiptUri = null;
                    receiptStatusText.setText(HaokeDataStore.tr(this, "可选，自动压缩省空间", "Optional, auto-compressed"));
                } else {
                    finish();
                }
            });
        });
    }

    private long getSelectedAccountId(Spinner sp) {
        int pos = sp.getSelectedItemPosition();
        if (pos >= 0 && pos < accounts.size() && accounts.get(pos).getId() != null) {
            return accounts.get(pos).getId();
        }
        return Constants.NOT_SET;
    }

    private long getSelectedCategoryId() {
        int pos = categorySpinner.getSelectedItemPosition();
        if (pos > 0 && (pos - 1) < categories.size() && categories.get(pos - 1).getId() != null) {
            return categories.get(pos - 1).getId();
        }
        return Constants.NOT_SET;
    }

    private void selectAccountSpinner(Spinner sp, long accountId) {
        if (accountId <= 0) return;
        for (int i = 0; i < accounts.size(); i++) {
            if (accounts.get(i).getId() != null && accounts.get(i).getId() == accountId) {
                sp.setSelection(i);
                return;
            }
        }
    }

    private void selectCategorySpinner(long catId) {
        if (catId <= 0) {
            categorySpinner.setSelection(0);
            return;
        }
        for (int i = 0; i < categories.size(); i++) {
            if (categories.get(i).getId() != null && categories.get(i).getId() == catId) {
                categorySpinner.setSelection(i + 1);
                return;
            }
        }
    }
}
