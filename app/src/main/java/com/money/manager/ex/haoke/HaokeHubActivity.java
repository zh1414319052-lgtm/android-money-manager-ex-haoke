/*
 * Haoke Community Edition Extension - Toolbox Hub Activity (All 8 Features)
 * GNU GPL v3.0
 */
package com.money.manager.ex.haoke;

import android.content.Intent;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

public class HaokeHubActivity extends HaokeToolBaseActivity {

    @Override
    protected String getToolTitle() {
        return HaokeDataStore.tr(this, "浩科扩展中心", "Haoke Toolbox");
    }

    @Override
    protected void onBuildContent(LinearLayout root) {
        addBodyText(root,
                HaokeDataStore.tr(this,
                        "所有扩展功能 100% 本地/局域网离线运行，完全兼容标准 .mmb 账本，零云端中转与遥测。",
                        "All extensions run 100% locally/LAN offline with full standard .mmb compatibility and zero cloud telemetry."),
                13, true);

        addHubCard(root,
                HaokeDataStore.tr(this, "1. 极速记账与离线智能识别", "1. Quick Entry & Offline Smart Parser"),
                HaokeDataStore.tr(this, "一键常用模板、粘贴银行/微信/支付宝短信离线提取金额商户、可选附带压缩小票",
                        "One-tap templates, offline SMS/text parser, optional compressed receipt attach"),
                HaokeQuickEntryActivity.class);

        addHubCard(root,
                HaokeDataStore.tr(this, "2. 微信/支付宝/银行账单智能导入", "2. WeChat / Alipay / Bank CSV Importer"),
                HaokeDataStore.tr(this, "自动识别 GBK/UTF-8 编码、过滤不计收支、单号+摘要双去重、关键词自动分类",
                        "Auto GBK/UTF-8 detection, dedup by order ID & fingerprint, editable auto-category rules"),
                HaokeBillImportActivity.class);

        addHubCard(root,
                HaokeDataStore.tr(this, "3. 局域网直连同步（零云端）", "3. LAN Direct Sync (Zero Cloud)"),
                HaokeDataStore.tr(this, "同一 Wi-Fi 下自动发现电脑端，PIN 保护 + SHA-256 校验，支持拉取/推送/智能增量合并",
                        "Auto-discover desktop on local Wi-Fi, PIN + SHA-256 verified Pull / Push / Smart Merge"),
                HaokeLanSyncActivity.class);

        addHubCard(root,
                HaokeDataStore.tr(this, "4. 月度财务健康体检与预算预警", "4. Monthly Financial Health & Budget Alerts"),
                HaokeDataStore.tr(this, "储蓄率、支出环比、绿/橙/红三色预算预警、剩余日均可用额度与真实消费",
                        "Savings rate, MoM trends, green/amber/red budget alerts & daily safe spend"),
                HaokeHealthDashboardActivity.class);

        addHubCard(root,
                HaokeDataStore.tr(this, "5. 信用卡账单日、免息期与一键还款", "5. Credit Card Billing & One-Click Repay"),
                HaokeDataStore.tr(this, "已出/未出账单统计、今日刷卡最长免息推荐、还款倒计时与标准转账一键还款",
                        "Billed/unbilled tracking, best card today recommendation & one-tap transfer repay"),
                HaokeCreditCardActivity.class);

        addHubCard(root,
                HaokeDataStore.tr(this, "6. 报销、借出与借入往来追踪", "6. Reimburse / Lend / Borrow Tracker"),
                HaokeDataStore.tr(this, "集中追踪待报销与借还往来，一键核销自动生成回款/还款冲抵交易",
                        "Track pending reimbursements and personal loans with one-tap settlement"),
                HaokeReimburseActivity.class);

        addHubCard(root,
                HaokeDataStore.tr(this, "7. 本地快照与一键时光机回滚", "7. Local Snapshots & Time-Machine Rollback"),
                HaokeDataStore.tr(this, "导入/同步/批量删除前自动快照，时间轴随时一键安全回滚",
                        "Automatic safety snapshots before risky actions with one-tap rollback"),
                HaokeSnapshotActivity.class);

        addHubCard(root,
                HaokeDataStore.tr(this, "8. 小票/凭证智能压缩与图库", "8. Receipt Auto-Compression & Gallery"),
                HaokeDataStore.tr(this, "导入自动缩放至 ≤1280px JPEG 78% 节省空间，LruCache 采样缩略图流畅浏览",
                        "Auto-compress receipts to <=1280px JPEG 78% with smooth sampled thumbnail gallery"),
                HaokeReceiptGalleryActivity.class);

        // Manual signed client update check card
        LinearLayout updCard = createCard(root);
        addSectionTitle(updCard, HaokeDataStore.tr(this, "检查浩科版更新（Ed25519 官方签名）", "Check for Haoke Updates (Ed25519 Signed)"));
        addBodyText(updCard, HaokeDataStore.tr(this,
                "手动查询 haoke.org 官方签名更新通道，绝不自动后台下载或安装，仅在验签通过后由你点击前往下载页。",
                "Manually query the Ed25519-signed haoke.org release feed. Never downloads or installs automatically."), 12, true);
        android.widget.Button btnUpd = createStyledButton(HaokeDataStore.tr(this, "立即检查更新", "Check Now"), true);
        btnUpd.setOnClickListener(v -> HaokeUpdateManager.checkManually(this));
        updCard.addView(btnUpd);
    }

    private void addHubCard(LinearLayout root, String title, String subtitle, Class<?> targetActivity) {
        LinearLayout card = createCard(root);
        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        tvTitle.setTypeface(null, Typeface.BOLD);
        card.addView(tvTitle);

        TextView tvSub = new TextView(this);
        tvSub.setText(subtitle);
        tvSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tvSub.setTextColor(resolveAttrColor(android.R.attr.textColorSecondary, 0xFF666666));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(4);
        tvSub.setLayoutParams(lp);
        card.addView(tvSub);

        card.setClickable(true);
        card.setFocusable(true);
        HaokeMotionHelper.attachPressScale(card, 0.975f);
        card.setOnClickListener(v -> startActivity(new Intent(this, targetActivity)));
    }
}
