/*
 * Haoke Community Edition Extension - Feature 4
 * Local Snapshot & One-Click Time-Machine Rollback Activity
 * GNU GPL v3.0
 */
package com.money.manager.ex.haoke;

import android.app.AlertDialog;
import android.content.Intent;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.money.manager.ex.home.MainActivity;

import java.util.List;
import java.util.Locale;

public class HaokeSnapshotActivity extends HaokeToolBaseActivity {

    private TextView dirInfoText;
    private LinearLayout listContainer;

    @Override
    protected String getToolTitle() {
        return HaokeDataStore.tr(this, "本地快照与一键时光机回滚", "Local Snapshots & Rollback");
    }

    @Override
    protected void onBuildContent(LinearLayout root) {
        LinearLayout topCard = createCard(root);
        dirInfoText = addBodyText(topCard, "", 12, true);
        Button createBtn = createStyledButton(HaokeDataStore.tr(this, "立即创建安全快照", "Create Snapshot Now"), true);
        createBtn.setOnClickListener(v -> promptCreateSnapshot());
        topCard.addView(createBtn);

        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(listContainer);

        refresh();
    }

    private void refresh() {
        runAsync(() -> {
            String dirPath = HaokeSnapshotManager.getSnapshotDir(this).getAbsolutePath();
            List<HaokeSnapshotManager.SnapshotInfo> list = HaokeSnapshotManager.listSnapshots(this);
            runUi(() -> {
                dirInfoText.setText(HaokeDataStore.tr(this, "快照目录：", "Snapshot Folder: ") + dirPath);
                renderSnapshots(list);
            });
        });
    }

    private void renderSnapshots(List<HaokeSnapshotManager.SnapshotInfo> list) {
        listContainer.removeAllViews();
        if (list.isEmpty()) {
            addBodyText(listContainer, HaokeDataStore.tr(this,
                    "暂无本地快照。账单导入、局域网同步、批量删除前都会自动保存快照。",
                    "No local snapshots yet. Automatic snapshots are taken before imports, syncs, and batch deletes."),
                    13, true);
            return;
        }
        for (HaokeSnapshotManager.SnapshotInfo snap : list) {
            LinearLayout card = createCard(listContainer);
            addSectionTitle(card, snap.createdIso + "  —  " + snap.reason);
            String shaShort = snap.sha256 != null && snap.sha256.length() > 16 ? snap.sha256.substring(0, 16) : "";
            addBodyText(card, String.format(Locale.US,
                    HaokeDataStore.tr(this, "大小：%s  |  交易笔数：%d  |  SHA-256: %s",
                            "Size: %s  |  Transactions: %d  |  SHA-256: %s"),
                    HaokeDataStore.formatFileSize(snap.sizeBytes), snap.trxCount, shaShort), 12, true);

            LinearLayout row = createHorizontalRow(card);
            Button restoreBtn = createStyledButton(HaokeDataStore.tr(this, "一键回滚", "Restore"), true);
            Button delBtn = createStyledButton(HaokeDataStore.tr(this, "删除", "Delete"), false);
            restoreBtn.setOnClickListener(v -> confirmRestore(snap));
            delBtn.setOnClickListener(v -> runAsync(() -> {
                HaokeSnapshotManager.deleteSnapshot(snap);
                refresh();
            }));
            row.addView(restoreBtn);
            row.addView(delBtn);
        }
    }

    private void promptCreateSnapshot() {
        EditText ed = new EditText(this);
        ed.setText(HaokeDataStore.tr(this, "手动安全快照", "Manual Safety Snapshot"));
        new AlertDialog.Builder(this)
                .setTitle(HaokeDataStore.tr(this, "创建本地快照", "Create Snapshot"))
                .setView(ed)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    String reason = ed.getText().toString().trim();
                    runAsync(() -> {
                        HaokeSnapshotManager.SnapshotInfo info = HaokeSnapshotManager.createSnapshot(this, reason);
                        runUi(() -> {
                            toast(info != null
                                    ? HaokeDataStore.tr(this, "快照已创建", "Snapshot created")
                                    : HaokeDataStore.tr(this, "创建快照失败", "Snapshot failed"));
                            refresh();
                        });
                    });
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void confirmRestore(HaokeSnapshotManager.SnapshotInfo snap) {
        new AlertDialog.Builder(this)
                .setTitle(HaokeDataStore.tr(this, "确认回滚账本", "Confirm Restore"))
                .setMessage(String.format(Locale.US,
                        HaokeDataStore.tr(this,
                                "确定回滚到 %s（%s）吗？\n\n系统会先自动把当前账本再保存一份保护快照，确保不会丢失最新数据。",
                                "Restore database to %s (%s)?\n\nA safety snapshot of the current database will be created automatically first."),
                        snap.createdIso, snap.reason))
                .setPositiveButton(android.R.string.ok, (d, w) -> runAsync(() -> {
                    String[] err = new String[1];
                    boolean ok = HaokeSnapshotManager.replaceCurrentDatabaseSafely(
                            this, snap.file,
                            HaokeDataStore.tr(this, "回滚前自动保护快照", "Pre-restore automatic safety snapshot"),
                            err);
                    runUi(() -> {
                        if (ok) {
                            toast(HaokeDataStore.tr(this, "账本已成功回滚！", "Database restored successfully!"));
                            Intent i = new Intent(this, MainActivity.class);
                            i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
                            startActivity(i);
                            finish();
                        } else {
                            toast(err[0] != null ? err[0] : "Restore failed");
                        }
                    });
                }))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }
}
