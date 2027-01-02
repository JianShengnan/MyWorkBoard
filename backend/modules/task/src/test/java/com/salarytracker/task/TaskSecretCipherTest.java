package com.salarytracker.task;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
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

    @Test
    void encryptsWithPrimaryKeyAndDecryptsLegacyJwtEncryptedCiphertext() {
        String oldKey = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        String newKey = "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210";
        TaskSecretCipher legacy = new TaskSecretCipher(oldKey, false);
        String oldCiphertext = legacy.encrypt("ntfy-secret-token");

        TaskSecretCipher rotated = new TaskSecretCipher(newKey, oldKey, true);
        assertEquals("ntfy-secret-token", rotated.decrypt(oldCiphertext));

        String newCiphertext = rotated.encrypt("bark-device-key");
        assertEquals("bark-device-key", rotated.decrypt(newCiphertext));
        assertThrows(IllegalStateException.class, () -> legacy.decrypt(newCiphertext));
    }

    @Test
    void rejectsPlaceholderSecretInStrictMode() {
        assertThrows(IllegalStateException.class,
                () -> new TaskSecretCipher("salary-tracker-dev-secret-key-change-me", true));
        assertThrows(IllegalStateException.class,
                () -> new TaskSecretCipher("short-key", true));
    }
}
