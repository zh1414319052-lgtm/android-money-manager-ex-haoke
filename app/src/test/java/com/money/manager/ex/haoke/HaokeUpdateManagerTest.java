package com.money.manager.ex.haoke;

import org.junit.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.fail;

/**
 * Verifies HaokeUpdateManager & HaokeEd25519Verifier against official Haoke v2 signed fixtures
 * (from apk-remote-popup/scripts/client-updates/test/fixtures/server-v2.json).
 */
public class HaokeUpdateManagerTest {

    private static final long TEST_NOW = 1791158400000L; // 2026-10-05T00:00:00.000Z
    private static final String TEST_KEY_ID = "haoke-v2-isolated-test";
    private static final String TEST_PUB_KEY = "8K/areUIrRnmHuxk/2IV6E2F714KSsrFl5r71luewbc=";
    private static final String TEST_SW_ID = "v2-muuqbrwg-product";
    private static final String TEST_APP_ID = "org.haoke.v2muuqbrwg";
    private static final String TEST_CERT = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";

    private static final String ANDROID_NONE_ENVELOPE = "{"
            + "\"algorithm\":\"Ed25519\","
            + "\"keyId\":\"haoke-v2-isolated-test\","
            + "\"payload\":\"eyJzY2hlbWFWZXJzaW9uIjoyLCJwbGF0Zm9ybSI6IkFuZHJvaWQiLCJzb2Z0d2FyZUlkIjoidjItbXV1cWJyd2ctcHJvZHVjdCIsImFwcGxpY2F0aW9uSWQiOiJvcmcuaGFva2UudjJtdXVxYnJ3ZyIsImNoYW5uZWwiOiJzdGFibGUiLCJpZGVudGl0eSI6eyJraW5kIjoiYW5kcm9pZCIsImNlcnRpZmljYXRlU2hhMjU2IjoiYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYSJ9LCJyZXZpc2lvbiI6MCwiaXNzdWVkQXQiOiIyMDI2LTEwLTA1VDAwOjAwOjAwLjAwMFoiLCJleHBpcmVzQXQiOiIyMDI2LTEwLTA2VDAwOjAwOjAwLjAwMFoiLCJzdGF0dXMiOiJub25lIiwicmVsZWFzZSI6bnVsbH0=\","
            + "\"signature\":\"xpwkdRUWpwBWHHIij1SeX0RcQruAEQOw/tB9z4b9AnhG8Bj2hD4O86J2fMV3I3L/mVZ/CNZzeTs5vAm+xF52AA==\""
            + "}";

    private static final String ANDROID_PUBLISHED_ENVELOPE = "{"
            + "\"algorithm\":\"Ed25519\","
            + "\"keyId\":\"haoke-v2-isolated-test\","
            + "\"payload\":\"eyJzY2hlbWFWZXJzaW9uIjoyLCJwbGF0Zm9ybSI6IkFuZHJvaWQiLCJzb2Z0d2FyZUlkIjoidjItbXV1cWJyd2ctcHJvZHVjdCIsImFwcGxpY2F0aW9uSWQiOiJvcmcuaGFva2UudjJtdXVxYnJ3ZyIsImNoYW5uZWwiOiJzdGFibGUiLCJpZGVudGl0eSI6eyJraW5kIjoiYW5kcm9pZCIsImNlcnRpZmljYXRlU2hhMjU2IjoiYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYSJ9LCJyZXZpc2lvbiI6MSwiaXNzdWVkQXQiOiIyMDI2LTEwLTA1VDAwOjAwOjAwLjAwMFoiLCJleHBpcmVzQXQiOiIyMDI2LTEwLTA2VDAwOjAwOjAwLjAwMFoiLCJzdGF0dXMiOiJwdWJsaXNoZWQiLCJyZWxlYXNlIjp7InJlbGVhc2VJZCI6InJlbGVhc2UtMSIsInNvZnR3YXJlSWQiOiJ2Mi1tdXVxYnJ3Zy1wcm9kdWN0IiwidmVyc2lvbkNvZGUiOjEwLCJ2ZXJzaW9uTmFtZSI6IjEuMCIsInB1Ymxpc2hlZEF0IjoiMjAyNi0xMC0wNVQwMDowMDowMC4wMDBaIiwibm90ZXMiOnsiemgiOiLpmpTnprvmtYvor5XniYjmnKwiLCJlbiI6Iklzb2xhdGVkIHRlc3QgcmVsZWFzZSJ9LCJwYWdlVXJsIjoiaHR0cHM6Ly9oYW9rZS5vcmcvc29mdHdhcmUvdjItbXV1cWJyd2ctcHJvZHVjdC9yZWxlYXNlcy92Mi9BbmRyb2lkL3N0YWJsZS9yZWxlYXNlLTEiLCJhcnRpZmFjdCI6eyJkaXN0cmlidXRpb24iOiJkaXJlY3QiLCJzaGEyNTYiOiJiYmJiYmJiYmJiYmJiYmJiYmJiYmJiYmJiYmJiYmJiYmJiYmJiYmJiYmJiYmJiYmJiYmJiYmJiYmJiYmJiYmJiIiwic2l6ZUJ5dGVzIjoxMjM0NTYsIm1pbk9TIjoiMjMiLCJhcmNoaXRlY3R1cmVzIjpbImFybTY0LXY4YSJdLCJhY3Rpb25VcmwiOiJodHRwczovL2hhb2tlLm9yZy9hcGkvY2xpZW50LXVwZGF0ZXMvdjIvcmVsZWFzZXMvdjItbXV1cWJyd2ctcHJvZHVjdC9BbmRyb2lkL3N0YWJsZS9yZWxlYXNlLTEvZG93bmxvYWQifX19\","
            + "\"signature\":\"vVmJDWXjbDwGW5hbh1F9/B8NHnDnp3b+V4KvahONou0ulCb5E+jPiXbzAj8+yqsKkNiAMdRD+wBq/OeYuC8HAQ==\""
            + "}";

    private static final String ANDROID_WITHDRAWN_ENVELOPE = "{"
            + "\"algorithm\":\"Ed25519\","
            + "\"keyId\":\"haoke-v2-isolated-test\","
            + "\"payload\":\"eyJzY2hlbWFWZXJzaW9uIjoyLCJwbGF0Zm9ybSI6IkFuZHJvaWQiLCJzb2Z0d2FyZUlkIjoidjItbXV1cWJyd2ctcHJvZHVjdCIsImFwcGxpY2F0aW9uSWQiOiJvcmcuaGFva2UudjJtdXVxYnJ3ZyIsImNoYW5uZWwiOiJzdGFibGUiLCJpZGVudGl0eSI6eyJraW5kIjoiYW5kcm9pZCIsImNlcnRpZmljYXRlU2hhMjU2IjoiYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYWFhYSJ9LCJyZXZpc2lvbiI6MiwiaXNzdWVkQXQiOiIyMDI2LTEwLTA1VDAwOjAwOjAwLjAwMFoiLCJleHBpcmVzQXQiOiIyMDI2LTEwLTA2VDAwOjAwOjAwLjAwMFoiLCJzdGF0dXMiOiJ3aXRoZHJhd24iLCJyZWxlYXNlIjpudWxsfQ==\","
            + "\"signature\":\"G6oI3UXXdFllIK+Q2OiaAM/BJjsnvIm7MR48cxzEl+K6LYmIgXXv201+Mxh6wEsB779WrXrf/iJQI+SJ24msAA==\""
            + "}";

    private HaokeUpdateManager.ClientConfig makeConfig(String appId, String cert) {
        Map<String, String> keys = new HashMap<>();
        keys.put(TEST_KEY_ID, TEST_PUB_KEY);
        return new HaokeUpdateManager.ClientConfig(TEST_SW_ID, appId, "stable", cert, keys);
    }

    @Test
    public void testValidNonePublishedWithdrawnLifecycle() throws Exception {
        HaokeUpdateManager.ClientConfig cfg = makeConfig(TEST_APP_ID, TEST_CERT);
        HaokeUpdateManager.DeviceInfo dev = new HaokeUpdateManager.DeviceInfo(
                5, 35, Collections.singletonList("arm64-v8a"));

        HaokeUpdateManager.VerificationResult r0 = HaokeUpdateManager.verifyEnvelope(
                ANDROID_NONE_ENVELOPE, cfg, dev, null, TEST_NOW);
        assertEquals("none", r0.availability);
        assertNull(r0.release);
        assertEquals(0L, r0.checkpoint.revision);

        HaokeUpdateManager.VerificationResult r1 = HaokeUpdateManager.verifyEnvelope(
                ANDROID_PUBLISHED_ENVELOPE, cfg, dev, r0.checkpoint, TEST_NOW);
        assertEquals("available", r1.availability);
        assertNotNull(r1.release);
        assertEquals(10, r1.release.versionCode);
        assertEquals("1.0", r1.release.versionName);
        assertEquals("隔离测试版本", r1.release.notesZh);
        assertEquals(1L, r1.checkpoint.revision);

        HaokeUpdateManager.VerificationResult r2 = HaokeUpdateManager.verifyEnvelope(
                ANDROID_WITHDRAWN_ENVELOPE, cfg, dev, r1.checkpoint, TEST_NOW);
        assertEquals("withdrawn", r2.availability);
        assertNull(r2.release);
        assertEquals(2L, r2.checkpoint.revision);

        // Rollback from revision 2 back to revision 1 MUST be rejected
        try {
            HaokeUpdateManager.verifyEnvelope(ANDROID_PUBLISHED_ENVELOPE, cfg, dev, r2.checkpoint, TEST_NOW);
            fail("Expected REVISION_ROLLBACK");
        } catch (HaokeUpdateManager.UpdateException ex) {
            assertEquals("REVISION_ROLLBACK", ex.code);
        }
    }

    @Test
    public void testTamperedSignatureRejected() {
        HaokeUpdateManager.ClientConfig cfg = makeConfig(TEST_APP_ID, TEST_CERT);
        HaokeUpdateManager.DeviceInfo dev = new HaokeUpdateManager.DeviceInfo(
                5, 35, Collections.singletonList("arm64-v8a"));
        String tampered = ANDROID_PUBLISHED_ENVELOPE.replace("vVmJDWX", "vVmJDWY");
        try {
            HaokeUpdateManager.verifyEnvelope(tampered, cfg, dev, null, TEST_NOW);
            fail("Expected INVALID_SIGNATURE");
        } catch (HaokeUpdateManager.UpdateException ex) {
            assertEquals("INVALID_SIGNATURE", ex.code);
        }
    }

    @Test
    public void testWrongCertOrPackageRejected() {
        HaokeUpdateManager.DeviceInfo dev = new HaokeUpdateManager.DeviceInfo(
                5, 35, Collections.singletonList("arm64-v8a"));
        try {
            HaokeUpdateManager.verifyEnvelope(ANDROID_PUBLISHED_ENVELOPE,
                    makeConfig(TEST_APP_ID, "cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc"),
                    dev, null, TEST_NOW);
            fail("Expected IDENTITY_MISMATCH");
        } catch (HaokeUpdateManager.UpdateException ex) {
            assertEquals("IDENTITY_MISMATCH", ex.code);
        }

        try {
            HaokeUpdateManager.verifyEnvelope(ANDROID_PUBLISHED_ENVELOPE,
                    makeConfig("org.haoke.other", TEST_CERT),
                    dev, null, TEST_NOW);
            fail("Expected IDENTITY_MISMATCH");
        } catch (HaokeUpdateManager.UpdateException ex) {
            assertEquals("IDENTITY_MISMATCH", ex.code);
        }
    }

    @Test
    public void testExpiredEnvelopeRejected() {
        HaokeUpdateManager.ClientConfig cfg = makeConfig(TEST_APP_ID, TEST_CERT);
        HaokeUpdateManager.DeviceInfo dev = new HaokeUpdateManager.DeviceInfo(
                5, 35, Collections.singletonList("arm64-v8a"));
        try {
            HaokeUpdateManager.verifyEnvelope(ANDROID_PUBLISHED_ENVELOPE, cfg, dev, null,
                    TEST_NOW + 2L * HaokeUpdateManager.DAY_MS);
            fail("Expected EXPIRED_OR_FUTURE");
        } catch (HaokeUpdateManager.UpdateException ex) {
            assertEquals("EXPIRED_OR_FUTURE", ex.code);
        }
    }

    @Test
    public void testCurrentAndIncompatibleAvailability() throws Exception {
        HaokeUpdateManager.ClientConfig cfg = makeConfig(TEST_APP_ID, TEST_CERT);
        HaokeUpdateManager.DeviceInfo currentDev = new HaokeUpdateManager.DeviceInfo(
                10, 35, Collections.singletonList("arm64-v8a"));
        assertEquals("current", HaokeUpdateManager.verifyEnvelope(
                ANDROID_PUBLISHED_ENVELOPE, cfg, currentDev, null, TEST_NOW).availability);

        HaokeUpdateManager.DeviceInfo oldApiDev = new HaokeUpdateManager.DeviceInfo(
                5, 21, Collections.singletonList("arm64-v8a"));
        assertEquals("incompatible", HaokeUpdateManager.verifyEnvelope(
                ANDROID_PUBLISHED_ENVELOPE, cfg, oldApiDev, null, TEST_NOW).availability);
    }
}
