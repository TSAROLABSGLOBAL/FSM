package com.wfm.integrated.common.util;

import java.security.SecureRandom;

/** Generates 24-character hex entity IDs used across the API. */
public final class IdGenerator {

    private static final SecureRandom RANDOM = new SecureRandom();

    private IdGenerator() {}

    public static String newId() {
        byte[] bytes = new byte[12];
        RANDOM.nextBytes(bytes);
        StringBuilder sb = new StringBuilder(24);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b & 0xff));
        }
        return sb.toString();
    }

    public static boolean isValidId(String id) {
        return id != null && id.matches("[a-fA-F0-9]{24}");
    }
}
