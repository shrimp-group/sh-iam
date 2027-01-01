package com.wkclz.iam.portal.helper;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TotpHelper 单元测试 — RFC 6238 向量、窗口容错、输入校验、密钥生成与 otpauth URI。
 *
 * @author shrimp
 */
class TotpHelperTest {

    /** RFC 6238 测试密钥：Base32("12345678901234567890") */
    private static final String SECRET = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";

    // ========== RFC 6238 Appendix B (SHA1) 官方向量（8 位值末 6 位） ==========

    @ParameterizedTest(name = "[{index}] T={0}s -> step={1}, code={2}")
    @CsvSource({
        "59, 1, 287082",
        "1111111109, 37037036, 081804",
        "1111111111, 37037037, 050471",
        "1234567890, 41152263, 005924",
        "2000000000, 66666666, 279037",
        "20000000000, 666666666, 353130"
    })
    void rfc6238Vectors(long timeSeconds, long expectedStep, String expectedCode) {
        assertEquals(expectedStep, TotpHelper.verifyStep(expectedCode, SECRET, timeSeconds * 1000));
    }

    // ========== 窗口容错：±1 步长（90 秒）内可命中 ==========

    @Test
    void windowTolerance() {
        // T=59 的码命中步长 1：在步长 2（89s）内仍验证通过且返回命中步长 1
        assertEquals(1, TotpHelper.verifyStep("287082", SECRET, 89_000));
        // 在步长 3（119s）超出 ±1 窗口，验证失败
        assertEquals(-1, TotpHelper.verifyStep("287082", SECRET, 119_000));
    }

    // ========== 错误码拒绝 ==========

    @Test
    void wrongCodeRejected() {
        // 与向量码相邻的错误码不命中步长 0/1/2 任一窗口
        assertEquals(-1, TotpHelper.verifyStep("287083", SECRET, 59_000));
        // 同码异密钥（末位字符翻转）不命中
        assertEquals(-1, TotpHelper.verifyStep("287082", "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJRQ", 59_000));
    }

    // ========== 非法输入：一律返回 -1 不抛异常 ==========

    @ParameterizedTest(name = "[{index}] code=«{0}»")
    @ValueSource(strings = {"", "12345", "1234567", "abc123"})
    void invalidCodeReturnsMinusOne(String code) {
        assertEquals(-1, TotpHelper.verifyStep(code, SECRET, 59_000));
    }

    @Test
    void nullCodeAndIllegalSecretReturnMinusOne() {
        assertEquals(-1, TotpHelper.verifyStep(null, SECRET, 59_000));
        assertEquals(-1, TotpHelper.verifyStep("287082", null, 59_000));
        assertEquals(-1, TotpHelper.verifyStep("287082", "", 59_000));
        // 密钥含 Base32 字母表外字符
        assertEquals(-1, TotpHelper.verifyStep("287082", "含非法字符!@#", 59_000));
    }

    // ========== 密钥生成 ==========

    @Test
    void generateSecretFormat() {
        String secret = TotpHelper.generateSecret();
        assertEquals(32, secret.length());
        assertTrue(secret.matches("[A-Z2-7]+"), "仅含 RFC 4648 Base32 字母表字符");
    }

    @Test
    void generateSecretRandomAndDecodable() {
        String s1 = TotpHelper.generateSecret();
        String s2 = TotpHelper.generateSecret();
        assertNotEquals(s1, s2);
        // Base32 解码后为 20 字节密钥，且编解码回环一致
        assertEquals(20, TotpHelper.base32Decode(s1).length);
        assertEquals(s1, TotpHelper.base32Encode(TotpHelper.base32Decode(s1)));
    }

    @Test
    void base32DecodeKnownVector() {
        assertEquals("12345678901234567890",
            new String(TotpHelper.base32Decode(SECRET), StandardCharsets.US_ASCII));
    }

    // ========== otpauth URI ==========

    @Test
    void buildOtpauthUri() {
        String uri = TotpHelper.buildOtpauthUri("Shrimp IAM", "user@shrimp.com", SECRET);
        assertTrue(uri.startsWith("otpauth://totp/"));
        assertTrue(uri.contains("secret=" + SECRET));
        assertTrue(uri.contains("algorithm=SHA1&digits=6&period=30"));
        assertTrue(uri.contains("issuer=Shrimp+IAM"));
        // label 段：encode(issuer):encode(account)
        assertTrue(uri.contains("Shrimp+IAM:user%40shrimp.com"));
    }
}
