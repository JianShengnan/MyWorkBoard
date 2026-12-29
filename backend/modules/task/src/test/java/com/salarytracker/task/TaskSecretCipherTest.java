package com.salarytracker.task;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TaskSecretCipherTest {
    private final TaskSecretCipher cipher = new TaskSecretCipher("unit-test-secret-key");

    @Test
    void encryptsAndDecryptsRoundTripWithUniqueIv() {
        String plain = "secret-feed-token-1234567890";
        String first = cipher.encrypt(plain);
        String second = cipher.encrypt(plain);

        assertTrue(cipher.isEncrypted(first));
        assertNotEquals(plain, first);
        assertNotEquals(first, second, "每次加密应使用随机 IV");
        assertEquals(plain, cipher.decrypt(first));
        assertEquals(plain, cipher.decrypt(second));
        assertEquals(first, cipher.encrypt(first), "已加密密文不应重复加密");
    }

    @Test
    void passesThroughLegacyPlaintextOnDecrypt() {
        String legacy = "legacy-plain-token";
        assertFalse(cipher.isEncrypted(legacy));
        assertEquals(legacy, cipher.decrypt(legacy));
    }
}
