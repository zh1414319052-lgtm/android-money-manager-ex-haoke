/*
 * Haoke Community Edition Extension - Feature 7
 * Receipt Image Auto-Compression & Sampled Thumbnail Gallery Activity
 * GNU GPL v3.0
 */
package com.money.manager.ex.haoke;

import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import com.money.manager.ex.Constants;

import java.io.File;
import java.util.List;
import java.util.Locale;

public class HaokeReceiptGalleryActivity extends HaokeToolBaseActivity {

    private TextView infoText;
    private LinearLayout galleryContainer;

    private final ActivityResultLauncher<String> pickImageLauncher = registerForActivityResult(
            new ActivityResultContracts.GetContent(),
            uri -> {
                if (uri != null) {
                    runAsync(() -> {
                        HaokeReceiptCompressor.CompressResult cr =
                                HaokeReceiptCompressor.compressFromUri(this, uri, Constants.NOT_SET, "");
                        runUi(() -> {
                            if (cr.ok) {
                                toast(String.format(Locale.US,
                                        HaokeDataStore.tr(this, "已无损感压缩保存：%s -> %s (%dx%d)",
                                                "Compressed & saved: %s -> %s (%dx%d)"),
                                        HaokeDataStore.formatFileSize(cr.originalBytes),
                                        HaokeDataStore.formatFileSize(cr.compressedBytes),
                                        cr.width, cr.height));
                                refreshGallery();
                            } else {
                                toast(cr.error);
                            }
                        });
                    });
                }
            }
    );

    @Override
    protected String getToolTitle() {
        return HaokeDataStore.tr(this, "小票/凭证智能压缩与图库", "Receipt Compression & Gallery");
    }

    @Override
    protected void onBuildContent(LinearLayout root) {
        LinearLayout topCard = createCard(root);
        infoText = addBodyText(topCard, "", 13, true);
        Button addBtn = createStyledButton(HaokeDataStore.tr(this, "导入并自动压缩小票图片", "Import & Compress Receipt"), true);
        addBtn.setOnClickListener(v -> pickImageLauncher.launch("image/*"));
        topCard.addView(addBtn);

        galleryContainer = new LinearLayout(this);
        galleryContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(galleryContainer);

        refreshGallery();
    }

    private void refreshGallery() {
        runAsync(() -> {
            List<File> files = HaokeReceiptCompressor.listSavedReceipts(this);
            long totalBytes = 0;
            for (File f : files) totalBytes += f.length();
            long finalTotal = totalBytes;
            runUi(() -> {
                infoText.setText(String.format(Locale.US,
                        HaokeDataStore.tr(this,
                                "已保存 %d 张压缩小票（共占用 %s）。所有图片自动限制最长边 ≤1280px JPEG 78%，按需采样渲染防止内存溢出。",
                                "%d compressed receipts (%s total). Auto-scaled <=1280px JPEG 78% with sampled thumbnails."),
                        files.size(), HaokeDataStore.formatFileSize(finalTotal)));
                renderGallery(files);
            });
        });
    }

    private void renderGallery(List<File> files) {
        galleryContainer.removeAllViews();
        if (files.isEmpty()) {
            addBodyText(galleryContainer, HaokeDataStore.tr(this, "暂无已保存的小票图片。", "No receipts saved yet."), 13, true);
            return;
        }
        int thumbW = dp(100);
        int thumbH = dp(100);
        for (File file : files) {
            LinearLayout card = createCard(galleryContainer);
            LinearLayout row = createHorizontalRow(card);

            ImageView iv = new ImageView(this);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(thumbW, thumbH);
            ilp.rightMargin = dp(12);
            iv.setLayoutParams(ilp);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            row.addView(iv);

            runAsync(() -> {
                Bitmap bmp = HaokeReceiptCompressor.loadSampledThumbnail(file, thumbW, thumbH);
                if (bmp != null) runUi(() -> iv.setImageBitmap(bmp));
            });

            LinearLayout metaCol = new LinearLayout(this);
            metaCol.setOrientation(LinearLayout.VERTICAL);
            metaCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            addSectionTitle(metaCol, file.getName());
            addBodyText(metaCol, HaokeDataStore.formatFileSize(file.length()), 12, true);

            LinearLayout btns = createHorizontalRow(metaCol);
            Button viewBtn = createStyledButton(HaokeDataStore.tr(this, "查看大图", "Preview"), false);
            Button delBtn = createStyledButton(HaokeDataStore.tr(this, "删除", "Delete"), false);
            viewBtn.setOnClickListener(v -> showFullPreview(file));
            delBtn.setOnClickListener(v -> runAsync(() -> {
                file.delete();
                refreshGallery();
            }));
            btns.addView(viewBtn);
            btns.addView(delBtn);
            row.addView(metaCol);
        }
    }

    private void showFullPreview(File file) {
        runAsync(() -> {
            Bitmap bmp = HaokeReceiptCompressor.loadSampledThumbnail(file, 1080, 1440);
            runUi(() -> {
                if (bmp == null) return;
                ImageView iv = new ImageView(this);
                iv.setAdjustViewBounds(true);
                iv.setImageBitmap(bmp);
                new AlertDialog.Builder(this)
                        .setTitle(file.getName())
                        .setView(iv)
                        .setPositiveButton(android.R.string.ok, null)
                        .show();
            });
        });
    }
}
