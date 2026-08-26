package com.stellar.infra;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.security.SecureRandom;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link AesTextCipher} 单测：注入固定密钥做加解密往返、密文格式与历史明文兼容。
 */
class AesTextCipherTest {

    private static SecretKey randomKey() {
        byte[] raw = new byte[32];
        new SecureRandom().nextBytes(raw);
        return new SecretKeySpec(raw, "AES");
    }

    @AfterEach
    void clearKey() {
        AesTextCipher.seedKeyForTest(null);
    }

    @Test
    void 加解密往返() {
        AesTextCipher.seedKeyForTest(randomKey());
        String plain = "qdrant-api-key-123!@#中文";
        String stored = AesTextCipher.encrypt(plain);
        assertTrue(stored.startsWith("enc:"));
        assertNotEquals(plain, stored);
        assertEquals(plain, AesTextCipher.decrypt(stored));
    }

    @Test
    void 同明文两次加密密文不同_随机IV() {
        AesTextCipher.seedKeyForTest(randomKey());
        assertNotEquals(AesTextCipher.encrypt("x"), AesTextCipher.encrypt("x"));
    }

    @Test
    void 非enc前缀原样返回_历史明文兼容() {
        assertEquals("raw-key", AesTextCipher.decrypt("raw-key"));
        assertEquals("", AesTextCipher.decrypt(""));
    }

    @Test
    void 主密钥未配置时加密报错而非明文落库() {
        AesTextCipher.seedKeyForTest(null);
        // 测试环境无 STELLAR_AES_KEY 环境变量（CI/本地均未配置），encrypt 应拒绝
        if (!AesTextCipher.available()) {
            assertThrows(IllegalStateException.class, () -> AesTextCipher.encrypt("secret"));
        }
    }

    @Test
    void 密钥不一致时解密报错() {
        AesTextCipher.seedKeyForTest(randomKey());
        String stored = AesTextCipher.encrypt("secret");
        AesTextCipher.seedKeyForTest(randomKey());
        assertThrows(IllegalStateException.class, () -> AesTextCipher.decrypt(stored));
        assertDoesNotThrow(() -> AesTextCipher.seedKeyForTest(null));
    }
}
