package com.smartportal.security;

import com.smartportal.common.BusinessException;
import com.smartportal.common.ErrorCode;
import com.smartportal.config.PortalProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 敏感配置（如模型 API Key）的加密存储：AES-256-GCM。
 * 密文格式 enc:v1:base64(iv[12] + ciphertext)；不带前缀的值视为历史明文，原样返回。
 */
@Slf4j
@Component
public class ApiCipher {

    private static final String PREFIX = "enc:v1:";
    private static final int IV_LEN = 12;
    private static final int TAG_BITS = 128;

    private final SecretKey key;
    private final SecureRandom random = new SecureRandom();
    private final boolean defaultKey;

    public ApiCipher(PortalProperties props) {
        String secret = props.getCryptoKey();
        this.defaultKey = secret == null || secret.isBlank();
        // 未单独配置时派生自 JWT 密钥，保证开发环境零配置可用
        if (defaultKey) {
            secret = props.getJwt().getSecret();
        }
        try {
            byte[] raw = MessageDigest.getInstance("SHA-256")
                    .digest(("portal-crypto:" + secret).getBytes(StandardCharsets.UTF_8));
            this.key = new SecretKeySpec(raw, "AES");
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("初始化加密器失败", e);
        }
        if (defaultKey) {
            log.warn("未配置 PORTAL_CRYPTO_KEY，敏感信息使用开发默认密钥加密，生产环境必须通过环境变量覆盖");
        }
    }

    public boolean isEncrypted(String value) {
        return value != null && value.startsWith(PREFIX);
    }

    public String encrypt(String plain) {
        if (plain == null || plain.isEmpty()) {
            return plain;
        }
        if (isEncrypted(plain)) {
            return plain;
        }
        try {
            byte[] iv = new byte[IV_LEN];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] enc = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return PREFIX + Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + enc.length).put(iv).put(enc).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("加密失败", e);
        }
    }

    /** 解密；非密文格式的历史明文原样返回 */
    public String decrypt(String stored) {
        if (!isEncrypted(stored)) {
            return stored;
        }
        try {
            byte[] all = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, all, 0, IV_LEN));
            return new String(cipher.doFinal(all, IV_LEN, all.length - IV_LEN), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException | GeneralSecurityException e) {
            throw new BusinessException(ErrorCode.MODEL_CALL_FAILED, "密钥无法解密（PORTAL_CRYPTO_KEY 可能已变更），请重新填写 API Key");
        }
    }
}
