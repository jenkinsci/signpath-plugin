package io.jenkins.plugins.signpath.testutils;

import org.apache.commons.lang.RandomStringUtils;

import java.util.Random;
import java.util.UUID;

public class Some {
    private static final Random RANDOM = new Random();

    public static String stringNonEmpty() {
        return RandomStringUtils.random(1 + RANDOM.nextInt(100), true, true);
    }

    public static byte[] bytes() {
        byte[] randomBytes = new byte[1 + RANDOM.nextInt(100)];
        RANDOM.nextBytes(randomBytes);
        return randomBytes;
    }

    public static UUID uuid() {
        return UUID.randomUUID();
    }
}
