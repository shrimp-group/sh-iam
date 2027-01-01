package com.wkclz.iam.portal.helper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;

/**
 * TOTP 核心算法工具 — RFC 6238 (HMAC-SHA1) 校验、密钥生成与 otpauth URI 构建。
 * 纯静态无状态：verify/verifyStep 对非法输入一律返回失败值，不抛异常。
 *
 * @author shrimp
 */
public final class TotpHelper {

    /** 时间步长（秒） */
    private static final int STEP_SECONDS = 30;
    /** 验证码位数 */
    private static final int DIGITS = 6;
    /** 密钥字节数 */
    private static final int SECRET_BYTES = 20;
    /** 校验窗口（±1 步长，容忍时钟漂移） */
    private static final int WINDOW = 1;
    /** RFC 4648 标准 Base32 字母表（无填充） */
    private static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final String HMAC_ALGO = "HmacSHA1";

    private TotpHelper() {
    }

    /**
     * 生成随机 TOTP 密钥：20 字节 SecureRandom，Base32 无填充编码，输出 32 字符
     */
    public static String generateSecret() {
        byte[] bytes = new byte[SECRET_BYTES];
        new SecureRandom().nextBytes(bytes);
        return base32Encode(bytes);
    }

    /**
     * 构建 otpauth://totp URI（Google Authenticator 兼容格式）
     */
    public static String buildOtpauthUri(String issuer, String account, String secret) {
        String encIssuer = URLEncoder.encode(issuer, StandardCharsets.UTF_8);
        String encAccount = URLEncoder.encode(account, StandardCharsets.UTF_8);
        return "otpauth://totp/" + encIssuer + ":" + encAccount
            + "?secret=" + secret + "&issuer=" + encIssuer
            + "&algorithm=SHA1&digits=" + DIGITS + "&period=" + STEP_SECONDS;
    }

    /**
     * 生成指定时间的 6 位 TOTP 码（测试与联调用；密钥非法抛 IllegalArgumentException）
     */
    public static String generateCode(String secret, long currentTimeMillis) {
        if (secret == null || secret.isEmpty()) {
            throw new IllegalArgumentException("secret is blank");
        }
        byte[] key = base32Decode(secret);
        long step = currentTimeMillis / 1000L / STEP_SECONDS;
        return totp(key, step);
    }

    /**
     * 以当前系统时间校验验证码：命中窗口内任一时间步即通过
     */
    public static boolean verify(String code, String secret) {
        return verifyStep(code, secret, System.currentTimeMillis()) >= 0;
    }

    /**
     * 校验验证码，返回命中的时间步（供上层防重放记录），未命中或非法输入返回 -1
     */
    public static long verifyStep(String code, String secret, long currentTimeMillis) {
        // code 格式校验：非 null、6 位纯数字
        if (code == null || code.length() != DIGITS) {
            return -1;
        }
        for (int i = 0; i < DIGITS; i++) {
            char c = code.charAt(i);
            if (c < '0' || c > '9') {
                return -1;
            }
        }
        // secret 校验与 Base32 解码
        if (secret == null || secret.isEmpty()) {
            return -1;
        }
        byte[] key;
        try {
            key = base32Decode(secret);
        } catch (IllegalArgumentException e) {
            return -1;
        }
        if (key.length == 0) {
            return -1;
        }
        // step-1 ~ step+1 三个时间步内逐一比对
        long step = currentTimeMillis / 1000L / STEP_SECONDS;
        for (long candidate = step - WINDOW; candidate <= step + WINDOW; candidate++) {
            if (candidate < 0) {
                continue;
            }
            if (totp(key, candidate).equals(code)) {
                return candidate;
            }
        }
        return -1;
    }

    /**
     * 计算指定时间步的 6 位 TOTP 码：8 字节大端 counter → HMAC-SHA1 → 动态截断 → %10^6
     */
    private static String totp(byte[] key, long step) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGO);
            mac.init(new SecretKeySpec(key, HMAC_ALGO));
            byte[] counter = new byte[8];
            for (int i = 7; i >= 0; i--) {
                counter[i] = (byte) step;
                step >>>= 8;
            }
            byte[] hmac = mac.doFinal(counter);
            int offset = hmac[hmac.length - 1] & 0x0F;
            int binary = (hmac[offset] & 0x7F) << 24
                | (hmac[offset + 1] & 0xFF) << 16
                | (hmac[offset + 2] & 0xFF) << 8
                | (hmac[offset + 3] & 0xFF);
            return String.format("%06d", binary % 1_000_000L);
        } catch (GeneralSecurityException e) {
            // 标准算法 + 非空密钥不会触发；返回不可能匹配的空串兜底
            return "";
        }
    }

    /**
     * Base32 编码（RFC 4648 标准字母表，无填充）
     */
    static String base32Encode(byte[] data) {
        StringBuilder sb = new StringBuilder((data.length * 8 + 4) / 5);
        int buffer = 0;
        int bitsLeft = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xFF);
            bitsLeft += 8;
            while (bitsLeft >= 5) {
                sb.append(BASE32_ALPHABET.charAt((buffer >> (bitsLeft - 5)) & 0x1F));
                bitsLeft -= 5;
            }
        }
        if (bitsLeft > 0) {
            sb.append(BASE32_ALPHABET.charAt((buffer << (5 - bitsLeft)) & 0x1F));
        }
        return sb.toString();
    }

    /**
     * Base32 解码（RFC 4648 标准字母表，无填充），字母表外字符抛 IllegalArgumentException
     */
    static byte[] base32Decode(String text) {
        byte[] out = new byte[text.length() * 5 / 8];
        int buffer = 0;
        int bitsLeft = 0;
        int index = 0;
        for (int i = 0; i < text.length(); i++) {
            int val = BASE32_ALPHABET.indexOf(text.charAt(i));
            if (val < 0) {
                throw new IllegalArgumentException("invalid base32 char: " + text.charAt(i));
            }
            buffer = (buffer << 5) | val;
            bitsLeft += 5;
            if (bitsLeft >= 8) {
                out[index++] = (byte) (buffer >> (bitsLeft - 8) & 0xFF);
                bitsLeft -= 8;
            }
        }
        return out;
    }
}
