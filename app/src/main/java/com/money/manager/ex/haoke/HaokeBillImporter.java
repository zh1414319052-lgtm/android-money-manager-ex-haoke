/*
 * Haoke Community Edition Extension - Feature 1
 * WeChat / Alipay / Bank CSV Smart Importer with Dedup & Rules
 * GNU GPL v3.0
 */
package com.money.manager.ex.haoke;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.text.TextUtils;

import com.money.manager.ex.Constants;
import com.money.manager.ex.core.TransactionTypes;
import com.money.manager.ex.database.ITransactionEntity;
import com.money.manager.ex.datalayer.AccountRepository;
import com.money.manager.ex.datalayer.AccountTransactionRepository;
import com.money.manager.ex.datalayer.PayeeRepository;
import com.money.manager.ex.datalayer.Select;
import com.money.manager.ex.domainmodel.Account;
import com.money.manager.ex.domainmodel.Payee;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import timber.log.Timber;

public final class HaokeBillImporter {

    private HaokeBillImporter() {}

    public enum BillFormat {
        UNKNOWN, WECHAT, ALIPAY, GENERIC_BANK
    }

    public static class ParsedRow {
        public boolean selected = true;
        public boolean duplicate = false;
        public String duplicateReason = "";
        public String isoDate = "";
        public TransactionTypes type = TransactionTypes.Withdrawal;
        public double amount = 0.0;
        public String payee = "";
        public String categoryName = "";
        public long categoryId = Constants.NOT_SET;
        public String accountName = "";
        public long accountId = Constants.NOT_SET;
        public String orderId = "";
        public String notes = "";
    }

    public static class ParseResult {
        public BillFormat format = BillFormat.UNKNOWN;
        public String detectedEncoding = "";
        public int skippedNeutral = 0;
        public int duplicateCount = 0;
        public List<ParsedRow> rows = new ArrayList<>();
        public String error = "";
    }

    public static class ImportSummary {
        public int importedCount = 0;
        public int skippedCount = 0;
        public int failedCount = 0;
        public String snapshotId = "";
        public String error = "";
    }

    public static String formatName(Context context, BillFormat fmt) {
        switch (fmt) {
            case WECHAT:       return HaokeDataStore.tr(context, "微信支付账单 CSV", "WeChat Pay CSV");
            case ALIPAY:       return HaokeDataStore.tr(context, "支付宝账单 CSV", "Alipay CSV");
            case GENERIC_BANK: return HaokeDataStore.tr(context, "通用银行卡 CSV", "Generic Bank CSV");
            default:           return HaokeDataStore.tr(context, "未识别格式", "Unknown Format");
        }
    }

    public static ParseResult parseUri(Context context, Uri uri, long fallbackAccountId) {
        ParseResult res = new ParseResult();
        byte[] raw;
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is == null) {
                res.error = HaokeDataStore.tr(context, "无法打开所选账单文件。", "Failed to open selected file.");
                return res;
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = is.read(buf)) > 0) {
                bos.write(buf, 0, n);
                if (bos.size() > 32 * 1024 * 1024) {
                    res.error = HaokeDataStore.tr(context, "账单文件过大（超过 32MB）。", "Bill file exceeds 32MB limit.");
                    return res;
                }
            }
            raw = bos.toByteArray();
        } catch (Exception e) {
            Timber.e(e, "Failed reading bill URI");
            res.error = e.getMessage();
            return res;
        }

        String text = decodeAuto(raw, res);
        return parseText(context, text, fallbackAccountId, res);
    }

    private static String decodeAuto(byte[] raw, ParseResult res) {
        if (raw.length >= 3 && (raw[0] & 0xFF) == 0xEF && (raw[1] & 0xFF) == 0xBB && (raw[2] & 0xFF) == 0xBF) {
            res.detectedEncoding = "UTF-8-BOM";
            return new String(raw, 3, raw.length - 3, StandardCharsets.UTF_8);
        }
        if (raw.length >= 2 && (raw[0] & 0xFF) == 0xFF && (raw[1] & 0xFF) == 0xFE) {
            res.detectedEncoding = "UTF-16LE";
            return new String(raw, 2, raw.length - 2, StandardCharsets.UTF_16LE);
        }
        try {
            CharsetDecoder dec = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            String s = dec.decode(ByteBuffer.wrap(raw)).toString();
            res.detectedEncoding = "UTF-8";
            return s;
        } catch (CharacterCodingException ignored) {
            try {
                res.detectedEncoding = "GB18030";
                return new String(raw, Charset.forName("GB18030"));
            } catch (Exception e) {
                res.detectedEncoding = "GBK";
                return new String(raw, Charset.forName("GBK"));
            }
        }
    }

    public static List<String> parseCsvLine(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        int n = line.length();
        for (int i = 0; i < n; i++) {
            char ch = line.charAt(i);
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < n && line.charAt(i + 1) == '"') {
                        cur.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    cur.append(ch);
                }
            } else {
                if (ch == '"') {
                    inQuotes = true;
                } else if (ch == ',') {
                    fields.add(cur.toString());
                    cur.setLength(0);
                } else if (ch != '\r') {
                    cur.append(ch);
                }
            }
        }
        fields.add(cur.toString());
        return fields;
    }

    private static ParseResult parseText(Context context, String text, long fallbackAccountId, ParseResult res) {
        String[] lines = text.split("\n");
        int headerIdx = -1;
        List<String> headers = null;

        for (int i = 0; i < Math.min(lines.length, 60); i++) {
            String ln = lines[i];
            if (ln.contains("交易时间") && ln.contains("交易对方") && ln.contains("金额")) {
                headers = parseCsvLine(ln);
                headerIdx = i;
                if (ln.contains("交易分类") || ln.contains("商品说明")) {
                    res.format = BillFormat.ALIPAY;
                } else if (ln.contains("交易类型") && ln.contains("商品")) {
                    res.format = BillFormat.WECHAT;
                } else {
                    res.format = BillFormat.GENERIC_BANK;
                }
                break;
            }
            String low = ln.toLowerCase(Locale.ROOT);
            if ((low.contains("date") || low.contains("日期") || low.contains("时间"))
                    && (low.contains("amount") || low.contains("金额") || low.contains("支出") || low.contains("收入"))) {
                List<String> cols = parseCsvLine(ln);
                if (cols.size() >= 3) {
                    headers = cols;
                    headerIdx = i;
                    res.format = BillFormat.GENERIC_BANK;
                    break;
                }
            }
        }

        if (headerIdx < 0 || headers == null) {
            res.error = HaokeDataStore.tr(context,
                    "未识别到微信、支付宝或银行账单表头，请确认文件为 CSV 格式。",
                    "Could not detect a recognized WeChat, Alipay, or Bank CSV header.");
            return res;
        }

        // Load existing transactions for deduplication
        Set<String> existingOrders = new HashSet<>();
        Set<String> existingFps = new HashSet<>();
        buildExistingDedupIndices(context, existingOrders, existingFps);

        int colTime = findCol(headers, "交易时间", "记账日期", "日期", "date", "time");
        int colType = findCol(headers, "交易分类", "交易类型", "type", "category");
        int colPayee = findCol(headers, "交易对方", "对方户名", "商户", "payee", "merchant");
        int colDesc = findCol(headers, "商品说明", "商品", "摘要", "description", "memo");
        int colDir = findCol(headers, "收/支", "收支", "借贷标志", "direction");
        int colAmount = findCol(headers, "金额(元)", "金额", "交易金额", "发生额", "amount");
        int colIncome = findCol(headers, "收入金额", "贷方发生额", "credit", "deposit");
        int colExpense = findCol(headers, "支出金额", "借方发生额", "debit", "withdrawal");
        int colMethod = findCol(headers, "支付方式", "收/付款方式", "账户", "account");
        int colStatus = findCol(headers, "当前状态", "交易状态", "status");
        int colOrder = findCol(headers, "交易单号", "交易订单号", "流水号", "order");
        int colMemo = findCol(headers, "备注", "notes", "remark");

        String prefix = res.format == BillFormat.WECHAT ? "WX:" : (res.format == BillFormat.ALIPAY ? "ALI:" : "CSV:");
        long defAcct = fallbackAccountId > 0 ? fallbackAccountId : HaokeDataStore.findDefaultAccountId(context);
        List<HaokeDataStore.ImportRule> rules = HaokeDataStore.loadImportRules(context);

        Map<Long, String> accountNames = new HashMap<>();
        for (Account a : HaokeDataStore.loadOpenAccounts(context)) {
            if (a.getId() != null) accountNames.put(a.getId(), a.getName());
        }

        Set<String> batchOrders = new HashSet<>();
        Set<String> batchFps = new HashSet<>();

        for (int i = headerIdx + 1; i < lines.length; i++) {
            String ln = lines[i].trim();
            if (ln.isEmpty() || ln.startsWith("---")) continue;
            List<String> cols = parseCsvLine(ln);
            if (cols.size() < 3) continue;

            String isoDate = parseIsoDate(getCol(cols, colTime));
            if (isoDate == null) continue;

            String status = getCol(cols, colStatus);
            if (status.contains("交易关闭") || status.contains("失败") || status.contains("已撤销")) {
                res.skippedNeutral++;
                continue;
            }

            String dir = getCol(cols, colDir);
            double amount = 0.0;
            TransactionTypes type = TransactionTypes.Withdrawal;

            if (colIncome >= 0 || colExpense >= 0) {
                double inc = parseAmount(getCol(cols, colIncome));
                double exp = parseAmount(getCol(cols, colExpense));
                if (inc > 0) {
                    amount = inc;
                    type = TransactionTypes.Deposit;
                } else if (exp > 0) {
                    amount = exp;
                    type = TransactionTypes.Withdrawal;
                }
            }
            if (amount <= 0 && colAmount >= 0) {
                String rawAmt = getCol(cols, colAmount);
                amount = parseAmount(rawAmt);
                if ("收入".equals(dir) || "贷".equals(dir) || "income".equalsIgnoreCase(dir)) {
                    type = TransactionTypes.Deposit;
                } else if ("支出".equals(dir) || "借".equals(dir) || "expense".equalsIgnoreCase(dir)) {
                    type = TransactionTypes.Withdrawal;
                } else if ("/".equals(dir) || "不计收支".equals(dir) || "中性交易".equals(dir)) {
                    if (status.contains("退款")) {
                        type = TransactionTypes.Deposit;
                    } else {
                        res.skippedNeutral++;
                        continue;
                    }
                } else if (rawAmt.startsWith("+")) {
                    type = TransactionTypes.Deposit;
                }
            }
            if (amount <= 0) {
                res.skippedNeutral++;
                continue;
            }

            ParsedRow row = new ParsedRow();
            row.isoDate = isoDate;
            row.type = type;
            row.amount = amount;

            String rawPayee = getCol(cols, colPayee);
            String rawDesc = getCol(cols, colDesc);
            String rawCat = getCol(cols, colType);
            String rawMethod = getCol(cols, colMethod);
            String rawMemo = getCol(cols, colMemo);
            String rawOrder = getCol(cols, colOrder);

            row.payee = (!rawPayee.isEmpty() && !"/".equals(rawPayee)) ? rawPayee
                    : (!rawDesc.isEmpty() && !"/".equals(rawDesc) ? rawDesc
                    : HaokeDataStore.tr(context, "账单导入商户", "Imported Payee"));
            if (!rawOrder.isEmpty() && !"/".equals(rawOrder)) {
                row.orderId = prefix + rawOrder;
            }

            StringBuilder noteSb = new StringBuilder();
            if (!rawDesc.isEmpty() && !"/".equals(rawDesc) && !rawDesc.equals(row.payee)) noteSb.append(rawDesc);
            if (!rawMemo.isEmpty() && !"/".equals(rawMemo) && !rawMemo.equals(rawDesc)) {
                if (noteSb.length() > 0) noteSb.append(" | ");
                noteSb.append(rawMemo);
            }
            if (!rawMethod.isEmpty() && !"/".equals(rawMethod)) {
                if (noteSb.length() > 0) noteSb.append(" | ");
                noteSb.append(rawMethod);
            }
            row.notes = noteSb.toString();

            String matchHay = row.payee + " " + rawDesc + " " + rawCat + " " + rawMemo;
            HaokeDataStore.ImportRule matched = HaokeDataStore.matchImportRule(rules, matchHay, type.name());
            if (matched != null) {
                row.categoryName = matched.categoryName;
                if (!TextUtils.isEmpty(matched.payeeOverride)) row.payee = matched.payeeOverride;
                if (!TextUtils.isEmpty(matched.accountHint)) {
                    row.accountId = HaokeDataStore.findAccountByHint(context, matched.accountHint, defAcct);
                }
            } else if (!rawCat.isEmpty() && !"/".equals(rawCat) && !"商户消费".equals(rawCat)) {
                row.categoryName = rawCat;
            }

            if (row.accountId <= 0) {
                row.accountId = HaokeDataStore.findAccountByHint(context, rawMethod, defAcct);
            }
            row.accountName = accountNames.containsKey(row.accountId) ? accountNames.get(row.accountId) : "";
            if (!row.categoryName.isEmpty()) {
                row.categoryId = HaokeDataStore.findCategoryByName(context, row.categoryName);
            }

            String fp = makeFp(row.isoDate, row.type.name(), row.amount, row.payee);
            String ordLow = row.orderId.toLowerCase(Locale.ROOT);
            if (!ordLow.isEmpty() && (existingOrders.contains(ordLow) || batchOrders.contains(ordLow))) {
                row.duplicate = true;
                row.selected = false;
                row.duplicateReason = HaokeDataStore.tr(context, "交易单号重复", "Duplicate Order ID");
                res.duplicateCount++;
            } else if (existingFps.contains(fp) || batchFps.contains(fp)) {
                row.duplicate = true;
                row.selected = false;
                row.duplicateReason = HaokeDataStore.tr(context, "同日同额同商户重复", "Duplicate Entry");
                res.duplicateCount++;
            } else {
                if (!ordLow.isEmpty()) batchOrders.add(ordLow);
                batchFps.add(fp);
            }
            res.rows.add(row);
        }
        return res;
    }

    public static ImportSummary commitImport(Context context, List<ParsedRow> rows, long fallbackAccountId) {
        ImportSummary summary = new ImportSummary();
        int selectedCount = 0;
        for (ParsedRow r : rows) {
            if (r.selected) selectedCount++;
        }
        if (selectedCount == 0) {
            summary.error = HaokeDataStore.tr(context, "请至少勾选一条待导入记录。", "No rows selected for import.");
            return summary;
        }

        // Auto safety snapshot before batch import
        HaokeSnapshotManager.SnapshotInfo snap = HaokeSnapshotManager.createSnapshot(
                context,
                String.format(Locale.US,
                        HaokeDataStore.tr(context, "账单批量导入前自动快照 (%d 条)", "Auto snapshot before bill import (%d)"),
                        selectedCount)
        );
        if (snap != null) summary.snapshotId = snap.id;

        long defAcct = fallbackAccountId > 0 ? fallbackAccountId : HaokeDataStore.findDefaultAccountId(context);
        for (ParsedRow r : rows) {
            if (!r.selected) {
                summary.skippedCount++;
                continue;
            }
            long acctId = r.accountId > 0 ? r.accountId : defAcct;
            long catId = r.categoryId;
            if (catId <= 0 && !TextUtils.isEmpty(r.categoryName)) {
                catId = HaokeDataStore.findOrCreateCategoryByName(context, r.categoryName);
            }
            long id = HaokeDataStore.createStandardTransaction(
                    context, acctId, Constants.NOT_SET, r.type, r.amount,
                    r.isoDate, r.payee, catId, r.orderId, r.notes
            );
            if (id > 0) summary.importedCount++;
            else summary.failedCount++;
        }
        return summary;
    }

    private static void buildExistingDedupIndices(Context context, Set<String> orders, Set<String> fps) {
        Map<Long, String> payeeMap = new HashMap<>();
        PayeeRepository payeeRepo = new PayeeRepository(context);
        List<Payee> payees = payeeRepo.query(new Select(payeeRepo.getAllColumns()));
        if (payees != null) {
            for (Payee p : payees) {
                if (p.getId() != null && p.getName() != null) payeeMap.put(p.getId(), p.getName());
            }
        }

        AccountTransactionRepository txRepo = new AccountTransactionRepository(context);
        try (Cursor c = context.getContentResolver().query(
                txRepo.getUri(),
                new String[]{ITransactionEntity.TRANSDATE, ITransactionEntity.TRANSCODE,
                        ITransactionEntity.TRANSAMOUNT, ITransactionEntity.PAYEEID,
                        ITransactionEntity.TRANSACTIONNUMBER},
                "(DELETEDTIME IS NULL OR DELETEDTIME = '') AND (STATUS IS NULL OR STATUS <> 'V')",
                null, null)) {
            if (c != null) {
                while (c.moveToNext()) {
                    String dt = c.getString(0);
                    String code = c.getString(1);
                    double amt = c.getDouble(2);
                    long pid = c.getLong(3);
                    String num = c.getString(4);
                    if (!TextUtils.isEmpty(num)) orders.add(num.trim().toLowerCase(Locale.ROOT));
                    String d10 = (!TextUtils.isEmpty(dt) && dt.length() >= 10) ? dt.substring(0, 10) : "";
                    String pname = payeeMap.containsKey(pid) ? payeeMap.get(pid) : "";
                    fps.add(makeFp(d10, code != null ? code : "", amt, pname));
                }
            }
        } catch (Exception e) {
            Timber.e(e, "Failed building dedup index");
        }
    }

    private static String makeFp(String date10, String type, double amt, String payee) {
        long cents = Math.round(Math.abs(amt) * 100.0);
        return date10 + "|" + type.toLowerCase(Locale.ROOT) + "|" + cents + "|"
                + (payee != null ? payee.trim().toLowerCase(Locale.ROOT) : "");
    }

    private static String cleanCell(String s) {
        if (s == null) return "";
        String out = s.trim();
        while (!out.isEmpty() && (out.charAt(0) == '\t' || out.charAt(0) == '\'')) {
            out = out.substring(1).trim();
        }
        return out;
    }

    private static String getCol(List<String> cols, int idx) {
        if (idx < 0 || idx >= cols.size()) return "";
        return cleanCell(cols.get(idx));
    }

    private static int findCol(List<String> headers, String... candidates) {
        for (int i = 0; i < headers.size(); i++) {
            String h = cleanCell(headers.get(i)).toLowerCase(Locale.ROOT);
            for (String cand : candidates) {
                String n = cand.toLowerCase(Locale.ROOT);
                if (h.equals(n) || h.contains(n)) return i;
            }
        }
        return -1;
    }

    private static double parseAmount(String cell) {
        String s = cleanCell(cell).replace("¥", "").replace("￥", "").replace("$", "")
                .replace(",", "").replace(" ", "").replace("+", "");
        if (s.isEmpty()) return 0.0;
        try {
            return Math.round(Math.abs(Double.parseDouble(s)) * 100.0) / 100.0;
        } catch (NumberFormatException e) {
            return 0.0;
        }
    }

    private static String parseIsoDate(String cell) {
        String s = cleanCell(cell).replace("/", "-").replace(".", "-");
        if (s.length() < 8) return null;
        int sp = s.indexOf(' ');
        int tp = s.indexOf('T');
        int cut = sp > 0 ? sp : tp;
        String dp = cut > 0 ? s.substring(0, cut) : s;
        String[] parts = dp.split("-");
        if (parts.length < 3) return null;
        try {
            int y = Integer.parseInt(parts[0]);
            int m = Integer.parseInt(parts[1]);
            int d = Integer.parseInt(parts[2]);
            if (y < 1970 || y > 2100 || m < 1 || m > 12 || d < 1 || d > 31) return null;
            return String.format(Locale.US, "%04d-%02d-%02d", y, m, d);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
