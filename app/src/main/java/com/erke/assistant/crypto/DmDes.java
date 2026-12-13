package com.erke.assistant.crypto;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

/**
 * 到梦空间登录密码加密：DES-ECB / key=51434574 / PKCS5 填充 / 大写十六进制。
 * 服务端要的就是这串 DES 密文的十六进制文本，不是明文也不是 md5。
 */
public final class DmDes {

    private static final byte[] KEY = "51434574".getBytes(StandardCharsets.US_ASCII);

    private DmDes() {
    }

    public static String encryptPassword(String password) {
        try {
            Cipher cipher = Cipher.getInstance("DES/ECB/PKCS5Padding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(KEY, "DES"));
            byte[] out = cipher.doFinal(password.getBytes(StandardCharsets.UTF_8));
            return DmCrypto.hex(out).toUpperCase(Locale.ROOT);
        } catch (Exception e) {
            throw new IllegalStateException("DES 加密失败", e);
        }
    }
}
