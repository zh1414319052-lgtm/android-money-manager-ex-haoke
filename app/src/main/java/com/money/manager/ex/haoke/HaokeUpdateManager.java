/*
 * Haoke Community Edition - Signed Client Updates v2 (Android)
 * Zero private keys, zero telemetry, zero automatic download/install.
 * Verifies Ed25519 envelope, identity, time bounds, URLs & monotonic rollback checkpoint.
 * GNU GPL v3.0
 */
package com.money.manager.ex.haoke;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

import timber.log.Timber;

public final class HaokeUpdateManager {

    public static final String SOFTWARE_ID = "9bd01770af47c65b";
    public static final String PLATFORM = "Android";
    public static final String CHANNEL = "stable";
    public static final String PINNED_KEY_ID = "haoke-updates-000ef7a45a5a58d5";
    public static final String PINNED_PUBLIC_KEY_BASE64 = "+8cSV1C+t+6GipgPi3a2zjZ4T3W/Z+tZDKzzO4tQXOY=";
    public static final String EXPECTED_RELEASE_CERT_SHA256 =
            "2634cbd6f8e2b791b666fef1cde457f95662387ea292320c69f9a56dfc33dc01";

    public static final long DAY_MS = 86_400_000L;
    public static final long AUTOMATIC_INTERVAL_MS = 60_000L;
    public static final long CLOCK_SKEW_MS = 300_000L;
    public static final int MAX_ENVELOPE_BYTES = 65_536;
    public static final int MAX_PAYLOAD_BYTES = 32_768;
    public static final int TIMEOUT_MS = 12_000;

    private static final String PREF_NAME = "haoke_signed_updates_v2";
    private static final Pattern ID_PATTERN = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9_-]{0,79}$");
    private static final Pattern APP_ID_PATTERN = Pattern.compile("^[a-z][a-z0-9_]*(?:\\.[a-z][a-z0-9_]*)+$");
    private static final Pattern HEX64_PATTERN = Pattern.compile("^[a-f0-9]{64}$");
    private static final Pattern ISO_UTC_MS_PATTERN = Pattern.compile("^\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\d\\.\\d{3}Z$");
    private static final Pattern BASE64_STD_PATTERN = Pattern.compile("^(?:[A-Za-z0-9+/]{4})*(?:[A-Za-z0-9+/]{2}==|[A-Za-z0-9+/]{3}=)?$");
    private static final Pattern ANDROID_API_PATTERN = Pattern.compile("^\\d{1,3}$");
    private static final Set<String> ALLOWED_ANDROID_ARCHS = new HashSet<>(
            Arrays.asList("arm64-v8a", "armeabi-v7a", "x86", "x86_64"));

    private static final AtomicInteger GENERATION = new AtomicInteger(0);
    private static volatile boolean sInFlight = false;

    private HaokeUpdateManager() {}

    public static final class UpdateException extends Exception {
        public final String code;

        public UpdateException(String code) {
            super(code);
            this.code = code;
        }
    }

    public static final class ClientConfig {
        public final String softwareId;
        public final String applicationId;
        public final String channel;
        public final String certificateSha256;
        public final Map<String, String> publicKeys;

        public ClientConfig(String softwareId, String applicationId, String channel,
                            String certificateSha256, Map<String, String> publicKeys) {
            this.softwareId = softwareId;
            this.applicationId = applicationId;
            this.channel = channel;
            this.certificateSha256 = certificateSha256;
            this.publicKeys = publicKeys;
        }
    }

    public static final class DeviceInfo {
        public final int versionCode;
        public final int sdkInt;
        public final List<String> abis;

        public DeviceInfo(int versionCode, int sdkInt, List<String> abis) {
            this.versionCode = versionCode;
            this.sdkInt = sdkInt;
            this.abis = abis;
        }
    }

    public static final class Checkpoint {
        public final long revision;
        public final String digest;
        public final int maxVersionCode;

        public Checkpoint(long revision, String digest, int maxVersionCode) {
            this.revision = revision;
            this.digest = digest;
            this.maxVersionCode = maxVersionCode;
        }
    }

    public static final class ReleaseInfo {
        public final String releaseId;
        public final int versionCode;
        public final String versionName;
        public final String notesZh;
        public final String notesEn;
        public final String pageUrl;
        public final String actionUrl;
        public final String sha256;
        public final long sizeBytes;
        public final long expiresAtMs;

        public ReleaseInfo(String releaseId, int versionCode, String versionName,
                           String notesZh, String notesEn, String pageUrl, String actionUrl,
                           String sha256, long sizeBytes, long expiresAtMs) {
            this.releaseId = releaseId;
            this.versionCode = versionCode;
            this.versionName = versionName;
            this.notesZh = notesZh;
            this.notesEn = notesEn;
            this.pageUrl = pageUrl;
            this.actionUrl = actionUrl;
            this.sha256 = sha256;
            this.sizeBytes = sizeBytes;
            this.expiresAtMs = expiresAtMs;
        }
    }

    public static final class VerificationResult {
        public final String availability; // none, withdrawn, current, incompatible, available
        public final Checkpoint checkpoint;
        public final ReleaseInfo release;

        public VerificationResult(String availability, Checkpoint checkpoint, ReleaseInfo release) {
            this.availability = availability;
            this.checkpoint = checkpoint;
            this.release = release;
        }
    }

    public static String buildFeedUrl(ClientConfig config) {
        try {
            String encApp = URLEncoder.encode(config.applicationId, "UTF-8").replace("+", "%20");
            return "https://haoke.org/api/client-updates/v2/" + PLATFORM + "/" + encApp + "/" + config.channel;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public static String buildExpectedPageUrl(ClientConfig config, String releaseId) {
        return "https://haoke.org/software/" + urlSeg(config.softwareId)
                + "/releases/v2/" + PLATFORM + "/" + urlSeg(config.channel) + "/" + urlSeg(releaseId);
    }

    public static String buildExpectedActionUrl(ClientConfig config, String releaseId) {
        return "https://haoke.org/api/client-updates/v2/releases/" + urlSeg(config.softwareId)
                + "/" + PLATFORM + "/" + urlSeg(config.channel) + "/" + urlSeg(releaseId) + "/download";
    }

    private static String urlSeg(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
        } catch (Exception e) {
            return s;
        }
    }

    private static void require(boolean cond, String code) throws UpdateException {
        if (!cond) throw new UpdateException(code);
    }

    private static void requireExactKeys(JsonObject obj, String... expected) throws UpdateException {
        require(obj != null, "INVALID_FIELDS");
        Set<String> actual = obj.keySet();
        if (actual.size() != expected.length) throw new UpdateException("INVALID_FIELDS");
        for (String k : expected) {
            if (!actual.contains(k)) throw new UpdateException("INVALID_FIELDS");
        }
    }

    private static boolean isPlainText(String s, int maxLen) {
        if (s == null || s.length() > maxLen) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c <= 0x08) || c == 0x0B || c == 0x0C || (c >= 0x0E && c <= 0x1F) || c == 0x7F || c == '<' || c == '>') {
                return false;
            }
        }
        return true;
    }

    private static byte[] decodeStrictBase64(String b64, int exactLen, int maxLen) throws UpdateException {
        require(b64 != null && BASE64_STD_PATTERN.matcher(b64).matches(), "INVALID_BASE64");
        int maxEncoded = ((maxLen + 2) / 3) * 4;
        require(b64.length() <= maxEncoded, "INVALID_BASE64");
        byte[] raw;
        try {
            raw = Base64.getDecoder().decode(b64);
        } catch (IllegalArgumentException e) {
            throw new UpdateException("INVALID_BASE64");
        }
        String reencoded = Base64.getEncoder().encodeToString(raw);
        require(reencoded.equals(b64) && raw.length <= maxLen && (exactLen <= 0 || raw.length == exactLen), "INVALID_BASE64");
        return raw;
    }

    private static long parseStrictIsoUtc(String ts) throws UpdateException {
        require(ts != null && ISO_UTC_MS_PATTERN.matcher(ts).matches(), "INVALID_TIME");
        try {
            Instant inst = Instant.parse(ts);
            long ms = inst.toEpochMilli();
            // Verify strict calendar round-trip
            String canonicalIso = Instant.ofEpochMilli(ms).toString();
            // Instant.toString omits .000 when millis == 0, so normalize both
            if (!canonicalIso.equals(ts) && !(canonicalIso.endsWith("Z") && canonicalIso.replace("Z", ".000Z").equals(ts))) {
                throw new UpdateException("INVALID_TIME");
            }
            return ms;
        } catch (UpdateException ue) {
            throw ue;
        } catch (Exception e) {
            throw new UpdateException("INVALID_TIME");
        }
    }

    private static String getStringField(JsonObject obj, String key) throws UpdateException {
        JsonElement el = obj.get(key);
        require(el != null && el.isJsonPrimitive() && el.getAsJsonPrimitive().isString(), "INVALID_PAYLOAD");
        return el.getAsString();
    }

    private static long getLongField(JsonObject obj, String key) throws UpdateException {
        JsonElement el = obj.get(key);
        require(el != null && el.isJsonPrimitive() && el.getAsJsonPrimitive().isNumber(), "INVALID_PAYLOAD");
        double d = el.getAsDouble();
        long v = el.getAsLong();
        require(d == (double) v, "INVALID_PAYLOAD");
        return v;
    }

    public static String canonicalJson(JsonElement el) {
        if (el == null || el.isJsonNull()) return "null";
        if (el.isJsonPrimitive()) {
            return HaokeDataStore.GSON.toJson(el);
        }
        if (el.isJsonArray()) {
            JsonArray arr = el.getAsJsonArray();
            StringBuilder sb = new StringBuilder("[");
            for (int i = 0; i < arr.size(); i++) {
                if (i > 0) sb.append(',');
                sb.append(canonicalJson(arr.get(i)));
            }
            return sb.append(']').toString();
        }
        JsonObject obj = el.getAsJsonObject();
        TreeMap<String, JsonElement> sorted = new TreeMap<>();
        for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
            sorted.put(e.getKey(), e.getValue());
        }
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, JsonElement> e : sorted.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append(HaokeDataStore.GSON.toJson(e.getKey())).append(':').append(canonicalJson(e.getValue()));
        }
        return sb.append('}').toString();
    }

    private static String sha256Hex(byte[] data) throws UpdateException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] dig = md.digest(data);
            StringBuilder sb = new StringBuilder(64);
            for (byte b : dig) {
                sb.append(String.format(Locale.US, "%02x", b & 0xFF));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new UpdateException("CRYPTO_UNAVAILABLE");
        }
    }

    public static VerificationResult verifyEnvelope(
            String envelopeText,
            ClientConfig config,
            DeviceInfo device,
            Checkpoint checkpoint,
            long nowMs) throws UpdateException {

        require(config != null && device != null, "INVALID_CONFIGURATION");
        require(ID_PATTERN.matcher(config.softwareId).matches()
                && APP_ID_PATTERN.matcher(config.applicationId).matches()
                && ("stable".equals(config.channel) || "qa".equals(config.channel))
                && HEX64_PATTERN.matcher(config.certificateSha256).matches(), "INVALID_CONFIGURATION");
        require(config.publicKeys != null && !config.publicKeys.isEmpty(), "MISSING_PIN");
        require(envelopeText != null && envelopeText.getBytes(StandardCharsets.UTF_8).length <= MAX_ENVELOPE_BYTES, "INVALID_ENVELOPE");

        JsonObject envelope;
        try {
            JsonElement parsed = JsonParser.parseString(envelopeText);
            require(parsed.isJsonObject(), "INVALID_ENVELOPE");
            envelope = parsed.getAsJsonObject();
        } catch (UpdateException ue) {
            throw ue;
        } catch (Exception e) {
            throw new UpdateException("INVALID_ENVELOPE");
        }

        requireExactKeys(envelope, "algorithm", "keyId", "payload", "signature");
        String algorithm = getStringField(envelope, "algorithm");
        String keyId = getStringField(envelope, "keyId");
        String payloadB64 = getStringField(envelope, "payload");
        String sigB64 = getStringField(envelope, "signature");

        require("Ed25519".equals(algorithm) && config.publicKeys.containsKey(keyId), "UNTRUSTED_KEY");
        byte[] pubKey = decodeStrictBase64(config.publicKeys.get(keyId), 32, 32);
        byte[] payloadBytes = decodeStrictBase64(payloadB64, 0, MAX_PAYLOAD_BYTES);
        byte[] signatureBytes = decodeStrictBase64(sigB64, 64, 64);

        boolean sigOk = HaokeEd25519Verifier.verify(pubKey, payloadBytes, signatureBytes);
        require(sigOk, "INVALID_SIGNATURE");

        // Decode UTF-8 strictly AFTER verifying the exact signed byte sequence
        String payloadStr;
        try {
            CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            payloadStr = decoder.decode(ByteBuffer.wrap(payloadBytes)).toString();
        } catch (CharacterCodingException e) {
            throw new UpdateException("INVALID_PAYLOAD");
        }

        JsonObject payload;
        try {
            JsonElement pe = JsonParser.parseString(payloadStr);
            require(pe.isJsonObject(), "INVALID_PAYLOAD");
            payload = pe.getAsJsonObject();
        } catch (UpdateException ue) {
            throw ue;
        } catch (Exception e) {
            throw new UpdateException("INVALID_PAYLOAD");
        }

        requireExactKeys(payload, "schemaVersion", "platform", "softwareId", "applicationId",
                "channel", "identity", "revision", "issuedAt", "expiresAt", "status", "release");

        require(getLongField(payload, "schemaVersion") == 2L, "UNKNOWN_SCHEMA");
        require(PLATFORM.equals(getStringField(payload, "platform"))
                && config.softwareId.equals(getStringField(payload, "softwareId"))
                && config.applicationId.equals(getStringField(payload, "applicationId"))
                && config.channel.equals(getStringField(payload, "channel")), "IDENTITY_MISMATCH");

        JsonElement idEl = payload.get("identity");
        require(idEl != null && idEl.isJsonObject(), "INVALID_IDENTITY");
        JsonObject idObj = idEl.getAsJsonObject();
        requireExactKeys(idObj, "kind", "certificateSha256");
        require("android".equals(getStringField(idObj, "kind")), "INVALID_IDENTITY");
        String idCert = getStringField(idObj, "certificateSha256");
        require(HEX64_PATTERN.matcher(idCert).matches(), "INVALID_IDENTITY");
        require(config.certificateSha256.equals(idCert), "IDENTITY_MISMATCH");

        long revision = getLongField(payload, "revision");
        String status = getStringField(payload, "status");
        require(revision >= 0 && ("none".equals(status) || "published".equals(status) || "withdrawn".equals(status)), "INVALID_STATE");

        long issuedMs = parseStrictIsoUtc(getStringField(payload, "issuedAt"));
        long expiresMs = parseStrictIsoUtc(getStringField(payload, "expiresAt"));
        require(issuedMs <= nowMs + CLOCK_SKEW_MS
                && expiresMs > nowMs
                && expiresMs > issuedMs
                && (expiresMs - issuedMs) <= 2L * DAY_MS, "EXPIRED_OR_FUTURE");

        String availability;
        ReleaseInfo releaseInfo = null;
        int releaseVersionCode = 0;

        JsonElement relEl = payload.get("release");
        if (!"published".equals(status)) {
            require(relEl != null && relEl.isJsonNull(), "INVALID_STATE");
            if ("none".equals(status)) require(revision == 0L, "INVALID_STATE");
            else require(revision > 0L, "INVALID_STATE");
            availability = status;
        } else {
            require(revision > 0L && relEl != null && relEl.isJsonObject(), "INVALID_STATE");
            JsonObject rel = relEl.getAsJsonObject();
            requireExactKeys(rel, "releaseId", "softwareId", "versionCode", "versionName",
                    "publishedAt", "notes", "pageUrl", "artifact");

            String releaseId = getStringField(rel, "releaseId");
            String relSwId = getStringField(rel, "softwareId");
            long vCodeL = getLongField(rel, "versionCode");
            String versionName = getStringField(rel, "versionName");
            require(ID_PATTERN.matcher(releaseId).matches()
                    && config.softwareId.equals(relSwId)
                    && vCodeL >= 1L && vCodeL <= Integer.MAX_VALUE
                    && isPlainText(versionName, 80) && !versionName.trim().isEmpty(), "INVALID_RELEASE");
            releaseVersionCode = (int) vCodeL;

            long publishedMs = parseStrictIsoUtc(getStringField(rel, "publishedAt"));
            require(publishedMs <= issuedMs + CLOCK_SKEW_MS, "INVALID_TIME");

            JsonElement notesEl = rel.get("notes");
            require(notesEl != null && notesEl.isJsonObject(), "INVALID_NOTES");
            JsonObject notesObj = notesEl.getAsJsonObject();
            requireExactKeys(notesObj, "zh", "en");
            String notesZh = getStringField(notesObj, "zh");
            String notesEn = getStringField(notesObj, "en");
            require(isPlainText(notesZh, 4000) && isPlainText(notesEn, 4000), "INVALID_NOTES");

            JsonElement artEl = rel.get("artifact");
            require(artEl != null && artEl.isJsonObject(), "INVALID_ARTIFACT");
            JsonObject art = artEl.getAsJsonObject();
            requireExactKeys(art, "distribution", "sha256", "sizeBytes", "minOS", "architectures", "actionUrl");

            String pageUrl = getStringField(rel, "pageUrl");
            String actionUrl = getStringField(art, "actionUrl");
            require(pageUrl.equals(buildExpectedPageUrl(config, releaseId))
                    && actionUrl.equals(buildExpectedActionUrl(config, releaseId)), "UNTRUSTED_URL");

            String dist = getStringField(art, "distribution");
            require("direct".equals(dist), "DISTRIBUTION_MISMATCH");

            String sha256 = getStringField(art, "sha256");
            long sizeBytes = getLongField(art, "sizeBytes");
            require(HEX64_PATTERN.matcher(sha256).matches() && sizeBytes >= 1L, "INVALID_ARTIFACT");

            String minOsStr = getStringField(art, "minOS");
            require(ANDROID_API_PATTERN.matcher(minOsStr).matches(), "INVALID_OS_VERSION");
            int minApi = Integer.parseInt(minOsStr);

            JsonElement archEl = art.get("architectures");
            require(archEl != null && archEl.isJsonArray(), "INVALID_ARCHITECTURE");
            JsonArray archArr = archEl.getAsJsonArray();
            require(archArr.size() > 0, "INVALID_ARCHITECTURE");
            Set<String> seenArch = new HashSet<>();
            boolean abiMatch = false;
            for (JsonElement a : archArr) {
                require(a.isJsonPrimitive() && a.getAsJsonPrimitive().isString(), "INVALID_ARCHITECTURE");
                String arch = a.getAsString();
                require(ALLOWED_ANDROID_ARCHS.contains(arch) && seenArch.add(arch), "INVALID_ARCHITECTURE");
                if (device.abis != null && device.abis.contains(arch)) {
                    abiMatch = true;
                }
            }

            if (releaseVersionCode <= device.versionCode) {
                availability = "current";
            } else if (!abiMatch || device.sdkInt < minApi) {
                availability = "incompatible";
            } else {
                availability = "available";
            }

            releaseInfo = new ReleaseInfo(releaseId, releaseVersionCode, versionName,
                    notesZh, notesEn, pageUrl, actionUrl, sha256, sizeBytes, expiresMs);
        }

        // Compute business digest excluding issuedAt / expiresAt so hourly renewal passes
        JsonObject business = payload.deepCopy();
        business.remove("issuedAt");
        business.remove("expiresAt");
        String digest = sha256Hex(canonicalJson(business).getBytes(StandardCharsets.UTF_8));

        if (checkpoint != null) {
            require(checkpoint.revision >= 0 && HEX64_PATTERN.matcher(checkpoint.digest).matches()
                    && checkpoint.maxVersionCode >= 0, "INVALID_CHECKPOINT");
            require(revision >= checkpoint.revision, "REVISION_ROLLBACK");
            require(revision != checkpoint.revision || digest.equals(checkpoint.digest), "REVISION_CONTENT_CHANGED");
            if (releaseVersionCode > 0) {
                require(releaseVersionCode >= checkpoint.maxVersionCode, "VERSION_ROLLBACK");
            }
        }
        int nextMaxV = Math.max(checkpoint != null ? checkpoint.maxVersionCode : 0, releaseVersionCode);
        Checkpoint nextCp = new Checkpoint(revision, digest, nextMaxV);
        return new VerificationResult(availability, nextCp, releaseInfo);
    }

    // ===== Live Android Runtime Integration =====

    public static void cancelForegroundChecks() {
        GENERATION.incrementAndGet();
    }

    public static void checkQuietlyInForeground(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        runCheck(activity, false);
    }

    public static void checkManually(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        Toast.makeText(activity,
                HaokeDataStore.tr(activity, "正在检查浩科版更新...", "Checking for Haoke updates..."),
                Toast.LENGTH_SHORT).show();
        runCheck(activity, true);
    }

    private static void runCheck(final Activity activity, final boolean manual) {
        if (sInFlight && !manual) return;
        final int gen = GENERATION.get();
        final Context appCtx = activity.getApplicationContext();

        SharedPreferences prefs = appCtx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        long lastCheck = prefs.getLong("lastCheckAt", 0L);
        if (!manual && lastCheck > 0L && (now - lastCheck) >= 0L && (now - lastCheck) < AUTOMATIC_INTERVAL_MS) {
            return;
        }
        prefs.edit().putLong("lastCheckAt", now).apply();
        sInFlight = true;

        HaokeDataStore.IO_EXECUTOR.execute(() -> {
            try {
                ClientConfig config = buildRuntimeConfig(appCtx);
                DeviceInfo device = buildRuntimeDevice(appCtx);
                if (config == null || device == null) {
                    if (manual) showManualToast(activity, HaokeDataStore.tr(appCtx,
                            "当前非正式签名包，暂不检查正式更新通道",
                            "Non-release signature detected; release update channel inactive."));
                    return;
                }

                String envelopeJson = fetchEnvelopeStrict(buildFeedUrl(config));
                if (!manual && gen != GENERATION.get()) return;

                Checkpoint cp = loadCheckpoint(prefs);
                VerificationResult res = verifyEnvelope(envelopeJson, config, device, cp, System.currentTimeMillis());
                saveCheckpoint(prefs, res.checkpoint);

                if (!manual && gen != GENERATION.get()) return;

                if ("available".equals(res.availability) && res.release != null) {
                    if (!manual && isSuppressed(prefs, res.release.versionCode, System.currentTimeMillis())) {
                        return;
                    }
                    HaokeDataStore.MAIN_HANDLER.post(() -> {
                        if (activity.isFinishing() || activity.isDestroyed()) return;
                        if (!manual && gen != GENERATION.get()) return;
                        // Persist promptedVersionCode at synchronous modal presentation boundary
                        prefs.edit()
                                .putInt("promptedVersionCode", res.release.versionCode)
                                .remove("snoozedVersionCode")
                                .putLong("snoozedUntil", 0L)
                                .apply();
                        showUpdateDialog(activity, prefs, res.release);
                    });
                } else if (manual) {
                    String msg;
                    if ("incompatible".equals(res.availability)) {
                        msg = HaokeDataStore.tr(appCtx,
                                "发现新版本，但当前设备系统或架构暂不兼容",
                                "A newer version exists, but is incompatible with this device.");
                    } else {
                        msg = HaokeDataStore.tr(appCtx,
                                "当前已是最新正式版本 (" + getCurrentVersionLabel(appCtx) + ")",
                                "You are already on the latest release (" + getCurrentVersionLabel(appCtx) + ")");
                    }
                    showManualToast(activity, msg);
                }
            } catch (Exception e) {
                Timber.d(e, "Haoke update check ended");
                if (manual) {
                    showManualToast(activity, HaokeDataStore.tr(appCtx,
                            "暂未检测到已发布的线上更新，或网络不可达",
                            "No published update available yet, or network unavailable."));
                }
            } finally {
                sInFlight = false;
            }
        });
    }

    private static void showManualToast(Activity activity, String msg) {
        HaokeDataStore.MAIN_HANDLER.post(() -> {
            if (!activity.isFinishing() && !activity.isDestroyed()) {
                Toast.makeText(activity, msg, Toast.LENGTH_LONG).show();
            }
        });
    }

    private static void showUpdateDialog(Activity activity, SharedPreferences prefs, ReleaseInfo rel) {
        boolean zh = "zh".equals(HaokeDataStore.tr(activity, "zh", "en"));
        String title = zh
                ? "发现新版本 " + rel.versionName
                : "Update Available: " + rel.versionName;
        String notes = zh
                ? (rel.notesZh.isEmpty() ? rel.notesEn : rel.notesZh)
                : (rel.notesEn.isEmpty() ? rel.notesZh : rel.notesEn);
        String body = (notes.isEmpty()
                ? (zh ? "已通过浩科官方 Ed25519 签名校验，可前往浩科工具站获取正式安装包。"
                      : "Verified via official Haoke Ed25519 signature. Visit haoke.org to download.")
                : notes)
                + "\n\n"
                + (zh ? "来源校验：Ed25519 官方签名通过 · 仅由外部浏览器打开下载页"
                      : "Verified: Ed25519 signed · Opens official haoke.org page in browser");

        new AlertDialog.Builder(activity)
                .setTitle(title)
                .setMessage(body)
                .setPositiveButton(zh ? "前往浩科下载" : "Open Haoke Page", (d, w) -> {
                    if (System.currentTimeMillis() < rel.expiresAtMs) {
                        try {
                            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(rel.pageUrl));
                            activity.startActivity(i);
                        } catch (Exception ex) {
                            Toast.makeText(activity, ex.getMessage(), Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNeutralButton(zh ? "稍后提醒" : "Later (24h)", (d, w) ->
                        prefs.edit()
                                .putInt("snoozedVersionCode", rel.versionCode)
                                .putLong("snoozedUntil", System.currentTimeMillis() + DAY_MS)
                                .apply())
                .setNegativeButton(zh ? "忽略此版本" : "Ignore", (d, w) ->
                        prefs.edit()
                                .putInt("ignoredVersionCode", rel.versionCode)
                                .apply())
                .show();
    }

    private static boolean isSuppressed(SharedPreferences prefs, int versionCode, long nowMs) {
        if (prefs.getInt("ignoredVersionCode", -1) == versionCode) return true;
        int snoozedV = prefs.getInt("snoozedVersionCode", -1);
        long snoozedUntil = prefs.getLong("snoozedUntil", 0L);
        if (snoozedV == -1 || snoozedV == versionCode) {
            if (snoozedUntil > nowMs) return true;
            if (snoozedV == versionCode && snoozedUntil > 0L) return false;
        }
        return prefs.getInt("promptedVersionCode", -1) == versionCode;
    }

    private static Checkpoint loadCheckpoint(SharedPreferences prefs) {
        long rev = prefs.getLong("cp_revision", -1L);
        String dig = prefs.getString("cp_digest", null);
        int maxV = prefs.getInt("cp_maxVersionCode", 0);
        if (rev < 0L || dig == null) return null;
        return new Checkpoint(rev, dig, maxV);
    }

    private static void saveCheckpoint(SharedPreferences prefs, Checkpoint cp) {
        if (cp == null) return;
        prefs.edit()
                .putLong("cp_revision", cp.revision)
                .putString("cp_digest", cp.digest)
                .putInt("cp_maxVersionCode", cp.maxVersionCode)
                .apply();
    }

    private static String fetchEnvelopeStrict(String urlStr) throws Exception {
        URL url = new URL(urlStr);
        if (!"https".equals(url.getProtocol()) || !"haoke.org".equals(url.getHost())
                || url.getPort() != -1 || url.getQuery() != null || url.getRef() != null
                || !url.getPath().startsWith("/api/client-updates/v2/")) {
            throw new UpdateException("UNTRUSTED_URL");
        }
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        try {
            conn.setRequestMethod("GET");
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setRequestProperty("Accept", "application/json");
            int code = conn.getResponseCode();
            if (code != 200) throw new UpdateException("HTTP_REJECTED");
            int cl = conn.getContentLength();
            if (cl > MAX_ENVELOPE_BYTES) throw new UpdateException("ENVELOPE_TOO_LARGE");
            try (InputStream is = conn.getInputStream(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
                byte[] buf = new byte[4096];
                int n;
                int total = 0;
                while ((n = is.read(buf)) != -1) {
                    total += n;
                    if (total > MAX_ENVELOPE_BYTES) throw new UpdateException("ENVELOPE_TOO_LARGE");
                    baos.write(buf, 0, n);
                }
                return new String(baos.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            conn.disconnect();
        }
    }

    private static ClientConfig buildRuntimeConfig(Context ctx) {
        String pkg = ctx.getPackageName();
        String certSha = readInstalledSigningCertSha256(ctx);
        if (certSha == null || !HEX64_PATTERN.matcher(certSha).matches()) {
            return null;
        }
        Map<String, String> keys = new HashMap<>();
        keys.put(PINNED_KEY_ID, PINNED_PUBLIC_KEY_BASE64);
        return new ClientConfig(SOFTWARE_ID, pkg, CHANNEL, certSha, Collections.unmodifiableMap(keys));
    }

    private static DeviceInfo buildRuntimeDevice(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            int vCode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                    ? (int) pi.getLongVersionCode()
                    : pi.versionCode;
            List<String> abis = Build.SUPPORTED_ABIS != null
                    ? Arrays.asList(Build.SUPPORTED_ABIS)
                    : Collections.singletonList("arm64-v8a");
            return new DeviceInfo(vCode, Build.VERSION.SDK_INT, abis);
        } catch (Exception e) {
            return null;
        }
    }

    private static String getCurrentVersionLabel(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            return pi.versionName != null ? pi.versionName : "";
        } catch (Exception e) {
            return "";
        }
    }

    @SuppressWarnings("deprecation")
    public static String readInstalledSigningCertSha256(Context ctx) {
        try {
            PackageManager pm = ctx.getPackageManager();
            Signature[] sigs = null;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageInfo pi = pm.getPackageInfo(ctx.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
                if (pi.signingInfo != null) {
                    sigs = pi.signingInfo.hasMultipleSigners()
                            ? pi.signingInfo.getApkContentsSigners()
                            : pi.signingInfo.getSigningCertificateHistory();
                }
            } else {
                PackageInfo pi = pm.getPackageInfo(ctx.getPackageName(), PackageManager.GET_SIGNATURES);
                sigs = pi.signatures;
            }
            if (sigs == null || sigs.length == 0) return null;
            return sha256Hex(sigs[0].toByteArray());
        } catch (Exception e) {
            Timber.w(e, "reading APK signing cert sha256");
            return null;
        }
    }
}
