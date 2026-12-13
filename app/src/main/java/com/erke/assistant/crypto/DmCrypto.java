package com.erke.assistant.crypto;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.PublicKey;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * 到梦空间 App 请求体的加密与签名实现。
 *
 * 链路：
 *   明文 JSON(键排序, 含 timestamp + signToken)
 *     -> AES-CBC/PKCS5(key=随机16位, iv=ReIV) -> base64(每60字符插空格)  => 段0
 *   session_key -> RSA-1024/PKCS#1 v1.5 -> base64                        => 段1
 *   (段0 + "==" + 段1) -> base64(每60字符插空格)                          => d 参数
 *
 *   signToken = MD5( SHA512(紧凑JSON)[1::2][0::2] ).toUpperCase()
 */
public final class DmCrypto {

    private static final String RSA_N_HEX =
            "9eed813259ad13f963176bcab53d04a8d8dd79e85cfa73588dd162cc9b9747d4"
          + "a05d1a8fd11ce7cb38186729bfdd82f6b24141df2b3b021f0d0f9bca4d1120e1"
          + "1554e5fd79dd8373b8025f8bf17a03e463dea876bc4862e8ad19cb38f864ea74"
          + "e4aa53ef15735801dc8fcd3e98e75ef5133d50d8515c5b88d40d3a39b055f6ab";

    private static final BigInteger RSA_N = new BigInteger(RSA_N_HEX, 16);
    private static final BigInteger RSA_E = BigInteger.valueOf(65537);

    public static final byte[] AES_IV_RE = "1628092121312213".getBytes(StandardCharsets.US_ASCII);
    public static final byte[] AES_IV_PL = "9618953120112110".getBytes(StandardCharsets.US_ASCII);

    private static final char[] SESSION_KEY_CHARS =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789".toCharArray();
    private static final SecureRandom RANDOM = new SecureRandom();

    private DmCrypto() {
    }

    public static byte[] aesCbcEncrypt(byte[] key, byte[] iv, byte[] plain) {
        try {
            Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
            return cipher.doFinal(plain);
        } catch (Exception e) {
            throw new IllegalStateException("AES 加密失败", e);
        }
    }

    public static byte[] aesCbcDecrypt(byte[] key, byte[] iv, byte[] cipherBytes) {
        try {
            Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
            return cipher.doFinal(cipherBytes);
        } catch (Exception e) {
            throw new IllegalStateException("AES 解密失败", e);
        }
    }

    public static byte[] rsaPkcs1Encrypt(byte[] msg) {
        try {
            KeyFactory factory = KeyFactory.getInstance("RSA");
            PublicKey publicKey = factory.generatePublic(new RSAPublicKeySpec(RSA_N, RSA_E));
            Cipher cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding");
            cipher.init(Cipher.ENCRYPT_MODE, publicKey);
            return cipher.doFinal(msg);
        } catch (Exception e) {
            throw new IllegalStateException("RSA 加密失败", e);
        }
    }

    /** 标准 base64，每 60 个字符插入一个空格（对齐 App 的混淆方式）。 */
    public static String b64Spaces(byte[] raw) {
        String s = Base64.getEncoder().encodeToString(raw);
        StringBuilder sb = new StringBuilder(s.length() + s.length() / 60 + 1);
        for (int i = 0; i < s.length(); i += 60) {
            if (i > 0) {
                sb.append(' ');
            }
            sb.append(s, i, Math.min(i + 60, s.length()));
        }
        return sb.toString();
    }

    /** 键排序、无空格、值全部按字符串输出、非 ASCII 原样（对齐 fastjson 序列化）。 */
    public static String fastJson(Map<String, String> params) {
        TreeMap<String, String> sorted = new TreeMap<>(params);
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, String> entry : sorted.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            String value = entry.getValue() == null ? "" : entry.getValue();
            sb.append('"').append(escape(entry.getKey())).append("\":\"")
              .append(escape(value)).append('"');
        }
        return sb.append('}').toString();
    }

    private static String escape(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':  sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\b': sb.append("\\b");  break;
                case '\f': sb.append("\\f");  break;
                case '\n': sb.append("\\n");  break;
                case '\r': sb.append("\\r");  break;
                case '\t': sb.append("\\t");  break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.toString();
    }

    /** signToken = MD5( SHA512(紧凑JSON)[1::2][0::2] ).toUpperCase() */
    public static String signToken(Map<String, String> params) {
        String sha512Hex = hex(sha512(fastJson(params).getBytes(StandardCharsets.UTF_8)));
        StringBuilder odd = new StringBuilder(sha512Hex.length() / 2);
        for (int i = 1; i < sha512Hex.length(); i += 2) {
            odd.append(sha512Hex.charAt(i));
        }
        StringBuilder even = new StringBuilder(odd.length() / 2 + 1);
        for (int i = 0; i < odd.length(); i += 2) {
            even.append(odd.charAt(i));
        }
        return hex(md5(even.toString().getBytes(StandardCharsets.UTF_8))).toUpperCase(Locale.ROOT);
    }

    public static String randSessionKey() {
        char[] key = new char[16];
        for (int i = 0; i < 16; i++) {
            key[i] = SESSION_KEY_CHARS[RANDOM.nextInt(SESSION_KEY_CHARS.length)];
        }
        return new String(key);
    }

    /** 把最终参数表（已含 timestamp/signToken）封装成 d 参数。 */
    public static String makeD(Map<String, String> params) {
        return makeD(params, randSessionKey());
    }

    public static String makeD(Map<String, String> params, String sessionKey) {
        byte[] skey = sessionKey.getBytes(StandardCharsets.US_ASCII);
        if (skey.length != 16) {
            throw new IllegalArgumentException("sessionKey 必须 16 字节");
        }
        String seg0 = b64Spaces(aesCbcEncrypt(skey, AES_IV_RE,
                fastJson(params).getBytes(StandardCharsets.UTF_8)));
        String seg1 = Base64.getEncoder().encodeToString(rsaPkcs1Encrypt(skey));
        byte[] inner = (seg0 + "==" + seg1).getBytes(StandardCharsets.US_ASCII);
        return b64Spaces(inner);
    }

    public static byte[] sha512(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-512").digest(data);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-512 不可用", e);
        }
    }

    public static byte[] md5(byte[] data) {
        try {
            return MessageDigest.getInstance("MD5").digest(data);
        } catch (Exception e) {
            throw new IllegalStateException("MD5 不可用", e);
        }
    }

    public static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }
}
