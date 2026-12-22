/*
 * Haoke Community Edition Extension - Feature 7
 * Receipt Image Auto-Compression (<=1280px JPEG 78%) & Sampled Thumbnail Gallery
 * GNU GPL v3.0
 */
package com.money.manager.ex.haoke;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.LruCache;

import com.money.manager.ex.datalayer.AttachmentRepository;
import com.money.manager.ex.domainmodel.Attachment;
import com.money.manager.ex.domainmodel.RefType;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import timber.log.Timber;

public final class HaokeReceiptCompressor {

    private static final int MAX_DIMENSION = 1280;
    private static final int JPEG_QUALITY = 78;

    private static final LruCache<String, Bitmap> THUMB_CACHE = new LruCache<String, Bitmap>(
            (int) Math.min(16 * 1024, Runtime.getRuntime().maxMemory() / 1024 / 12)
    ) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount() / 1024;
        }
    };

    private HaokeReceiptCompressor() {}

    public static class CompressResult {
        public boolean ok = false;
        public File savedFile;
        public long originalBytes = 0;
        public long compressedBytes = 0;
        public int width = 0;
        public int height = 0;
        public String error = "";
    }

    public static File getReceiptDir(Context context) {
        File ext = context.getExternalFilesDir("haoke_receipts");
        File dir = ext != null ? ext : new File(context.getFilesDir(), "haoke_receipts");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    public static CompressResult compressFromUri(Context context, Uri sourceUri, long linkedTransId, String description) {
        CompressResult res = new CompressResult();
        if (sourceUri == null) {
            res.error = HaokeDataStore.tr(context, "未选择图片。", "No image selected.");
            return res;
        }

        // Measure original size
        try (InputStream is = context.getContentResolver().openInputStream(sourceUri)) {
            if (is == null) {
                res.error = HaokeDataStore.tr(context, "无法读取所选图片。", "Cannot open selected image.");
                return res;
            }
            byte[] buf = new byte[16384];
            long total = 0;
            int n;
            while ((n = is.read(buf)) > 0) total += n;
            res.originalBytes = total;
        } catch (Exception e) {
            res.error = e.getMessage();
            return res;
        }

        // Pass 1: Bounds only (prevents OOM on high-MP phone photos)
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        try (InputStream is = context.getContentResolver().openInputStream(sourceUri)) {
            BitmapFactory.decodeStream(is, null, opts);
        } catch (Exception e) {
            res.error = e.getMessage();
            return res;
        }

        if (opts.outWidth <= 0 || opts.outHeight <= 0) {
            res.error = HaokeDataStore.tr(context, "无法解析图片尺寸。", "Failed to decode image dimensions.");
            return res;
        }

        // Pass 2: Power-of-2 subsampling
        int sample = 1;
        while ((opts.outWidth / (sample * 2)) >= MAX_DIMENSION || (opts.outHeight / (sample * 2)) >= MAX_DIMENSION) {
            sample *= 2;
        }
        BitmapFactory.Options decOpts = new BitmapFactory.Options();
        decOpts.inSampleSize = sample;
        decOpts.inPreferredConfig = Bitmap.Config.RGB_565;

        Bitmap decoded;
        try (InputStream is = context.getContentResolver().openInputStream(sourceUri)) {
            decoded = BitmapFactory.decodeStream(is, null, decOpts);
        } catch (Exception e) {
            res.error = e.getMessage();
            return res;
        }
        if (decoded == null) {
            res.error = HaokeDataStore.tr(context, "图片解码失败。", "Image decode failed.");
            return res;
        }

        Bitmap finalBmp = decoded;
        int w = decoded.getWidth();
        int h = decoded.getHeight();
        if (w > MAX_DIMENSION || h > MAX_DIMENSION) {
            double scale = (double) MAX_DIMENSION / Math.max(w, h);
            int nw = Math.max(1, (int) Math.round(w * scale));
            int nh = Math.max(1, (int) Math.round(h * scale));
            finalBmp = Bitmap.createScaledBitmap(decoded, nw, nh, true);
            if (finalBmp != decoded) decoded.recycle();
        }

        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        String filename = (linkedTransId > 0 ? "Transaction_" + linkedTransId + "_" : "Receipt_") + stamp + ".jpg";
        File outFile = new File(getReceiptDir(context), filename);

        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            finalBmp.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, fos);
            fos.flush();
            res.width = finalBmp.getWidth();
            res.height = finalBmp.getHeight();
            res.savedFile = outFile;
            res.compressedBytes = outFile.length();
            res.ok = true;
        } catch (Exception e) {
            Timber.e(e, "Failed saving compressed receipt");
            res.error = e.getMessage();
            return res;
        } finally {
            finalBmp.recycle();
        }

        // Record into ATTACHMENT_V1 if linked to a transaction
        if (linkedTransId > 0) {
            try {
                AttachmentRepository attRepo = new AttachmentRepository(context);
                Attachment att = new Attachment();
                att.setRefType(RefType.TRANSACTION.getValue());
                att.setRefId(linkedTransId);
                att.setFilename(filename);
                att.contentValues.put(Attachment.DESCRIPTION,
                        (description != null && !description.isEmpty()) ? description : "Receipt " + stamp);
                attRepo.add(att);
            } catch (Exception e) {
                Timber.w(e, "Attachment DB link optional save failed");
            }
        }
        return res;
    }

    public static List<File> listSavedReceipts(Context context) {
        File dir = getReceiptDir(context);
        File[] files = dir.listFiles();
        List<File> list = new ArrayList<>();
        if (files != null) {
            for (File f : files) {
                String n = f.getName().toLowerCase(Locale.ROOT);
                if (f.isFile() && (n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp"))) {
                    list.add(f);
                }
            }
        }
        Collections.sort(list, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return list;
    }

    public static Bitmap loadSampledThumbnail(File file, int reqWidth, int reqHeight) {
        if (file == null || !file.exists()) return null;
        String key = file.getAbsolutePath() + "@" + reqWidth + "x" + reqHeight + "@" + file.lastModified();
        Bitmap cached = THUMB_CACHE.get(key);
        if (cached != null && !cached.isRecycled()) return cached;

        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), opts);

        int sample = 1;
        while ((opts.outWidth / (sample * 2)) >= reqWidth && (opts.outHeight / (sample * 2)) >= reqHeight) {
            sample *= 2;
        }
        BitmapFactory.Options dec = new BitmapFactory.Options();
        dec.inSampleSize = sample;
        dec.inPreferredConfig = Bitmap.Config.RGB_565;
        Bitmap bmp = BitmapFactory.decodeFile(file.getAbsolutePath(), dec);
        if (bmp != null) {
            THUMB_CACHE.put(key, bmp);
        }
        return bmp;
    }
}
