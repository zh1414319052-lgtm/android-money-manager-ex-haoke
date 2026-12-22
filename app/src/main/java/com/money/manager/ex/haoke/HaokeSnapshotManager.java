/*
 * Haoke Community Edition Extension - Feature 4
 * Local Snapshot & One-Click Time-Machine Rollback Manager
 * GNU GPL v3.0
 */
package com.money.manager.ex.haoke;

import android.content.Context;
import android.text.TextUtils;

import com.google.gson.annotations.SerializedName;
import com.money.manager.ex.MmexApplication;
import com.money.manager.ex.core.database.DatabaseManager;
import com.money.manager.ex.database.MmxOpenHelper;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import timber.log.Timber;

public final class HaokeSnapshotManager {

    private static final int DEFAULT_MAX_KEEP = 20;

    private HaokeSnapshotManager() {}

    public static class SnapshotInfo {
        @SerializedName("id")         public String id = "";
        @SerializedName("createdIso") public String createdIso = "";
        @SerializedName("reason")     public String reason = "";
        @SerializedName("sizeBytes")  public long sizeBytes = 0L;
        @SerializedName("sha256")     public String sha256 = "";
        @SerializedName("trxCount")   public long trxCount = 0L;

        public transient File file;
        public transient File metaFile;
    }

    public static File getCurrentDbFile(Context context) {
        String path = new DatabaseManager(context).getDatabasePath();
        return TextUtils.isEmpty(path) ? null : new File(path);
    }

    public static File getSnapshotDir(Context context) {
        File dbFile = getCurrentDbFile(context);
        String stem = "default_db";
        File parentDir = null;
        if (dbFile != null) {
            String name = dbFile.getName();
            int dot = name.lastIndexOf('.');
            stem = (dot > 0 ? name.substring(0, dot) : name).replaceAll("[^a-zA-Z0-9._\\-\\u4e00-\\u9fa5]", "_");
            parentDir = dbFile.getParentFile();
        }
        File dir = null;
        if (parentDir != null && parentDir.canWrite()) {
            dir = new File(new File(parentDir, "haoke_snapshots"), stem);
        }
        if (dir == null || (!dir.exists() && !dir.mkdirs())) {
            File ext = context.getExternalFilesDir("haoke_snapshots");
            File fallbackRoot = ext != null ? ext : new File(context.getFilesDir(), "haoke_snapshots");
            dir = new File(fallbackRoot, stem);
            if (!dir.exists()) {
                dir.mkdirs();
            }
        }
        return dir;
    }

    public static void checkpointCurrentDb() {
        try {
            MmexApplication app = MmexApplication.getApp();
            if (app != null && app.openHelperAtomicReference != null) {
                MmxOpenHelper helper = app.openHelperAtomicReference.get();
                if (helper != null) {
                    helper.getWritableDatabase().query("PRAGMA wal_checkpoint(TRUNCATE);").close();
                }
            }
        } catch (Exception e) {
            Timber.d(e, "WAL checkpoint skipped");
        }
    }

    public static SnapshotInfo createSnapshot(Context context, String reason) {
        File dbFile = getCurrentDbFile(context);
        if (dbFile == null || !dbFile.exists()) {
            return null;
        }
        checkpointCurrentDb();

        File snapDir = getSnapshotDir(context);
        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(new Date());
        String ext = dbFile.getName().toLowerCase(Locale.ROOT).endsWith(".emb") ? ".emb" : ".mmb";
        File dstFile = new File(snapDir, stamp + ext);
        File metaFile = new File(snapDir, stamp + ext + ".meta.json");

        if (!copyFile(dbFile, dstFile)) {
            return null;
        }

        SnapshotInfo info = new SnapshotInfo();
        info.id = stamp;
        info.createdIso = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
        info.reason = TextUtils.isEmpty(reason)
                ? HaokeDataStore.tr(context, "手动快照", "Manual Snapshot")
                : reason;
        info.sizeBytes = dstFile.length();
        info.sha256 = HaokeDataStore.sha256File(dstFile);
        try {
            info.trxCount = HaokeDataStore.countActiveTransactions(context);
        } catch (Exception e) {
            info.trxCount = 0;
        }
        info.file = dstFile;
        info.metaFile = metaFile;

        writeUtf8(metaFile, HaokeDataStore.GSON.toJson(info));
        pruneSnapshots(context, DEFAULT_MAX_KEEP);
        return info;
    }

    public static List<SnapshotInfo> listSnapshots(Context context) {
        List<SnapshotInfo> result = new ArrayList<>();
        File snapDir = getSnapshotDir(context);
        File[] files = snapDir.listFiles();
        if (files == null) return result;

        for (File f : files) {
            if (!f.isFile()) continue;
            String lower = f.getName().toLowerCase(Locale.ROOT);
            if (!lower.endsWith(".mmb") && !lower.endsWith(".emb")) continue;

            File metaFile = new File(f.getAbsolutePath() + ".meta.json");
            SnapshotInfo info = null;
            if (metaFile.exists()) {
                try {
                    String json = readUtf8(metaFile);
                    info = HaokeDataStore.GSON.fromJson(json, SnapshotInfo.class);
                } catch (Exception e) {
                    Timber.w(e, "Invalid snapshot metadata: %s", metaFile.getName());
                }
            }
            if (info == null) {
                info = new SnapshotInfo();
                info.id = f.getName();
                info.createdIso = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                        .format(new Date(f.lastModified()));
                info.reason = HaokeDataStore.tr(context, "本地快照", "Local Snapshot");
                info.sizeBytes = f.length();
            }
            info.file = f;
            info.metaFile = metaFile;
            result.add(info);
        }

        Collections.sort(result, (a, b) -> b.id.compareTo(a.id));
        return result;
    }

    public static boolean deleteSnapshot(SnapshotInfo info) {
        if (info == null) return false;
        boolean ok = true;
        if (info.file != null && info.file.exists()) {
            ok = info.file.delete();
        }
        if (info.metaFile != null && info.metaFile.exists()) {
            info.metaFile.delete();
        }
        return ok;
    }

    public static void pruneSnapshots(Context context, int maxKeep) {
        List<SnapshotInfo> all = listSnapshots(context);
        for (int i = maxKeep; i < all.size(); i++) {
            deleteSnapshot(all.get(i));
        }
    }

    public static boolean isValidSqliteOrEncryptedDb(File file, boolean expectEncrypted) {
        if (file == null || !file.exists() || file.length() < 4096) return false;
        if (expectEncrypted) return true;
        byte[] header = new byte[16];
        try (FileInputStream fis = new FileInputStream(file)) {
            if (fis.read(header) != 16) return false;
        } catch (Exception e) {
            return false;
        }
        byte[] magic = "SQLite format 3\0".getBytes(StandardCharsets.US_ASCII);
        return Arrays.equals(header, magic);
    }

    public static synchronized boolean replaceCurrentDatabaseSafely(
            Context context,
            File sourceDbFile,
            String safetySnapshotReason,
            String[] errorOut
    ) {
        File targetDb = getCurrentDbFile(context);
        if (targetDb == null) {
            if (errorOut != null && errorOut.length > 0) {
                errorOut[0] = HaokeDataStore.tr(context, "未定位到当前账本文件。", "Current database file not found.");
            }
            return false;
        }

        boolean encrypted = targetDb.getName().toLowerCase(Locale.ROOT).endsWith(".emb");
        if (!isValidSqliteOrEncryptedDb(sourceDbFile, encrypted)) {
            if (errorOut != null && errorOut.length > 0) {
                errorOut[0] = HaokeDataStore.tr(context, "目标文件不是有效的 SQLite 账本，已拒绝替换。",
                        "Source file is not a valid SQLite database.");
            }
            return false;
        }

        // 1. Always create safety snapshot first
        SnapshotInfo safety = createSnapshot(context, safetySnapshotReason);

        // 2. Close active DB handle
        MmexApplication app = MmexApplication.getApp();
        if (app != null) {
            app.closeDatabase();
        }

        // Remove stale WAL/SHM sidecars
        File wal = new File(targetDb.getAbsolutePath() + "-wal");
        File shm = new File(targetDb.getAbsolutePath() + "-shm");
        if (wal.exists()) wal.delete();
        if (shm.exists()) shm.delete();

        boolean copied = copyFile(sourceDbFile, targetDb);
        if (!copied) {
            if (safety != null && safety.file != null && safety.file.exists()) {
                copyFile(safety.file, targetDb);
            }
            if (app != null) app.initDb(targetDb.getAbsolutePath());
            if (errorOut != null && errorOut.length > 0) {
                errorOut[0] = HaokeDataStore.tr(context, "覆盖写入账本失败，已恢复原账本。",
                        "Failed replacing database file; original database kept.");
            }
            return false;
        }

        // 3. Reopen database
        try {
            if (app != null) {
                app.initDb(targetDb.getAbsolutePath());
                // Touch database to verify it opens cleanly
                HaokeDataStore.countActiveTransactions(context);
            }
            return true;
        } catch (Exception e) {
            Timber.e(e, "Failed reopening replaced DB, rolling back");
            if (app != null) app.closeDatabase();
            if (safety != null && safety.file != null && safety.file.exists()) {
                copyFile(safety.file, targetDb);
            }
            if (app != null) app.initDb(targetDb.getAbsolutePath());
            if (errorOut != null && errorOut.length > 0) {
                errorOut[0] = HaokeDataStore.tr(context, "新账本校验失败，已自动从安全快照还原。",
                        "Replacement DB verification failed; automatically rolled back.");
            }
            return false;
        }
    }

    public static boolean copyFile(File src, File dst) {
        if (src == null || dst == null || !src.exists()) return false;
        try {
            File parent = dst.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            try (FileInputStream in = new FileInputStream(src);
                 FileOutputStream out = new FileOutputStream(dst)) {
                byte[] buf = new byte[65536];
                int len;
                while ((len = in.read(buf)) > 0) {
                    out.write(buf, 0, len);
                }
                out.flush();
                out.getFD().sync();
            }
            return true;
        } catch (Exception e) {
            Timber.e(e, "copyFile failed: %s -> %s", src.getAbsolutePath(), dst.getAbsolutePath());
            return false;
        }
    }

    private static void writeUtf8(File file, String content) {
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            Timber.e(e, "writeUtf8 failed");
        }
    }

    private static String readUtf8(File file) {
        try (FileInputStream fis = new FileInputStream(file)) {
            byte[] data = new byte[(int) file.length()];
            int read = 0;
            while (read < data.length) {
                int r = fis.read(data, read, data.length - read);
                if (r <= 0) break;
                read += r;
            }
            return new String(data, 0, read, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }
}
