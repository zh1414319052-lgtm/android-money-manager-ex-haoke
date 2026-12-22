/*
 * Haoke Community Edition Extension - Feature 2
 * LAN Direct Sync Activity (UDP Discovery + PIN + Pull / Push / Smart Merge)
 * GNU GPL v3.0
 */
package com.money.manager.ex.haoke;

import android.app.AlertDialog;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.money.manager.ex.home.MainActivity;

import java.util.List;
import java.util.Locale;

public class HaokeLanSyncActivity extends HaokeToolBaseActivity {

    private LinearLayout discoveredContainer;
    private EditText hostEdit;
    private EditText portEdit;
    private EditText pinEdit;
    private TextView statusLogText;

    @Override
    protected String getToolTitle() {
        return HaokeDataStore.tr(this, "局域网直连同步（零云端）", "LAN Direct Sync (Zero Cloud)");
    }

    @Override
    protected void onBuildContent(LinearLayout root) {
        LinearLayout discCard = createCard(root);
        addSectionTitle(discCard, HaokeDataStore.tr(this, "1. 自动发现同一 Wi-Fi 下的电脑端", "1. Discover Desktop on Same Wi-Fi"));
        addBodyText(discCard,
                HaokeDataStore.tr(this,
                        "先在电脑端打开「浩科扩展 → 局域网直连同步」，再点击下方按钮自动发现或粘贴配对链接。",
                        "Open 'Haoke Extensions -> LAN Direct Sync' on Desktop first, then scan or paste Pair URI."),
                12, true);

        LinearLayout discBtns = createHorizontalRow(discCard);
        Button scanBtn = createStyledButton(HaokeDataStore.tr(this, "扫描局域网电脑", "Scan LAN PCs"), true);
        Button pasteUriBtn = createStyledButton(HaokeDataStore.tr(this, "粘贴配对链接", "Paste Pair URI"), false);
        scanBtn.setOnClickListener(v -> scanLanDesktops());
        pasteUriBtn.setOnClickListener(v -> pastePairUriFromClipboard());
        discBtns.addView(scanBtn);
        discBtns.addView(pasteUriBtn);

        discoveredContainer = new LinearLayout(this);
        discoveredContainer.setOrientation(LinearLayout.VERTICAL);
        discCard.addView(discoveredContainer);

        // 2. Connection form
        LinearLayout connCard = createCard(root);
        addSectionTitle(connCard, HaokeDataStore.tr(this, "2. 连接参数（仅允许局域网私网 IP）", "2. Connection Parameters (LAN Only)"));

        addBodyText(connCard, HaokeDataStore.tr(this, "电脑局域网 IP", "Desktop LAN IP"), 12, true);
        hostEdit = new EditText(this);
        hostEdit.setHint("192.168.x.x");
        connCard.addView(hostEdit);

        addBodyText(connCard, HaokeDataStore.tr(this, "端口", "Port"), 12, true);
        portEdit = new EditText(this);
        portEdit.setInputType(InputType.TYPE_CLASS_NUMBER);
        portEdit.setText(String.valueOf(HaokeLanSyncClient.DEFAULT_HTTP_PORT));
        connCard.addView(portEdit);

        addBodyText(connCard, HaokeDataStore.tr(this, "电脑端显示的 6 位配对码 (PIN)", "6-Digit Pairing PIN from Desktop"), 12, true);
        pinEdit = new EditText(this);
        pinEdit.setInputType(InputType.TYPE_CLASS_NUMBER);
        pinEdit.setHint("000000");
        connCard.addView(pinEdit);

        Button testBtn = createStyledButton(HaokeDataStore.tr(this, "校验连接并查询电脑账本信息", "Verify & Query Desktop Info"), false);
        testBtn.setOnClickListener(v -> testConnection());
        connCard.addView(testBtn);

        // 3. Sync mode buttons
        LinearLayout opsCard = createCard(root);
        addSectionTitle(opsCard, HaokeDataStore.tr(this, "3. 选择同步方式（操作前自动安全快照）", "3. Sync Actions (Auto Snapshot Protection)"));

        Button mergeBtn = createStyledButton(HaokeDataStore.tr(this, "智能增量合并到电脑（推荐，自动去重）", "Smart Merge to PC (Recommended)"), true);
        Button pullBtn = createStyledButton(HaokeDataStore.tr(this, "从电脑拉取账本覆盖手机", "Pull Desktop DB to Phone"), false);
        Button pushBtn = createStyledButton(HaokeDataStore.tr(this, "推送手机账本覆盖电脑", "Push Phone DB to Desktop"), false);

        mergeBtn.setOnClickListener(v -> confirmAndExecuteSync("merge"));
        pullBtn.setOnClickListener(v -> confirmAndExecuteSync("pull"));
        pushBtn.setOnClickListener(v -> confirmAndExecuteSync("push"));

        opsCard.addView(mergeBtn);
        opsCard.addView(pullBtn);
        opsCard.addView(pushBtn);

        // 4. Status log
        LinearLayout logCard = createCard(root);
        addSectionTitle(logCard, HaokeDataStore.tr(this, "同步状态", "Sync Status"));
        statusLogText = addBodyText(logCard, HaokeDataStore.tr(this, "就绪，等待操作。", "Ready."), 13, false);

        scanLanDesktops();
    }

    private void scanLanDesktops() {
        statusLogText.setText(HaokeDataStore.tr(this, "正在广播搜索局域网内的电脑端...", "Scanning local Wi-Fi for desktop hosts..."));
        runAsync(() -> {
            List<HaokeLanSyncClient.DiscoveredHost> hosts = HaokeLanSyncClient.discoverDesktops(2200);
            runUi(() -> {
                discoveredContainer.removeAllViews();
                if (hosts.isEmpty()) {
                    addBodyText(discoveredContainer,
                            HaokeDataStore.tr(this, "暂未自动发现电脑端，可检查同一 Wi-Fi 或直接手动输入 IP 与 6 位配对码。",
                                    "No desktop found automatically. Ensure same Wi-Fi or enter IP & PIN manually."),
                            12, true);
                    statusLogText.setText(HaokeDataStore.tr(this, "自动扫描完成（未发现在线主机）。", "Scan complete (0 hosts found)."));
                    return;
                }
                for (HaokeLanSyncClient.DiscoveredHost h : hosts) {
                    Button b = createStyledButton(
                            String.format(Locale.US, "%s (%s:%d) - %s", h.hostname, h.host, h.port, h.db), false);
                    b.setOnClickListener(v -> {
                        hostEdit.setText(h.host);
                        portEdit.setText(String.valueOf(h.port));
                        pinEdit.requestFocus();
                        toast(HaokeDataStore.tr(this, "已填入电脑地址，请输入 6 位配对码。", "Host filled; enter 6-digit PIN."));
                    });
                    discoveredContainer.addView(b);
                }
                statusLogText.setText(String.format(Locale.US,
                        HaokeDataStore.tr(this, "已发现 %d 台局域网电脑，请点击选择并输入配对码。",
                                "Discovered %d desktop(s). Tap to select and enter PIN."),
                        hosts.size()));
            });
        });
    }

    private void pastePairUriFromClipboard() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip() == null || cm.getPrimaryClip().getItemCount() == 0) {
            toast(HaokeDataStore.tr(this, "剪贴板为空。", "Clipboard is empty."));
            return;
        }
        CharSequence raw = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
        HaokeLanSyncClient.PairParams p = HaokeLanSyncClient.parsePairUri(raw != null ? raw.toString() : "");
        if (!p.valid) {
            toast(HaokeDataStore.tr(this, "剪贴板中未检测到有效的 mmex-haoke-sync:// 配对链接。",
                    "No valid mmex-haoke-sync:// pairing URI in clipboard."));
            return;
        }
        hostEdit.setText(p.host);
        portEdit.setText(String.valueOf(p.port));
        pinEdit.setText(p.pin);
        statusLogText.setText(HaokeDataStore.tr(this, "已自动解析配对链接，可直接校验或同步。", "Pairing URI parsed!"));
    }

    private int getPortSafe() {
        try {
            int p = Integer.parseInt(portEdit.getText().toString().trim());
            return (p > 0 && p < 65536) ? p : HaokeLanSyncClient.DEFAULT_HTTP_PORT;
        } catch (Exception e) {
            return HaokeLanSyncClient.DEFAULT_HTTP_PORT;
        }
    }

    private void testConnection() {
        String host = hostEdit.getText().toString().trim();
        int port = getPortSafe();
        String pin = pinEdit.getText().toString().trim();
        statusLogText.setText(HaokeDataStore.tr(this, "正在校验连接...", "Querying desktop..."));
        runAsync(() -> {
            HaokeLanSyncClient.RemoteDbInfo info = HaokeLanSyncClient.fetchDesktopInfo(this, host, port, pin);
            runUi(() -> {
                if (info.ok) {
                    statusLogText.setText(String.format(Locale.US,
                            HaokeDataStore.tr(this,
                                    "连接成功！\n电脑账本：%s\n大小：%s | 交易笔数：%d\nSHA-256: %s",
                                    "Connected!\nDesktop DB: %s\nSize: %s | Transactions: %d\nSHA-256: %s"),
                            info.dbName, HaokeDataStore.formatFileSize(info.sizeBytes),
                            info.trxCount, info.sha256.length() > 16 ? info.sha256.substring(0, 16) : info.sha256));
                } else {
                    statusLogText.setText(HaokeDataStore.tr(this, "连接失败：", "Connection failed: ") + info.error);
                }
            });
        });
    }

    private void confirmAndExecuteSync(String mode) {
        String host = hostEdit.getText().toString().trim();
        int port = getPortSafe();
        String pin = pinEdit.getText().toString().trim();
        if (host.isEmpty() || pin.isEmpty()) {
            toast(HaokeDataStore.tr(this, "请填写电脑 IP 和 6 位配对码。", "Enter Desktop IP and 6-digit PIN."));
            return;
        }

        String confirmMsg = "pull".equals(mode)
                ? HaokeDataStore.tr(this, "确认从电脑拉取账本覆盖手机端？（手机端旧账本会先自动保存本地快照）",
                "Pull desktop DB to replace phone DB? (Auto safety snapshot created first)")
                : ("push".equals(mode)
                ? HaokeDataStore.tr(this, "确认将手机账本推送覆盖电脑端？（电脑端会先自动创建快照）",
                "Push phone DB to replace desktop DB? (Desktop auto-snapshots first)")
                : HaokeDataStore.tr(this, "确认将手机端新增交易智能去重合并到电脑端？",
                "Smart-merge new mobile transactions into desktop DB?"));

        new AlertDialog.Builder(this)
                .setTitle(HaokeDataStore.tr(this, "确认局域网同步", "Confirm LAN Sync"))
                .setMessage(confirmMsg)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    statusLogText.setText(HaokeDataStore.tr(this, "正在同步传输与校验...", "Syncing & verifying checksum..."));
                    runAsync(() -> {
                        HaokeLanSyncClient.SyncResult res;
                        if ("pull".equals(mode)) {
                            res = HaokeLanSyncClient.pullFromDesktop(this, host, port, pin);
                        } else if ("push".equals(mode)) {
                            res = HaokeLanSyncClient.pushToDesktop(this, host, port, pin, false);
                        } else {
                            res = HaokeLanSyncClient.pushToDesktop(this, host, port, pin, true);
                        }
                        runUi(() -> {
                            statusLogText.setText(res.message);
                            new AlertDialog.Builder(this)
                                    .setTitle(res.ok
                                            ? HaokeDataStore.tr(this, "同步成功", "Sync Successful")
                                            : HaokeDataStore.tr(this, "同步失败", "Sync Failed"))
                                    .setMessage(res.message)
                                    .setPositiveButton(android.R.string.ok, (d2, w2) -> {
                                        if (res.ok && "pull".equals(mode)) {
                                            Intent i = new Intent(this, MainActivity.class);
                                            i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
                                            startActivity(i);
                                            finish();
                                        }
                                    })
                                    .show();
                        });
                    });
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }
}
