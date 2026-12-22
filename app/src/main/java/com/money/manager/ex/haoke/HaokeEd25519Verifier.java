/*
 * Haoke Community Edition - RFC 8032 Ed25519 Signature Verifier (Zero Dependencies)
 * Works identically on Android API 26-36 and standard JVM unit tests.
 * GNU GPL v3.0
 */
package com.money.manager.ex.haoke;

import java.math.BigInteger;
import java.security.MessageDigest;

public final class HaokeEd25519Verifier {

    private static final BigInteger P = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19));
    private static final BigInteger L = BigInteger.ONE.shiftLeft(252)
            .add(new BigInteger("27742317777372353535851937790883648493"));
    private static final BigInteger TWO = BigInteger.valueOf(2);
    private static final BigInteger D = BigInteger.valueOf(-121665)
            .multiply(BigInteger.valueOf(121666).modInverse(P)).mod(P);
    private static final BigInteger TWO_D = D.multiply(TWO).mod(P);
    private static final BigInteger I = TWO.modPow(P.subtract(BigInteger.ONE).divide(BigInteger.valueOf(4)), P);
    private static final BigInteger P_MINUS_5_DIV_8 = P.subtract(BigInteger.valueOf(5)).divide(BigInteger.valueOf(8));

    private static final Point IDENTITY = new Point(BigInteger.ZERO, BigInteger.ONE, BigInteger.ONE, BigInteger.ZERO);
    private static final Point BASE_POINT = buildBasePoint();

    private HaokeEd25519Verifier() {}

    private static final class Point {
        final BigInteger x, y, z, t;

        Point(BigInteger x, BigInteger y, BigInteger z, BigInteger t) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.t = t;
        }
    }

    private static Point buildBasePoint() {
        BigInteger by = BigInteger.valueOf(4).multiply(BigInteger.valueOf(5).modInverse(P)).mod(P);
        BigInteger bx = recoverX(by, false);
        if (bx == null) {
            throw new IllegalStateException("Invalid Ed25519 base point");
        }
        return new Point(bx, by, BigInteger.ONE, bx.multiply(by).mod(P));
    }

    private static BigInteger recoverX(BigInteger y, boolean sign) {
        if (y.compareTo(P) >= 0) return null;
        BigInteger y2 = y.multiply(y).mod(P);
        BigInteger u = y2.subtract(BigInteger.ONE).mod(P);
        BigInteger v = D.multiply(y2).add(BigInteger.ONE).mod(P);
        BigInteger v3 = v.multiply(v).mod(P).multiply(v).mod(P);
        BigInteger v7 = v3.multiply(v3).mod(P).multiply(v).mod(P);
        BigInteger x = u.multiply(v3).mod(P).multiply(u.multiply(v7).mod(P).modPow(P_MINUS_5_DIV_8, P)).mod(P);
        BigInteger check = v.multiply(x).mod(P).multiply(x).mod(P);
        if (!check.equals(u)) {
            if (check.equals(P.subtract(u).mod(P))) {
                x = x.multiply(I).mod(P);
            } else {
                return null;
            }
        }
        if (x.signum() == 0 && sign) {
            return null;
        }
        boolean isOdd = x.testBit(0);
        if (isOdd != sign) {
            x = P.subtract(x).mod(P);
        }
        return x;
    }

    private static BigInteger fromLittleEndian(byte[] bytes, int offset, int length) {
        byte[] be = new byte[length];
        for (int i = 0; i < length; i++) {
            be[length - 1 - i] = bytes[offset + i];
        }
        return new BigInteger(1, be);
    }

    private static Point decodePoint(byte[] enc, int offset) {
        byte[] copy = new byte[32];
        System.arraycopy(enc, offset, copy, 0, 32);
        boolean sign = (copy[31] & 0x80) != 0;
        copy[31] &= 0x7F;
        BigInteger y = fromLittleEndian(copy, 0, 32);
        BigInteger x = recoverX(y, sign);
        if (x == null) return null;
        return new Point(x, y, BigInteger.ONE, x.multiply(y).mod(P));
    }

    private static Point add(Point p1, Point p2) {
        BigInteger a = p1.y.subtract(p1.x).multiply(p2.y.subtract(p2.x)).mod(P);
        BigInteger b = p1.y.add(p1.x).multiply(p2.y.add(p2.x)).mod(P);
        BigInteger c = p1.t.multiply(TWO_D).mod(P).multiply(p2.t).mod(P);
        BigInteger d = p1.z.multiply(TWO).mod(P).multiply(p2.z).mod(P);
        BigInteger e = b.subtract(a).mod(P);
        BigInteger f = d.subtract(c).mod(P);
        BigInteger g = d.add(c).mod(P);
        BigInteger h = b.add(a).mod(P);
        return new Point(
                e.multiply(f).mod(P),
                g.multiply(h).mod(P),
                f.multiply(g).mod(P),
                e.multiply(h).mod(P)
        );
    }

    private static Point scalarMul(BigInteger k, Point p) {
        Point result = IDENTITY;
        Point addend = p;
        int bits = k.bitLength();
        for (int i = 0; i < bits; i++) {
            if (k.testBit(i)) {
                result = add(result, addend);
            }
            addend = add(addend, addend);
        }
        return result;
    }

    private static Point mul8(Point p) {
        Point p2 = add(p, p);
        Point p4 = add(p2, p2);
        return add(p4, p4);
    }

    private static boolean equalPoints(Point a, Point b) {
        BigInteger x1z2 = a.x.multiply(b.z).mod(P);
        BigInteger x2z1 = b.x.multiply(a.z).mod(P);
        if (!x1z2.equals(x2z1)) return false;
        BigInteger y1z2 = a.y.multiply(b.z).mod(P);
        BigInteger y2z1 = b.y.multiply(a.z).mod(P);
        return y1z2.equals(y2z1);
    }

    public static boolean verify(byte[] publicKey32, byte[] message, byte[] signature64) {
        if (publicKey32 == null || publicKey32.length != 32
                || message == null
                || signature64 == null || signature64.length != 64) {
            return false;
        }
        try {
            BigInteger s = fromLittleEndian(signature64, 32, 32);
            if (s.compareTo(L) >= 0) {
                return false;
            }
            Point aPoint = decodePoint(publicKey32, 0);
            Point rPoint = decodePoint(signature64, 0);
            if (aPoint == null || rPoint == null) {
                return false;
            }

            MessageDigest sha512 = MessageDigest.getInstance("SHA-512");
            sha512.update(signature64, 0, 32);
            sha512.update(publicKey32, 0, 32);
            sha512.update(message);
            byte[] hDigest = sha512.digest();
            BigInteger k = fromLittleEndian(hDigest, 0, hDigest.length).mod(L);

            Point lhs = mul8(scalarMul(s, BASE_POINT));
            Point rhs = mul8(add(rPoint, scalarMul(k, aPoint)));
            return equalPoints(lhs, rhs);
        } catch (Exception e) {
            return false;
        }
    }
}
