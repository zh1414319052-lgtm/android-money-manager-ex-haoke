/*
 * Haoke Community Edition Extension - Feature 2
 * Zero-Cloud LAN Direct Sync Client (UDP Discovery + PIN-Protected HTTP)
 * GNU GPL v3.0
 */
package com.money.manager.ex.haoke;

import android.content.Context;
import android.net.Uri;
import android.text.TextUtils;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.annotations.SerializedName;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import timber.log.Timber;

public final class HaokeLanSyncClient {

    public static final int DEFAULT_HTTP_PORT = 40830;
    public static final int DISCOVERY_UDP_PORT = 40829;

    private HaokeLanSyncClient() {}

    public static class DiscoveredHost {
        @SerializedName("service")  public String service = "";
        @SerializedName("host")     public String host = "";
        @SerializedName("port")     public int port = DEFAULT_HTTP_PORT;
        @SerializedName("db")       public String db = "";
        @SerializedName("hostname") public String hostname = "";
    }

    public static class PairParams {
        public String host = "";
        public int port = DEFAULT_HTTP_PORT;
        public String pin = "";
        public String db = "";
        public boolean valid = false;
    }

    public static class RemoteDbInfo {
        public boolean ok = false;
        public String dbName = "";
        public long sizeBytes = 0;
        public String sha256 = "";
        public long trxCount = 0;
        public boolean encrypted = false;
        public String error = "";
    }

    public static class SyncResult {
        public boolean ok = false;
        public String message = "";
        public int mergedCount = 0;
        public int skippedCount = 0;
    }

    public static boolean isPrivateLanHost(String host) {
        if (TextUtils.isEmpty(host)) return false;
        String h = host.trim();
        if ("localhost".equalsIgnoreCase(h) || h.startsWith("127.")) return true;
        if (h.startsWith("192.168.") || h.startsWith("10.") || h.startsWith("169.254.")) return true;
        if (h.startsWith("172.")) {
            String[] parts = h.split("\\.");
            if (parts.length == 4) {
                try {
                    int b = Integer.parseInt(parts[1]);
                    return b >= 16 && b <= 31;
                } catch (NumberFormatException ignored) {}
            }
        }
        return false;
    }

    public static PairParams parsePairUri(String raw) {
        PairParams p = new PairParams();
        if (TextUtils.isEmpty(raw)) return p;
        try {
            Uri uri = Uri.parse(raw.trim());
            if (!"mmex-haoke-sync".equalsIgnoreCase(uri.getScheme())) return p;
            String host = uri.getQueryParameter("host");
            String portStr = uri.getQueryParameter("port");
            String pin = uri.getQueryParameter("pin");
            String db = uri.getQueryParameter("db");
            if (!TextUtils.isEmpty(host)) {
                p.host = host.trim();
                p.port = !TextUtils.isEmpty(portStr) ? Integer.parseInt(portStr.trim()) : DEFAULT_HTTP_PORT;
                p.pin = pin != null ? pin.trim() : "";
                p.db = db != null ? db : "";
                p.valid = isPrivateLanHost(p.host) && p.port > 0 && p.port < 65536;
            }
        } catch (Exception e) {
            Timber.w(e, "Failed parsing pair URI");
        }
        return p;
    }

    public static List<DiscoveredHost> discoverDesktops(int timeoutMs) {
        Map<String, DiscoveredHost> found = new LinkedHashMap<>();
        DatagramSocket sock = null;
        try {
            sock = new DatagramSocket();
            sock.setBroadcast(true);
            sock.setSoTimeout(350);

            byte[] probe = "HAOKE_MMEX_DISCOVER".getBytes(StandardCharsets.UTF_8);
            DatagramPacket out = new DatagramPacket(
                    probe, probe.length, InetAddress.getByName("255.255.255.255"), DISCOVERY_UDP_PORT);
            sock.send(out);

            long deadline = System.currentTimeMillis() + Math.max(800, timeoutMs);
            byte[] buf = new byte[2048];
            while (System.currentTimeMillis() < deadline) {
                try {
                    DatagramPacket in = new DatagramPacket(buf, buf.length);
                    sock.receive(in);
                    String json = new String(in.getData(), 0, in.getLength(), StandardCharsets.UTF_8);
                    DiscoveredHost h = HaokeDataStore.GSON.fromJson(json, DiscoveredHost.class);
                    if (h != null && "haoke-mmex-sync".equals(h.service) && isPrivateLanHost(h.host)) {
                        found.put(h.host + ":" + h.port, h);
                    }
                } catch (SocketTimeoutException ignored) {
                    // Continue until deadline
                }
            }
        } catch (Exception e) {
            Timber.w(e, "UDP LAN discovery error");
        } finally {
            if (sock != null) sock.close();
        }
        return new ArrayList<>(found.values());
    }

    public static RemoteDbInfo fetchDesktopInfo(Context context, String host, int port, String pin) {
        RemoteDbInfo info = new RemoteDbInfo();
        if (!isPrivateLanHost(host)) {
            info.error = HaokeDataStore.tr(context, "安全限制：仅允许连接局域网私网 IP 地址。",
                    "Security check: only private LAN IP addresses are allowed.");
            return info;
        }
        HttpURLConnection conn = null;
        try {
            URL url = new URL("http://" + host.trim() + ":" + port + "/api/info");
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(10000);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("X-Haoke-Pin", pin != null ? pin.trim() : "");

            int code = conn.getResponseCode();
            InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            String body = readStreamUtf8(is);
            JsonObject obj = JsonParser.parseString(body).getAsJsonObject();
            if (code == 200 && obj.has("ok") && obj.get("ok").getAsBoolean()) {
                info.ok = true;
                info.dbName = obj.has("dbName") ? obj.get("dbName").getAsString() : "";
                info.sizeBytes = obj.has("sizeBytes") ? obj.get("sizeBytes").getAsLong() : 0L;
                info.sha256 = obj.has("sha256") ? obj.get("sha256").getAsString() : "";
                info.trxCount = obj.has("trxCount") ? obj.get("trxCount").getAsLong() : 0L;
                info.encrypted = obj.has("encrypted") && obj.get("encrypted").getAsBoolean();
            } else {
                info.error = obj.has("error") ? obj.get("error").getAsString() : ("HTTP " + code);
            }
        } catch (Exception e) {
            info.error = e.getMessage();
        } finally {
            if (conn != null) conn.disconnect();
        }
        return info;
    }

    public static SyncResult pullFromDesktop(Context context, String host, int port, String pin) {
        SyncResult res = new SyncResult();
        if (!isPrivateLanHost(host)) {
            res.message = HaokeDataStore.tr(context, "安全限制：仅允许连接局域网私网 IP。",
                    "Security check: only private LAN IPs allowed.");
            return res;
        }

        File tmpFile = new File(context.getCacheDir(), "haoke_lan_pull_" + System.currentTimeMillis() + ".mmb");
        HttpURLConnection conn = null;
        try {
            URL url = new URL("http://" + host.trim() + ":" + port + "/api/download");
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(30000);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("X-Haoke-Pin", pin != null ? pin.trim() : "");

            int code = conn.getResponseCode();
            if (code != 200) {
                String errBody = readStreamUtf8(conn.getErrorStream());
                res.message = extractErrorMessage(errBody, "HTTP " + code);
                return res;
            }

            String expectedSha = conn.getHeaderField("X-Content-SHA256");
            try (InputStream in = new BufferedInputStream(conn.getInputStream());
                 FileOutputStream out = new FileOutputStream(tmpFile)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
                out.flush();
            }

            if (!TextUtils.isEmpty(expectedSha)) {
                String actualSha = HaokeDataStore.sha256File(tmpFile);
                if (!expectedSha.equalsIgnoreCase(actualSha)) {
                    res.message = HaokeDataStore.tr(context, "SHA-256 校验不匹配，已中止替换。",
                            "SHA-256 verification failed; aborted.");
                    return res;
                }
            }

            String[] errOut = new String[1];
            boolean replaced = HaokeSnapshotManager.replaceCurrentDatabaseSafely(
                    context,
                    tmpFile,
                    HaokeDataStore.tr(context, "局域网拉取前自动安全快照", "Auto snapshot before LAN pull"),
                    errOut
            );
            if (!replaced) {
                res.message = !TextUtils.isEmpty(errOut[0]) ? errOut[0] : "Replace failed";
                return res;
            }
            res.ok = true;
            res.message = HaokeDataStore.tr(context,
                    "已从电脑端拉取最新账本（旧账本已自动快照保护）。",
                    "Pulled latest database from desktop (previous DB auto-snapshotted).");
        } catch (Exception e) {
            res.message = e.getMessage();
        } finally {
            if (conn != null) conn.disconnect();
            if (tmpFile.exists()) tmpFile.delete();
        }
        return res;
    }

    public static SyncResult pushToDesktop(Context context, String host, int port, String pin, boolean mergeMode) {
        SyncResult res = new SyncResult();
        if (!isPrivateLanHost(host)) {
            res.message = HaokeDataStore.tr(context, "安全限制：仅允许连接局域网私网 IP。",
                    "Security check: only private LAN IPs allowed.");
            return res;
        }

        File currentDb = HaokeSnapshotManager.getCurrentDbFile(context);
        if (currentDb == null || !currentDb.exists()) {
            res.message = HaokeDataStore.tr(context, "未找到手机端当前账本文件。", "Current mobile database not found.");
            return res;
        }

        File stageFile = new File(context.getCacheDir(), "haoke_lan_push_" + System.currentTimeMillis() + ".mmb");
        HttpURLConnection conn = null;
        try {
            HaokeSnapshotManager.checkpointCurrentDb();
            if (!HaokeSnapshotManager.copyFile(currentDb, stageFile)) {
                res.message = HaokeDataStore.tr(context, "准备上传副本失败。", "Failed staging database copy.");
                return res;
            }

            String sha = HaokeDataStore.sha256File(stageFile);
            String endpoint = mergeMode ? "/api/merge" : "/api/upload";
            URL url = new URL("http://" + host.trim() + ":" + port + endpoint);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(45000);
            conn.setDoOutput(true);
            conn.setRequestMethod("POST");
            conn.setRequestProperty("X-Haoke-Pin", pin != null ? pin.trim() : "");
            conn.setRequestProperty("X-Content-SHA256", sha);
            conn.setRequestProperty("Content-Type", "application/octet-stream");
            conn.setFixedLengthStreamingMode(stageFile.length());

            try (FileInputStream fis = new FileInputStream(stageFile);
                 OutputStream os = conn.getOutputStream()) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = fis.read(buf)) > 0) {
                    os.write(buf, 0, n);
                }
                os.flush();
            }

            int code = conn.getResponseCode();
            InputStream respStream = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            String body = readStreamUtf8(respStream);

            if (code == 200) {
                JsonObject obj = JsonParser.parseString(body).getAsJsonObject();
                res.ok = true;
                if (mergeMode) {
                    res.mergedCount = obj.has("mergedTransactions") ? obj.get("mergedTransactions").getAsInt() : 0;
                    res.skippedCount = obj.has("skippedDuplicates") ? obj.get("skippedDuplicates").getAsInt() : 0;
                    res.message = String.format(
                            HaokeDataStore.tr(context,
                                    "智能增量合并成功！电脑端新增 %d 笔交易，自动跳过重复 %d 笔。",
                                    "Smart merge complete! +%d new transactions on desktop, %d duplicates skipped."),
                            res.mergedCount, res.skippedCount
                    );
                } else {
                    res.message = HaokeDataStore.tr(context,
                            "已将手机端账本完整推送到电脑端（电脑端旧账本已自动快照）。",
                            "Pushed database to desktop (desktop auto-snapshotted previous DB).");
                }
            } else {
                res.message = extractErrorMessage(body, "HTTP " + code);
            }
        } catch (Exception e) {
            res.message = e.getMessage();
        } finally {
            if (conn != null) conn.disconnect();
            if (stageFile.exists()) stageFile.delete();
        }
        return res;
    }

    private static String readStreamUtf8(InputStream is) {
        if (is == null) return "";
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private static String extractErrorMessage(String jsonBody, String fallback) {
        try {
            JsonObject obj = JsonParser.parseString(jsonBody).getAsJsonObject();
            if (obj.has("error")) return obj.get("error").getAsString();
        } catch (Exception ignored) {}
        return fallback;
    }
}
