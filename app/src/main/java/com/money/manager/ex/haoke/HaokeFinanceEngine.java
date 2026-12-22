/*
 * Haoke Community Edition Extension - Features 5, 6, 8
 * Credit Card Manager, Monthly Financial Health & Budget Alerts,
 * and Reimburse / Lend / Borrow Tracker
 * GNU GPL v3.0
 */
package com.money.manager.ex.haoke;

import android.content.Context;
import android.database.Cursor;
import android.text.TextUtils;

import com.google.gson.reflect.TypeToken;
import com.money.manager.ex.Constants;
import com.money.manager.ex.core.TransactionTypes;
import com.money.manager.ex.database.ITransactionEntity;
import com.money.manager.ex.datalayer.AccountTransactionRepository;
import com.money.manager.ex.datalayer.BudgetEntryRepository;
import com.money.manager.ex.datalayer.BudgetRepository;
import com.money.manager.ex.domainmodel.Account;
import com.money.manager.ex.domainmodel.Budget;
import com.money.manager.ex.domainmodel.BudgetEntry;
import com.money.manager.ex.domainmodel.Category;
import com.money.manager.ex.servicelayer.InfoService;
import com.money.manager.ex.utils.MmxDate;

import java.lang.reflect.Type;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import timber.log.Timber;

public final class HaokeFinanceEngine {

    private HaokeFinanceEngine() {}

    // ===== Feature 5: Credit Card Billing & Interest-Free =====

    public static class CreditCardSummary {
        public HaokeDataStore.CreditCardConfig config;
        public String accountName = "";
        public double currentDebt = 0.0;
        public double billedAmount = 0.0;
        public double unbilledAmount = 0.0;
        public double utilizationPct = 0.0;
        public String nextDueDateIso = "";
        public int daysUntilDue = 0;
        public int interestFreeDaysToday = 0;
        public boolean isBestCardToday = false;
    }

    public static List<HaokeDataStore.CreditCardConfig> loadCreditCardConfigs(Context context) {
        List<HaokeDataStore.CreditCardConfig> result = new ArrayList<>();
        try {
            String json = new InfoService(context).getInfoValue(HaokeDataStore.KEY_CREDIT_CARDS, "");
            if (!TextUtils.isEmpty(json)) {
                Type type = new TypeToken<List<HaokeDataStore.CreditCardConfig>>() {}.getType();
                List<HaokeDataStore.CreditCardConfig> parsed = HaokeDataStore.GSON.fromJson(json, type);
                if (parsed != null) {
                    for (HaokeDataStore.CreditCardConfig c : parsed) {
                        if (c != null && c.accountId > 0) {
                            c.billDay = Math.max(1, Math.min(28, c.billDay));
                            c.dueDay = Math.max(1, Math.min(28, c.dueDay));
                            result.add(c);
                        }
                    }
                }
            }
        } catch (Exception e) {
            Timber.e(e, "Failed loading HAOKE_CREDIT_CARDS_V1");
        }

        Map<Long, Boolean> seen = new HashMap<>();
        for (HaokeDataStore.CreditCardConfig c : result) seen.put(c.accountId, true);

        for (Account a : HaokeDataStore.loadOpenAccounts(context)) {
            if (a.getId() == null || seen.containsKey(a.getId())) continue;
            String t = a.getTypeName() != null ? a.getTypeName().toLowerCase(Locale.ROOT) : "";
            String n = a.getName() != null ? a.getName().toLowerCase(Locale.ROOT) : "";
            if (t.contains("credit") || n.contains("信用卡") || n.contains("credit")) {
                HaokeDataStore.CreditCardConfig cfg = new HaokeDataStore.CreditCardConfig();
                cfg.accountId = a.getId();
                cfg.billDay = 5;
                cfg.dueDay = 25;
                cfg.creditLimit = 20000.0;
                result.add(cfg);
                seen.put(a.getId(), true);
            }
        }
        return result;
    }

    public static boolean saveCreditCardConfigs(Context context, List<HaokeDataStore.CreditCardConfig> configs) {
        try {
            return new InfoService(context).setInfoValue(HaokeDataStore.KEY_CREDIT_CARDS, HaokeDataStore.GSON.toJson(configs));
        } catch (Exception e) {
            Timber.e(e, "Failed saving HAOKE_CREDIT_CARDS_V1");
            return false;
        }
    }

    public static List<CreditCardSummary> computeCreditCardSummaries(Context context) {
        List<CreditCardSummary> list = new ArrayList<>();
        List<HaokeDataStore.CreditCardConfig> configs = loadCreditCardConfigs(context);
        if (configs.isEmpty()) return list;

        Map<Long, Account> accountMap = new HashMap<>();
        for (Account a : HaokeDataStore.loadOpenAccounts(context)) {
            if (a.getId() != null) accountMap.put(a.getId(), a);
        }

        // Load all valid transactions once
        List<TxLite> txs = loadAllValidTxLite(context);

        Calendar today = zeroTime(Calendar.getInstance());
        int curY = today.get(Calendar.YEAR);
        int curM = today.get(Calendar.MONTH) + 1;
        int curD = today.get(Calendar.DAY_OF_MONTH);
        String todayIso = fmtDate(today);

        int bestFree = -1;
        int bestIdx = 0;

        for (HaokeDataStore.CreditCardConfig cfg : configs) {
            Account acct = accountMap.get(cfg.accountId);
            if (acct == null) continue;

            CreditCardSummary s = new CreditCardSummary();
            s.config = cfg;
            s.accountName = acct.getName() != null ? acct.getName() : "";

            // Compute balance from initial balance + all transactions
            double bal = acct.getInitialBalance() != null ? acct.getInitialBalance().toDouble() : 0.0;

            Calendar lastBill = (curD >= cfg.billDay)
                    ? makeDate(curY, curM, cfg.billDay)
                    : makeDate(curY, curM - 1, cfg.billDay);
            Calendar prevBill = makeDate(lastBill.get(Calendar.YEAR), lastBill.get(Calendar.MONTH), cfg.billDay);

            Calendar nextDue = (cfg.dueDay > cfg.billDay)
                    ? makeDate(lastBill.get(Calendar.YEAR), lastBill.get(Calendar.MONTH) + 1, cfg.dueDay)
                    : makeDate(lastBill.get(Calendar.YEAR), lastBill.get(Calendar.MONTH) + 2, cfg.dueDay);
            if (daysBetween(today, nextDue) < 0) {
                nextDue = makeDate(nextDue.get(Calendar.YEAR), nextDue.get(Calendar.MONTH) + 2, cfg.dueDay);
            }
            s.nextDueDateIso = fmtDate(nextDue);
            s.daysUntilDue = Math.max(0, daysBetween(today, nextDue));

            Calendar nextBillAfterToday = (curD < cfg.billDay)
                    ? makeDate(curY, curM, cfg.billDay)
                    : makeDate(curY, curM + 1, cfg.billDay);
            Calendar dueForToday = (cfg.dueDay > cfg.billDay)
                    ? makeDate(nextBillAfterToday.get(Calendar.YEAR), nextBillAfterToday.get(Calendar.MONTH) + 1, cfg.dueDay)
                    : makeDate(nextBillAfterToday.get(Calendar.YEAR), nextBillAfterToday.get(Calendar.MONTH) + 2, cfg.dueDay);
            s.interestFreeDaysToday = Math.max(0, daysBetween(today, dueForToday));

            String prevBillIso = fmtDate(prevBill);
            String lastBillIso = fmtDate(lastBill);
            double billedOut = 0.0;
            double unbilledOut = 0.0;

            for (TxLite t : txs) {
                double deltaOut = 0.0;
                if (t.accountId == cfg.accountId) {
                    if ("Withdrawal".equalsIgnoreCase(t.code) || "Transfer".equalsIgnoreCase(t.code)) {
                        bal -= t.amount;
                        deltaOut = t.amount;
                    } else if ("Deposit".equalsIgnoreCase(t.code)) {
                        bal += t.amount;
                        deltaOut = -t.amount;
                    }
                } else if ("Transfer".equalsIgnoreCase(t.code) && t.toAccountId == cfg.accountId) {
                    bal += t.toAmount;
                    deltaOut = -t.toAmount;
                } else {
                    continue;
                }

                if (t.date10.compareTo(prevBillIso) > 0 && t.date10.compareTo(lastBillIso) <= 0) {
                    billedOut += deltaOut;
                } else if (t.date10.compareTo(lastBillIso) > 0 && t.date10.compareTo(todayIso) <= 0) {
                    unbilledOut += deltaOut;
                }
            }

            s.currentDebt = bal < 0.0 ? -bal : 0.0;
            s.billedAmount = Math.max(0.0, billedOut);
            s.unbilledAmount = Math.max(0.0, unbilledOut);
            if (cfg.creditLimit > 0.0) {
                s.utilizationPct = Math.min(999.9, (s.currentDebt / cfg.creditLimit) * 100.0);
            }
            if (s.interestFreeDaysToday > bestFree) {
                bestFree = s.interestFreeDaysToday;
                bestIdx = list.size();
            }
            list.add(s);
        }

        if (!list.isEmpty()) list.get(bestIdx).isBestCardToday = true;
        return list;
    }

    public static long repayCreditCard(Context context, long cardAccountId, long fromAccountId, double amount, String isoDate) {
        return HaokeDataStore.createStandardTransaction(
                context,
                fromAccountId,
                cardAccountId,
                TransactionTypes.Transfer,
                amount,
                isoDate,
                "",
                Constants.NOT_SET,
                "",
                HaokeDataStore.tr(context, "信用卡一键还款", "Credit Card One-Click Repayment")
        );
    }

    // ===== Feature 6: Monthly Financial Health & Budget Alerts =====

    public static class CategoryBudgetRow {
        public long categoryId;
        public String categoryName;
        public double budgetAmount;
        public double actualSpent;
        public double usedPct;
        public int alertLevel; // 0=Safe, 1=Warning(75-99%), 2=Exceeded(>=100%)
    }

    public static class CategoryShareRow {
        public long categoryId;
        public String categoryName;
        public double amount;
        public double sharePct;
    }

    public static class MonthlyHealthReport {
        public String yearMonth;
        public double income;
        public double expense;
        public double netSavings;
        public double savingsRatePct;
        public double prevMonthExpense;
        public double momExpenseDeltaPct;
        public double totalBudget;
        public double totalBudgetUsedPct;
        public int overallAlertLevel;
        public int remainingDaysInMonth;
        public double dailySafeSpend;
        public double pendingReimburseAmount;
        public double adjustedRealExpense;
        public List<CategoryBudgetRow> budgetRows = new ArrayList<>();
        public List<CategoryShareRow> topCategories = new ArrayList<>();
    }

    public static MonthlyHealthReport analyzeMonth(Context context, int year, int month) {
        MonthlyHealthReport rep = new MonthlyHealthReport();
        rep.yearMonth = String.format(Locale.US, "%04d-%02d", year, month);
        int dim = daysInMonth(year, month);
        String startIso = String.format(Locale.US, "%04d-%02d-01", year, month);
        String endIso = String.format(Locale.US, "%04d-%02d-%02d", year, month, dim);

        int prevY = month == 1 ? year - 1 : year;
        int prevM = month == 1 ? 12 : month - 1;
        String prevStart = String.format(Locale.US, "%04d-%02d-01", prevY, prevM);
        String prevEnd = String.format(Locale.US, "%04d-%02d-%02d", prevY, prevM, daysInMonth(prevY, prevM));

        Map<Long, String> catNames = new HashMap<>();
        for (Category c : HaokeDataStore.loadActiveCategories(context)) {
            if (c.getId() != null) catNames.put(c.getId(), c.getName());
        }

        Map<Long, Double> spendByCat = new HashMap<>();
        for (TxLite t : loadAllValidTxLite(context)) {
            if ("Transfer".equalsIgnoreCase(t.code)) continue;
            if (t.date10.compareTo(startIso) >= 0 && t.date10.compareTo(endIso) <= 0) {
                if ("Deposit".equalsIgnoreCase(t.code)) {
                    rep.income += t.amount;
                } else if ("Withdrawal".equalsIgnoreCase(t.code)) {
                    rep.expense += t.amount;
                    Double prev = spendByCat.get(t.categoryId);
                    spendByCat.put(t.categoryId, (prev != null ? prev : 0.0) + t.amount);
                }
            } else if (t.date10.compareTo(prevStart) >= 0 && t.date10.compareTo(prevEnd) <= 0) {
                if ("Withdrawal".equalsIgnoreCase(t.code)) {
                    rep.prevMonthExpense += t.amount;
                }
            }
        }

        rep.netSavings = rep.income - rep.expense;
        if (rep.income > 0) rep.savingsRatePct = (rep.netSavings / rep.income) * 100.0;
        if (rep.prevMonthExpense > 0) {
            rep.momExpenseDeltaPct = ((rep.expense - rep.prevMonthExpense) / rep.prevMonthExpense) * 100.0;
        }

        for (HaokeDataStore.ReimburseItem r : loadReimburseItems(context)) {
            if ("pending".equals(r.status) && "reimburse".equals(r.kind)
                    && r.createdDate != null && r.createdDate.startsWith(rep.yearMonth)) {
                rep.pendingReimburseAmount += r.expectedAmount;
            }
        }
        rep.adjustedRealExpense = Math.max(0.0, rep.expense - rep.pendingReimburseAmount);

        // Load monthly or yearly budget
        BudgetRepository bRepo = new BudgetRepository(context);
        Budget budget = bRepo.loadByName(rep.yearMonth);
        boolean isMonthly = budget != null;
        if (budget == null) {
            budget = bRepo.loadByName(String.format(Locale.US, "%04d", year));
        }

        if (budget != null && budget.getId() != null) {
            BudgetEntryRepository beRepo = new BudgetEntryRepository(context);
            try (Cursor c = context.getContentResolver().query(
                    beRepo.getUri(), beRepo.getAllColumns(),
                    BudgetEntry.BUDGETYEARID + "=?",
                    new String[]{Long.toString(budget.getId())}, null)) {
                if (c != null) {
                    while (c.moveToNext()) {
                        BudgetEntry be = new BudgetEntry();
                        be.loadFromCursor(c);
                        if (!Boolean.TRUE.equals(be.getActive())) continue;
                        double monthlyAmt = isMonthly ? Math.abs(be.getAmount()) : Math.abs(be.getMonthlyAmount());
                        if (monthlyAmt <= 0.0) continue;

                        long cid = be.getCategoryId() != null ? be.getCategoryId() : Constants.NOT_SET;
                        String cname = catNames.containsKey(cid) ? catNames.get(cid)
                                : HaokeDataStore.tr(context, "未分类", "Uncategorized");
                        double spent = spendByCat.containsKey(cid) ? spendByCat.get(cid) : 0.0;
                        if (be.getAmount() > 0 && spent == 0.0
                                && (cname.toLowerCase(Locale.ROOT).contains("income") || cname.contains("收入") || cname.contains("工资"))) {
                            continue;
                        }

                        CategoryBudgetRow row = new CategoryBudgetRow();
                        row.categoryId = cid;
                        row.categoryName = cname;
                        row.budgetAmount = monthlyAmt;
                        row.actualSpent = spent;
                        row.usedPct = (spent / monthlyAmt) * 100.0;
                        row.alertLevel = classifyAlert(row.usedPct);
                        rep.totalBudget += monthlyAmt;
                        rep.budgetRows.add(row);
                    }
                }
            } catch (Exception e) {
                Timber.e(e, "Failed reading budget entries");
            }
            Collections.sort(rep.budgetRows, (a, b) -> Double.compare(b.usedPct, a.usedPct));
        }

        if (rep.totalBudget > 0) {
            rep.totalBudgetUsedPct = (rep.expense / rep.totalBudget) * 100.0;
            rep.overallAlertLevel = classifyAlert(rep.totalBudgetUsedPct);
        }

        Calendar now = Calendar.getInstance();
        if (now.get(Calendar.YEAR) == year && (now.get(Calendar.MONTH) + 1) == month) {
            rep.remainingDaysInMonth = Math.max(1, dim - now.get(Calendar.DAY_OF_MONTH) + 1);
        } else {
            rep.remainingDaysInMonth = dim;
        }
        if (rep.totalBudget > 0) {
            rep.dailySafeSpend = Math.max(0.0, (rep.totalBudget - rep.expense) / rep.remainingDaysInMonth);
        }

        for (Map.Entry<Long, Double> kv : spendByCat.entrySet()) {
            if (kv.getValue() <= 0) continue;
            CategoryShareRow sr = new CategoryShareRow();
            sr.categoryId = kv.getKey();
            sr.categoryName = catNames.containsKey(kv.getKey()) ? catNames.get(kv.getKey())
                    : HaokeDataStore.tr(context, "未分类", "Uncategorized");
            sr.amount = kv.getValue();
            sr.sharePct = rep.expense > 0 ? (kv.getValue() / rep.expense) * 100.0 : 0.0;
            rep.topCategories.add(sr);
        }
        Collections.sort(rep.topCategories, (a, b) -> Double.compare(b.amount, a.amount));
        if (rep.topCategories.size() > 8) {
            rep.topCategories = new ArrayList<>(rep.topCategories.subList(0, 8));
        }
        return rep;
    }

    // ===== Feature 8: Reimburse / Lend / Borrow Tracker =====

    public static List<HaokeDataStore.ReimburseItem> loadReimburseItems(Context context) {
        try {
            String json = new InfoService(context).getInfoValue(HaokeDataStore.KEY_REIMBURSE, "");
            if (!TextUtils.isEmpty(json)) {
                Type type = new TypeToken<List<HaokeDataStore.ReimburseItem>>() {}.getType();
                List<HaokeDataStore.ReimburseItem> parsed = HaokeDataStore.GSON.fromJson(json, type);
                if (parsed != null) return parsed;
            }
        } catch (Exception e) {
            Timber.e(e, "Failed loading HAOKE_REIMBURSE_V1");
        }
        return new ArrayList<>();
    }

    public static boolean saveReimburseItems(Context context, List<HaokeDataStore.ReimburseItem> items) {
        try {
            return new InfoService(context).setInfoValue(HaokeDataStore.KEY_REIMBURSE, HaokeDataStore.GSON.toJson(items));
        } catch (Exception e) {
            Timber.e(e, "Failed saving HAOKE_REIMBURSE_V1");
            return false;
        }
    }

    public static boolean addReimburseItem(Context context, HaokeDataStore.ReimburseItem item) {
        List<HaokeDataStore.ReimburseItem> items = loadReimburseItems(context);
        if (TextUtils.isEmpty(item.id)) item.id = "rmb_" + System.currentTimeMillis();
        if (TextUtils.isEmpty(item.createdDate)) item.createdDate = new MmxDate().toIsoDateString();
        if (TextUtils.isEmpty(item.status)) item.status = "pending";
        items.add(0, item);
        return saveReimburseItems(context, items);
    }

    public static boolean deleteReimburseItem(Context context, String id) {
        List<HaokeDataStore.ReimburseItem> items = loadReimburseItems(context);
        boolean removed = false;
        for (int i = items.size() - 1; i >= 0; i--) {
            if (id.equals(items.get(i).id)) {
                items.remove(i);
                removed = true;
            }
        }
        return removed && saveReimburseItems(context, items);
    }

    public static boolean settleReimburseItem(Context context, String itemId, long accountId, double amount, String settleDate) {
        List<HaokeDataStore.ReimburseItem> items = loadReimburseItems(context);
        for (HaokeDataStore.ReimburseItem item : items) {
            if (!itemId.equals(item.id)) continue;
            if ("settled".equals(item.status)) return false;

            TransactionTypes txType = "borrow".equals(item.kind) ? TransactionTypes.Withdrawal : TransactionTypes.Deposit;
            String prefix = "reimburse".equals(item.kind)
                    ? HaokeDataStore.tr(context, "报销到账核销: ", "Reimbursement Settled: ")
                    : ("lend".equals(item.kind)
                    ? HaokeDataStore.tr(context, "收回借款核销: ", "Loan Repaid: ")
                    : HaokeDataStore.tr(context, "归还借款核销: ", "Debt Repaid: "));

            long newTxId = HaokeDataStore.createStandardTransaction(
                    context, accountId, Constants.NOT_SET, txType,
                    amount > 0 ? amount : item.expectedAmount,
                    TextUtils.isEmpty(settleDate) ? new MmxDate().toIsoDateString() : settleDate,
                    TextUtils.isEmpty(item.counterparty) ? HaokeDataStore.tr(context, "往来核销", "Settlement") : item.counterparty,
                    Constants.NOT_SET, "", prefix + (item.note != null ? item.note : "")
            );
            if (newTxId <= 0) return false;

            item.status = "settled";
            item.settledTransId = newTxId;
            item.settledDate = TextUtils.isEmpty(settleDate) ? new MmxDate().toIsoDateString() : settleDate;
            return saveReimburseItems(context, items);
        }
        return false;
    }

    public static String kindLabel(Context context, String kind) {
        if ("reimburse".equals(kind)) return HaokeDataStore.tr(context, "待报销", "Reimburse");
        if ("lend".equals(kind)) return HaokeDataStore.tr(context, "借出/应收", "Lent");
        if ("borrow".equals(kind)) return HaokeDataStore.tr(context, "借入/应付", "Borrowed");
        return kind != null ? kind : "";
    }

    // ===== Helpers =====

    private static class TxLite {
        long accountId;
        long toAccountId;
        long categoryId;
        String code;
        double amount;
        double toAmount;
        String date10;
    }

    private static List<TxLite> loadAllValidTxLite(Context context) {
        List<TxLite> list = new ArrayList<>();
        AccountTransactionRepository repo = new AccountTransactionRepository(context);
        try (Cursor c = context.getContentResolver().query(
                repo.getUri(),
                new String[]{ITransactionEntity.ACCOUNTID, ITransactionEntity.TOACCOUNTID,
                        ITransactionEntity.CATEGID, ITransactionEntity.TRANSCODE,
                        ITransactionEntity.TRANSAMOUNT, ITransactionEntity.TOTRANSAMOUNT,
                        ITransactionEntity.TRANSDATE},
                "(DELETEDTIME IS NULL OR DELETEDTIME = '') AND (STATUS IS NULL OR STATUS <> 'V')",
                null, null)) {
            if (c != null) {
                while (c.moveToNext()) {
                    String dt = c.getString(6);
                    if (TextUtils.isEmpty(dt) || dt.length() < 10) continue;
                    TxLite t = new TxLite();
                    t.accountId = c.getLong(0);
                    t.toAccountId = c.getLong(1);
                    t.categoryId = c.getLong(2);
                    t.code = c.getString(3) != null ? c.getString(3) : "";
                    t.amount = c.getDouble(4);
                    t.toAmount = c.getDouble(5);
                    t.date10 = dt.substring(0, 10);
                    list.add(t);
                }
            }
        } catch (Exception e) {
            Timber.e(e, "Failed querying transactions for finance engine");
        }
        return list;
    }

    private static int classifyAlert(double pct) {
        if (pct >= 100.0) return 2;
        if (pct >= 75.0) return 1;
        return 0;
    }

    private static Calendar zeroTime(Calendar cal) {
        cal.set(Calendar.HOUR_OF_DAY, 12);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal;
    }

    private static int daysInMonth(int y, int m) {
        Calendar c = Calendar.getInstance();
        c.set(y, m - 1, 1);
        return c.getActualMaximum(Calendar.DAY_OF_MONTH);
    }

    private static Calendar makeDate(int y, int m1Based, int day) {
        while (m1Based < 1) { m1Based += 12; y--; }
        while (m1Based > 12) { m1Based -= 12; y++; }
        int d = Math.max(1, Math.min(day, daysInMonth(y, m1Based)));
        Calendar c = Calendar.getInstance();
        c.set(y, m1Based - 1, d, 12, 0, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c;
    }

    private static int daysBetween(Calendar from, Calendar to) {
        long diffMs = to.getTimeInMillis() - from.getTimeInMillis();
        return (int) Math.round(diffMs / 86400000.0);
    }

    private static String fmtDate(Calendar c) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.getTime());
    }
}
