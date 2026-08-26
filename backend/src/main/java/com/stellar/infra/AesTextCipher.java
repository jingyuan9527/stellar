package com.stellar.infra;

import org.springframework.util.StringUtils;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 文本对称加密工具（AES-256-GCM）：外部向量库 API key 等落库敏感配置的加解密。
 * <p>主密钥来自环境变量 {@code STELLAR_AES_KEY}（推荐 Base64 的 32 字节随机密钥；
 * 也兼容任意口令字符串，内部 SHA-256 派生）。未配置时 {@link #available()} 为 false，
 * 调用方应拒绝涉及密文的功能而不是明文落库。
 */
public final class AesTextCipher {

    private static final String ENV_KEY = "STELLAR_AES_KEY";
    private static final String PREFIX = "enc:";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private static volatile SecretKey cachedKey;
    private static final SecureRandom RANDOM = new SecureRandom();

    private AesTextCipher() {
    }

    /** 主密钥是否已配置（未配置时 encrypt/decrypt 抛错，调用方先探测避免半途失败）。 */
    public static boolean available() {
        return StringUtils.hasText(System.getenv(ENV_KEY));
    }

    /** 加密为 "enc:Base64(iv+ct)" 格式；主密钥未配置抛 IllegalStateException。 */
    public static String encrypt(String plain) {
        try {
            byte[] iv = new byte[IV_BYTES];
            RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key(), new GCMParameterSpec(TAG_BITS, iv));
            byte[] ct = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(ct, 0, out, iv.length, ct.length);
            return PREFIX + Base64.getEncoder().encodeToString(out);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("AES 加密失败", e);
        }
    }

    /** 解密 "enc:Base64(iv+ct)" 格式文本；非 enc: 前缀原样返回（历史明文兼容）。 */
    public static String decrypt(String stored) {
        if (!StringUtils.hasText(stored) || !stored.startsWith(PREFIX)) {
            return stored;
        }
        try {
            byte[] all = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(),
                    new GCMParameterSpec(TAG_BITS, all, 0, IV_BYTES));
            byte[] plain = cipher.doFinal(all, IV_BYTES, all.length - IV_BYTES);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("AES 解密失败（检查 STELLAR_AES_KEY 是否与加密时一致）", e);
        }
    }

    private static SecretKey key() {
        SecretKey k = cachedKey;
        if (k != null) {
            return k;
        }
        String env = System.getenv(ENV_KEY);
        if (!StringUtils.hasText(env)) {
            throw new IllegalStateException(
                    "环境变量 STELLAR_AES_KEY 未配置，无法加解密敏感配置（生成方式见 docs/guide/env-secrets.md）");
        }
        synchronized (AesTextCipher.class) {
            if (cachedKey == null) {
                cachedKey = deriveKey(env.trim());
            }
            return cachedKey;
        }
    }

    /** 仅供测试注入固定密钥（生产路径密钥只来自环境变量，勿在业务代码调用）。 */
    public static void seedKeyForTest(SecretKey key) {
        synchronized (AesTextCipher.class) {
            cachedKey = key;
        }
    }

    /** Base64 的 32 字节直接作密钥；否则按口令字符串 SHA-256 派生。 */
    private static SecretKeySpec deriveKey(String input) {
        try {
            byte[] raw = Base64.getDecoder().decode(input);
            if (raw.length != 32) {
                throw new IllegalArgumentException("Base64 密钥长度须为 32 字节");
            }
            return new SecretKeySpec(raw, "AES");
        } catch (IllegalArgumentException notBase64) {
            try {
                byte[] digest = MessageDigest.getInstance("SHA-256")
                        .digest(input.getBytes(StandardCharsets.UTF_8));
                return new SecretKeySpec(digest, "AES");
            } catch (Exception e) {
                throw new IllegalStateException("主密钥派生失败", e);
            }
        }
    }
}
