/*
 * Haoke Community Edition Extension - Feature 3
 * Offline Smart Natural-Language & SMS Parser
 * GNU GPL v3.0
 */
package com.money.manager.ex.haoke;

import android.content.Context;
import android.text.TextUtils;

import com.money.manager.ex.Constants;
import com.money.manager.ex.core.TransactionTypes;
import com.money.manager.ex.domainmodel.Account;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class HaokeQuickParser {

    private HaokeQuickParser() {}

    public static class ParsedEntry {
        public boolean valid = false;
        public TransactionTypes type = TransactionTypes.Withdrawal;
        public double amount = 0.0;
        public String isoDate = "";
        public String payeeName = "";
        public String accountHint = "";
        public long accountId = Constants.NOT_SET;
        public long categoryId = Constants.NOT_SET;
        public String categoryName = "";
        public String notes = "";
    }

    private static final Pattern RE_ISO_DATE = Pattern.compile("([12][0-9]{3})[-/.]([0-9]{1,2})[-/.]([0-9]{1,2})");
    private static final Pattern RE_CN_MD = Pattern.compile("([0-9]{1,2})月([0-9]{1,2})[日号]");
    private static final Pattern RE_CARD_TAIL = Pattern.compile("(尾号|卡号|账户|card)\\s*[0-9]{3,6}", Pattern.CASE_INSENSITIVE);
    private static final Pattern RE_CLOCK = Pattern.compile("[0-9]{1,2}:[0-9]{2}(:[0-9]{2})?");
    private static final Pattern RE_CUR_AMT = Pattern.compile("(?:人民币|RMB|CNY|USD|¥|￥|\\$)\\s*([0-9]+(?:,[0-9]{3})*(?:\\.[0-9]{1,2})?)", Pattern.CASE_INSENSITIVE);
    private static final Pattern RE_VERB_AMT = Pattern.compile("(?:支出|消费|扣款|付款|收入|收款|到账|转账|还款|金额)[:：]?\\s*([0-9]+(?:,[0-9]{3})*(?:\\.[0-9]{1,2})?)");
    private static final Pattern RE_UNIT_AMT = Pattern.compile("([0-9]+(?:,[0-9]{3})*(?:\\.[0-9]{1,2})?)\\s*(?:元|块|RMB|CNY|USD)", Pattern.CASE_INSENSITIVE);
    private static final Pattern RE_ANY_NUM = Pattern.compile("([0-9]+(?:\\.[0-9]{1,2})?)");
    private static final Pattern RE_MERCHANT = Pattern.compile("(?:商户|对方|收款方|付款方|在)[:：]?\\s*([^，,。；;\\s]{2,24})");

    public static ParsedEntry parse(Context context, String rawInput) {
        ParsedEntry out = new ParsedEntry();
        if (TextUtils.isEmpty(rawInput)) return out;
        String text = rawInput.trim();
        out.notes = text;
        String lower = text.toLowerCase(Locale.ROOT);
        String cleaned = text;

        // 1. Type detection
        if (containsAny(lower, "收入", "收款", "到账", "工资", "发薪", "报销到账", "退款", "返现", "转入", "进账",
                "deposit", "income", "salary", "refund", "received")) {
            out.type = TransactionTypes.Deposit;
        } else if (containsAny(lower, "转账", "还款", "划转", "transfer", "repay")) {
            out.type = TransactionTypes.Transfer;
        } else {
            out.type = TransactionTypes.Withdrawal;
        }

        // 2. Date detection
        Calendar cal = Calendar.getInstance();
        Matcher mIso = RE_ISO_DATE.matcher(cleaned);
        Matcher mCnMd = RE_CN_MD.matcher(cleaned);
        if (mIso.find()) {
            int y = safeInt(mIso.group(1), cal.get(Calendar.YEAR));
            int m = safeInt(mIso.group(2), cal.get(Calendar.MONTH) + 1);
            int d = safeInt(mIso.group(3), cal.get(Calendar.DAY_OF_MONTH));
            out.isoDate = String.format(Locale.US, "%04d-%02d-%02d", y, clamp(m, 1, 12), clamp(d, 1, 31));
            cleaned = mIso.replaceFirst(" ");
        } else if (mCnMd.find()) {
            int y = cal.get(Calendar.YEAR);
            int m = safeInt(mCnMd.group(1), cal.get(Calendar.MONTH) + 1);
            int d = safeInt(mCnMd.group(2), cal.get(Calendar.DAY_OF_MONTH));
            out.isoDate = String.format(Locale.US, "%04d-%02d-%02d", y, clamp(m, 1, 12), clamp(d, 1, 31));
            cleaned = mCnMd.replaceFirst(" ");
        } else if (lower.contains("前天")) {
            cal.add(Calendar.DAY_OF_MONTH, -2);
            out.isoDate = formatDate(cal);
            cleaned = cleaned.replace("前天", " ");
        } else if (lower.contains("昨天") || lower.contains("yesterday")) {
            cal.add(Calendar.DAY_OF_MONTH, -1);
            out.isoDate = formatDate(cal);
            cleaned = cleaned.replace("昨天", " ").replace("yesterday", " ");
        } else {
            out.isoDate = formatDate(cal);
            cleaned = cleaned.replace("今天", " ").replace("today", " ");
        }

        // 3. Amount extraction (mask card numbers and timestamps first)
        String amtSearch = RE_CLOCK.matcher(RE_CARD_TAIL.matcher(cleaned).replaceAll(" ")).replaceAll(" ");
        double amt = extractAmount(RE_CUR_AMT, amtSearch);
        if (amt <= 0) amt = extractAmount(RE_VERB_AMT, amtSearch);
        if (amt <= 0) amt = extractAmount(RE_UNIT_AMT, amtSearch);
        if (amt <= 0) amt = extractAmount(RE_ANY_NUM, amtSearch);
        out.amount = amt;
        out.valid = amt > 0.0;

        // 4. Account match
        List<Account> accounts = HaokeDataStore.loadOpenAccounts(context);
        for (Account a : accounts) {
            if (a.getName() != null && a.getName().length() >= 2 && lower.contains(a.getName().toLowerCase(Locale.ROOT))) {
                out.accountId = a.getId();
                out.accountHint = a.getName();
                break;
            }
        }
        if (out.accountId <= 0) {
            if (lower.contains("微信")) out.accountHint = "微信";
            else if (lower.contains("支付宝")) out.accountHint = "支付宝";
            else if (lower.contains("信用卡")) out.accountHint = "信用卡";
            out.accountId = HaokeDataStore.findAccountByHint(context, out.accountHint, Constants.NOT_SET);
        }

        // 5. Payee / merchant extraction
        Matcher mMerch = RE_MERCHANT.matcher(text);
        if (mMerch.find()) {
            out.payeeName = mMerch.group(1);
        } else {
            String residual = amtSearch.replaceAll("[0-9]+(?:,[0-9]{3})*(?:\\.[0-9]{1,2})?", " ");
            String[] stops = {"人民币", "RMB", "CNY", "USD", "¥", "￥", "$", "元", "块",
                    "微信支付", "支付宝", "支出", "消费", "付款", "收入", "收款", "到账", "转账", "还款"};
            for (String s : stops) {
                residual = residual.replace(s, " ");
            }
            if (!TextUtils.isEmpty(out.accountHint)) {
                residual = residual.replace(out.accountHint, " ");
            }
            String[] parts = residual.split("[\\s，,。；;:：\\[\\]【】()]+");
            String picked = "";
            for (String p : parts) {
                if (!p.trim().isEmpty()) {
                    picked = p.trim();
                    break;
                }
            }
            out.payeeName = picked.isEmpty() ? HaokeDataStore.tr(context, "快捷记账", "Quick Entry") : picked;
        }

        // 6. Auto-classify category via shared import rules
        List<HaokeDataStore.ImportRule> rules = HaokeDataStore.loadImportRules(context);
        HaokeDataStore.ImportRule matched = HaokeDataStore.matchImportRule(rules, text, out.type.name());
        if (matched != null) {
            out.categoryName = matched.categoryName;
            out.categoryId = HaokeDataStore.findCategoryByName(context, matched.categoryName);
            if (!TextUtils.isEmpty(matched.payeeOverride)) {
                out.payeeName = matched.payeeOverride;
            }
            if (out.accountId <= 0 && !TextUtils.isEmpty(matched.accountHint)) {
                out.accountId = HaokeDataStore.findAccountByHint(context, matched.accountHint, Constants.NOT_SET);
            }
        }
        return out;
    }

    private static double extractAmount(Pattern pattern, String input) {
        Matcher m = pattern.matcher(input);
        if (m.find()) {
            String s = m.group(1).replace(",", "");
            try {
                double v = Double.parseDouble(s);
                if (v > 0.0) return Math.round(v * 100.0) / 100.0;
            } catch (NumberFormatException ignored) {}
        }
        return 0.0;
    }

    private static boolean containsAny(String hay, String... needles) {
        for (String n : needles) {
            if (hay.contains(n.toLowerCase(Locale.ROOT))) return true;
        }
        return false;
    }

    private static int safeInt(String s, int def) {
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            return def;
        }
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static String formatDate(Calendar cal) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.getTime());
    }
}
