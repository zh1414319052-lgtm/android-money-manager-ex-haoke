/*
 * Haoke Community Edition Extension - Shared Data Store & MMEX Model Bridge
 * GNU GPL v3.0
 */
package com.money.manager.ex.haoke;

import android.content.Context;
import android.database.Cursor;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import com.google.gson.Gson;
import com.google.gson.annotations.SerializedName;
import com.google.gson.reflect.TypeToken;
import com.money.manager.ex.Constants;
import com.money.manager.ex.core.HaokeLocaleHelper;
import com.money.manager.ex.core.TransactionTypes;
import com.money.manager.ex.datalayer.AccountRepository;
import com.money.manager.ex.datalayer.AccountTransactionRepository;
import com.money.manager.ex.datalayer.CategoryRepository;
import com.money.manager.ex.datalayer.PayeeRepository;
import com.money.manager.ex.datalayer.Select;
import com.money.manager.ex.domainmodel.Account;
import com.money.manager.ex.domainmodel.AccountTransaction;
import com.money.manager.ex.domainmodel.Category;
import com.money.manager.ex.domainmodel.Payee;
import com.money.manager.ex.servicelayer.InfoService;
import com.money.manager.ex.utils.MmxDate;

import java.io.File;
import java.io.FileInputStream;
import java.lang.reflect.Type;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import info.javaperformance.money.MoneyFactory;
import timber.log.Timber;

public final class HaokeDataStore {

    public static final String KEY_IMPORT_RULES    = "HAOKE_IMPORT_RULES_V1";
    public static final String KEY_QUICK_TEMPLATES = "HAOKE_QUICK_TEMPLATES_V1";
    public static final String KEY_CREDIT_CARDS    = "HAOKE_CREDIT_CARDS_V1";
    public static final String KEY_REIMBURSE       = "HAOKE_REIMBURSE_V1";

    public static final ExecutorService IO_EXECUTOR = Executors.newFixedThreadPool(2);
    public static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    public static final Gson GSON = new Gson();

    private HaokeDataStore() {}

    public static boolean isChineseUi(Context context) {
        Locale loc = HaokeLocaleHelper.resolveEffectiveLocale(context);
        return loc != null && "zh".equalsIgnoreCase(loc.getLanguage());
    }

    public static String tr(Context context, String zh, String en) {
        return isChineseUi(context) ? zh : en;
    }

    // ===== Cross-Platform JSON Models (exact key parity with Desktop C++) =====

    public static class ImportRule {
        @SerializedName("keyword")       public String keyword = "";
        @SerializedName("categoryName")  public String categoryName = "";
        @SerializedName("payeeOverride") public String payeeOverride = "";
        @SerializedName("accountHint")   public String accountHint = "";
        @SerializedName("trxType")       public String trxType = "";
        @SerializedName("enabled")       public boolean enabled = true;
    }

    public static class QuickTemplate {
        @SerializedName("id")          public String id = "";
        @SerializedName("name")        public String name = "";
        @SerializedName("trxType")     public String trxType = "Withdrawal";
        @SerializedName("amount")      public double amount = 0.0;
        @SerializedName("accountId")   public long accountId = -1;
        @SerializedName("toAccountId") public long toAccountId = -1;
        @SerializedName("categoryId")  public long categoryId = -1;
        @SerializedName("payeeName")   public String payeeName = "";
        @SerializedName("notes")       public String notes = "";
    }

    public static class CreditCardConfig {
        @SerializedName("accountId")             public long accountId = -1;
        @SerializedName("billDay")               public int billDay = 5;
        @SerializedName("dueDay")                public int dueDay = 25;
        @SerializedName("creditLimit")           public double creditLimit = 20000.0;
        @SerializedName("defaultRepayAccountId") public long defaultRepayAccountId = -1;
    }

    public static class ReimburseItem {
        @SerializedName("id")             public String id = "";
        @SerializedName("transId")        public long transId = -1;
        @SerializedName("kind")           public String kind = "reimburse"; // reimburse | lend | borrow
        @SerializedName("counterparty")   public String counterparty = "";
        @SerializedName("expectedAmount") public double expectedAmount = 0.0;
        @SerializedName("createdDate")    public String createdDate = "";
        @SerializedName("status")         public String status = "pending"; // pending | settled
        @SerializedName("settledTransId") public long settledTransId = -1;
        @SerializedName("settledDate")    public String settledDate = "";
        @SerializedName("note")           public String note = "";
    }

    // ===== Import Rules =====

    public static List<ImportRule> getDefaultImportRules(Context context) {
        List<ImportRule> list = new ArrayList<>();
        list.add(makeRule("美团|饿了么|瑞幸|星巴克|肯德基|麦当劳|海底捞|奶茶|外卖|早餐|午餐|晚餐|咖啡|coffee|restaurant|cafe",
                tr(context, "餐饮", "Food"), ""));
        list.add(makeRule("滴滴|高德打车|地铁|公交|铁路12306|高铁|中石化|中石油|加油|停车|高速|机票|uber|taxi|metro|fuel",
                tr(context, "交通出行", "Automobile"), ""));
        list.add(makeRule("京东|淘宝|天猫|拼多多|山姆|盒马|永辉|沃尔玛|超市|便利店|全家|罗森|amazon|walmart|supermarket",
                tr(context, "购物日用", "Shopping"), ""));
        list.add(makeRule("国家电网|电费|水费|燃气|中国移动|中国联通|中国电信|话费|宽带|物业|房租|rent|utility|internet",
                tr(context, "水电居住", "Bills"), ""));
        list.add(makeRule("医院|药房|药店|挂号|体检|诊所|pharmacy|hospital|medical",
                tr(context, "医疗健康", "Healthcare"), ""));
        list.add(makeRule("电影|猫眼|爱奇艺|腾讯视频|哔哩哔哩|B站|Steam|游戏|酒店|cinema|netflix|hotel",
                tr(context, "休闲娱乐", "Leisure"), ""));
        list.add(makeRule("工资|薪资|奖金|绩效|年终奖|报销|分红|利息|salary|payroll|bonus",
                tr(context, "工资收入", "Income"), "Deposit"));
        return list;
    }

    private static ImportRule makeRule(String kw, String cat, String type) {
        ImportRule r = new ImportRule();
        r.keyword = kw;
        r.categoryName = cat;
        r.trxType = type;
        r.enabled = true;
        return r;
    }

    public static List<ImportRule> loadImportRules(Context context) {
        try {
            String json = new InfoService(context).getInfoValue(KEY_IMPORT_RULES, "");
            if (!TextUtils.isEmpty(json)) {
                Type type = new TypeToken<List<ImportRule>>() {}.getType();
                List<ImportRule> parsed = GSON.fromJson(json, type);
                if (parsed != null && !parsed.isEmpty()) {
                    return parsed;
                }
            }
        } catch (Exception e) {
            Timber.e(e, "Failed loading HAOKE_IMPORT_RULES_V1");
        }
        return getDefaultImportRules(context);
    }

    public static boolean saveImportRules(Context context, List<ImportRule> rules) {
        try {
            return new InfoService(context).setInfoValue(KEY_IMPORT_RULES, GSON.toJson(rules));
        } catch (Exception e) {
            Timber.e(e, "Failed saving HAOKE_IMPORT_RULES_V1");
            return false;
        }
    }

    public static ImportRule matchImportRule(List<ImportRule> rules, String text, String trxTypeName) {
        if (TextUtils.isEmpty(text) || rules == null) return null;
        String hay = text.toLowerCase(Locale.ROOT);
        for (ImportRule r : rules) {
            if (r == null || !r.enabled || TextUtils.isEmpty(r.keyword)) continue;
            if (!TextUtils.isEmpty(r.trxType) && !TextUtils.isEmpty(trxTypeName)
                    && !r.trxType.equalsIgnoreCase(trxTypeName)) {
                continue;
            }
            String[] tokens = r.keyword.split("[|,;]");
            for (String t : tokens) {
                String clean = t.trim().toLowerCase(Locale.ROOT);
                if (!clean.isEmpty() && hay.contains(clean)) {
                    return r;
                }
            }
        }
        return null;
    }

    // ===== Quick Templates =====

    public static List<QuickTemplate> loadQuickTemplates(Context context) {
        try {
            String json = new InfoService(context).getInfoValue(KEY_QUICK_TEMPLATES, "");
            if (!TextUtils.isEmpty(json)) {
                Type type = new TypeToken<List<QuickTemplate>>() {}.getType();
                List<QuickTemplate> parsed = GSON.fromJson(json, type);
                if (parsed != null && !parsed.isEmpty()) {
                    return parsed;
                }
            }
        } catch (Exception e) {
            Timber.e(e, "Failed loading HAOKE_QUICK_TEMPLATES_V1");
        }
        return getDefaultTemplates(context);
    }

    private static List<QuickTemplate> getDefaultTemplates(Context context) {
        long defAcct = findDefaultAccountId(context);
        List<QuickTemplate> list = new ArrayList<>();
        list.add(makeTpl("tpl_breakfast", tr(context, "早餐", "Breakfast"), "Withdrawal", 12.0, defAcct,
                tr(context, "餐饮", "Food"), tr(context, "早餐店", "Breakfast"), context));
        list.add(makeTpl("tpl_lunch", tr(context, "工作餐", "Lunch"), "Withdrawal", 28.0, defAcct,
                tr(context, "餐饮", "Food"), tr(context, "快餐店", "Lunch"), context));
        list.add(makeTpl("tpl_coffee", tr(context, "咖啡奶茶", "Coffee"), "Withdrawal", 18.0, defAcct,
                tr(context, "餐饮", "Food"), tr(context, "咖啡馆", "Coffee Shop"), context));
        list.add(makeTpl("tpl_commute", tr(context, "地铁公交", "Commute"), "Withdrawal", 5.0, defAcct,
                tr(context, "交通出行", "Automobile"), tr(context, "公共交通", "Transit"), context));
        list.add(makeTpl("tpl_salary", tr(context, "月度工资", "Salary"), "Deposit", 10000.0, defAcct,
                tr(context, "工资收入", "Income"), tr(context, "公司发薪", "Employer"), context));
        return list;
    }

    private static QuickTemplate makeTpl(String id, String name, String type, double amt, long acctId,
                                         String catName, String payee, Context ctx) {
        QuickTemplate t = new QuickTemplate();
        t.id = id;
        t.name = name;
        t.trxType = type;
        t.amount = amt;
        t.accountId = acctId;
        t.categoryId = findCategoryByName(ctx, catName);
        t.payeeName = payee;
        return t;
    }

    public static boolean saveQuickTemplates(Context context, List<QuickTemplate> templates) {
        try {
            return new InfoService(context).setInfoValue(KEY_QUICK_TEMPLATES, GSON.toJson(templates));
        } catch (Exception e) {
            Timber.e(e, "Failed saving HAOKE_QUICK_TEMPLATES_V1");
            return false;
        }
    }

    // ===== MMEX Database Entity Helpers =====

    public static List<Account> loadOpenAccounts(Context context) {
        AccountRepository repo = new AccountRepository(context);
        List<Account> all = repo.query(new Select(repo.getAllColumns())
                .where("LOWER(" + Account.STATUS + ")='open'")
                .orderBy("lower(" + Account.ACCOUNTNAME + ")"));
        if (all == null || all.isEmpty()) {
            all = repo.query(new Select(repo.getAllColumns()).orderBy("lower(" + Account.ACCOUNTNAME + ")"));
        }
        return all != null ? all : new ArrayList<>();
    }

    public static long findDefaultAccountId(Context context) {
        List<Account> accounts = loadOpenAccounts(context);
        for (Account a : accounts) {
            if (Boolean.TRUE.equals(a.getFavorite()) && a.getId() != null) {
                return a.getId();
            }
        }
        if (!accounts.isEmpty() && accounts.get(0).getId() != null) {
            return accounts.get(0).getId();
        }
        return Constants.NOT_SET;
    }

    public static long findAccountByHint(Context context, String hint, long fallbackAccountId) {
        long fb = fallbackAccountId > 0 ? fallbackAccountId : findDefaultAccountId(context);
        if (TextUtils.isEmpty(hint)) return fb;
        String low = hint.trim().toLowerCase(Locale.ROOT);
        List<Account> accounts = loadOpenAccounts(context);
        for (Account a : accounts) {
            if (a.getName() != null && a.getName().toLowerCase(Locale.ROOT).equals(low)) {
                return a.getId();
            }
        }
        for (Account a : accounts) {
            if (a.getName() != null) {
                String n = a.getName().toLowerCase(Locale.ROOT);
                if (n.contains(low) || low.contains(n)) {
                    return a.getId();
                }
            }
        }
        return fb;
    }

    public static List<Category> loadActiveCategories(Context context) {
        CategoryRepository repo = new CategoryRepository(context);
        List<Category> list = repo.query(new Select(repo.getAllColumns())
                .where(Category.ACTIVE + " <> 0 OR " + Category.ACTIVE + " IS NULL")
                .orderBy("lower(" + Category.CATEGNAME + ")"));
        return list != null ? list : new ArrayList<>();
    }

    public static long findCategoryByName(Context context, String name) {
        if (TextUtils.isEmpty(name)) return Constants.NOT_SET;
        String target = name.trim().toLowerCase(Locale.ROOT);
        List<Category> cats = loadActiveCategories(context);
        for (Category c : cats) {
            if (c.getName() != null && c.getName().toLowerCase(Locale.ROOT).equals(target)) {
                return c.getId();
            }
        }
        for (Category c : cats) {
            if (c.getName() != null && c.getName().toLowerCase(Locale.ROOT).contains(target)) {
                return c.getId();
            }
        }
        return Constants.NOT_SET;
    }

    public static long findOrCreateCategoryByName(Context context, String namePath) {
        if (TextUtils.isEmpty(namePath)) return Constants.NOT_SET;
        String clean = namePath.trim();
        long existing = findCategoryByName(context, clean);
        if (existing > 0) return existing;

        String[] parts = clean.split("[:/]");
        long parentId = Constants.NOT_SET;
        CategoryRepository repo = new CategoryRepository(context);
        for (String rawPart : parts) {
            String part = rawPart.trim();
            if (part.isEmpty()) continue;
            Category existingNode = repo.first(
                    repo.getAllColumns(),
                    "LOWER(" + Category.CATEGNAME + ")=? AND " + Category.PARENTID + "=?",
                    new String[]{part.toLowerCase(Locale.ROOT), Long.toString(parentId)},
                    null
            );
            if (existingNode != null && existingNode.getId() != null) {
                parentId = existingNode.getId();
            } else {
                Category c = new Category();
                c.setName(part);
                c.setParentId(parentId);
                c.setActive(true);
                long newId = repo.add(c);
                if (newId <= 0) return parentId;
                parentId = newId;
            }
        }
        return parentId;
    }

    public static long findOrCreatePayeeByName(Context context, String payeeName, long defaultCategoryId) {
        String clean = TextUtils.isEmpty(payeeName)
                ? tr(context, "未命名商户", "Unknown Payee")
                : payeeName.trim();
        PayeeRepository repo = new PayeeRepository(context);
        Payee existing = repo.first(
                repo.getAllColumns(),
                "LOWER(" + Payee.PAYEENAME + ")=?",
                new String[]{clean.toLowerCase(Locale.ROOT)},
                null
        );
        if (existing != null && existing.getId() != null) {
            return existing.getId();
        }
        Payee p = new Payee();
        p.setName(clean);
        p.setCategoryId(defaultCategoryId > 0 ? defaultCategoryId : Constants.NOT_SET);
        p.setActive(true);
        return repo.add(p);
    }

    public static long createStandardTransaction(
            Context context,
            long accountId,
            long toAccountId,
            TransactionTypes type,
            double amount,
            String isoDate,
            String payeeName,
            long categoryId,
            String transNumber,
            String notes
    ) {
        if (accountId <= 0 || amount <= 0.0) return Constants.NOT_SET;
        double rounded = Math.round(amount * 100.0) / 100.0;

        AccountTransaction tx = AccountTransaction.create();
        tx.setAccountId(accountId);
        tx.setTransactionType(type);
        tx.setAmount(MoneyFactory.fromDouble(rounded));
        tx.setStatus("");

        if (type == TransactionTypes.Transfer) {
            if (toAccountId <= 0 || toAccountId == accountId) return Constants.NOT_SET;
            tx.setToAccountId(toAccountId);
            tx.setToAmount(MoneyFactory.fromDouble(rounded));
            tx.setPayeeId(Constants.NOT_SET);
            tx.setCategoryId(categoryId > 0 ? categoryId : Constants.NOT_SET);
        } else {
            tx.setToAccountId(Constants.NOT_SET);
            tx.setToAmount(MoneyFactory.fromDouble(0.0));
            tx.setCategoryId(categoryId > 0 ? categoryId : Constants.NOT_SET);
            tx.setPayeeId(findOrCreatePayeeByName(context, payeeName, categoryId));
        }

        String dateClean = (!TextUtils.isEmpty(isoDate) && isoDate.length() >= 10)
                ? isoDate.substring(0, 10)
                : new MmxDate().toIsoDateString();
        tx.setDate(new MmxDate(dateClean).toDate());
        tx.setTransactionNumber(transNumber != null ? transNumber : "");
        tx.setNotes(notes != null ? notes : "");

        AccountTransactionRepository repo = new AccountTransactionRepository(context);
        AccountTransaction saved = repo.insert(tx);
        return (saved != null && saved.getId() != null) ? saved.getId() : Constants.NOT_SET;
    }

    public static long countActiveTransactions(Context context) {
        AccountTransactionRepository repo = new AccountTransactionRepository(context);
        return repo.count("(DELETEDTIME IS NULL OR DELETEDTIME = '')", null);
    }

    public static String sha256File(File file) {
        if (file == null || !file.exists()) return "";
        try (FileInputStream fis = new FileInputStream(file)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[65536];
            int n;
            while ((n = fis.read(buf)) > 0) {
                md.update(buf, 0, n);
            }
            byte[] digest = md.digest();
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format(Locale.US, "%02x", b & 0xFF));
            }
            return sb.toString();
        } catch (Exception e) {
            Timber.e(e, "SHA-256 computation failed");
            return "";
        }
    }

    public static String formatFileSize(long bytes) {
        if (bytes >= 1024L * 1024L * 1024L) {
            return String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0));
        }
        if (bytes >= 1024L * 1024L) {
            return String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0));
        }
        if (bytes >= 1024L) {
            return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        }
        return bytes + " B";
    }

    public static String formatMoney(double val) {
        return String.format(Locale.US, "%.2f", val);
    }
}
