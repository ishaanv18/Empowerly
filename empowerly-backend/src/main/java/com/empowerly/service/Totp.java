package com.empowerly.service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;

/** The codes authenticator apps show (RFC 6238): six digits that change every 30 seconds. Needs no paid service. */
public final class Totp {

    private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final int STEP = 30;

    private Totp() {
    }

    public static String at(byte[] secret, long step) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secret, "HmacSHA1"));
            byte[] hash = mac.doFinal(ByteBuffer.allocate(8).putLong(step).array());
            int offset = hash[hash.length - 1] & 0xf;
            int number = ByteBuffer.wrap(hash, offset, 4).getInt() & 0x7fffffff;
            return String.format("%06d", number % 1_000_000);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static long step(Instant when) {
        return Math.floorDiv(when.getEpochSecond(), STEP);
    }

    /**
     * The time step a code belongs to, or -1. Allows one step either way for a phone clock that is slightly off,
     * and nothing up to {@code lastUsed}, so a code someone saw being typed can't be used again.
     */
    public static long match(byte[] secret, String code, Instant now, long lastUsed) {
        long current = step(now);
        for (long step = current - 1; step <= current + 1; step++) {
            if (step > lastUsed && MessageDigest.isEqual(at(secret, step).getBytes(), code.getBytes())) {
                return step;
            }
        }
        return -1;
    }

    public static String base32(byte[] bytes) {
        StringBuilder out = new StringBuilder();
        int held = 0;
        int bits = 0;
        for (byte b : bytes) {
            held = (held << 8) | (b & 0xff);
            bits += 8;
            while (bits >= 5) {
                out.append(BASE32.charAt((held >> (bits - 5)) & 31));
                bits -= 5;
            }
            held &= (1 << bits) - 1;
        }
        if (bits > 0) {
            out.append(BASE32.charAt((held << (5 - bits)) & 31));
        }
        return out.toString();
    }
}
