import com.erke.assistant.crypto.DmCrypto;
import com.erke.assistant.crypto.DmDes;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 对拍工具：读取 Python 参考实现生成的标准答案，逐项验证 Java 实现。
 * 用法：java CryptoVerify <expected.txt 路径>
 */
public class CryptoVerify {

    private static int pass = 0;
    private static int fail = 0;

    public static void main(String[] args) throws Exception {
        Map<String, String> expected = new LinkedHashMap<>();
        for (String line : Files.readAllLines(Path.of(args[0]), StandardCharsets.UTF_8)) {
            int idx = line.indexOf('=');
            if (idx > 0) {
                expected.put(line.substring(0, idx), line.substring(idx + 1));
            }
        }

        Map<String, String> params = new LinkedHashMap<>();
        params.put("uid", "123");
        params.put("token", "abcDEF");
        params.put("version", "5.0.0");
        params.put("timestamp", "1733999999999");
        params.put("activityId", "987654");

        check(expected, "fastjson", DmCrypto.fastJson(params));
        check(expected, "sign_token", DmCrypto.signToken(params));

        byte[] aes = DmCrypto.aesCbcEncrypt(
                "0123456789abcdef".getBytes(StandardCharsets.US_ASCII),
                DmCrypto.AES_IV_RE,
                "活动报名测试 / activity id 12345678".getBytes(StandardCharsets.UTF_8));
        check(expected, "aes_hex", DmCrypto.hex(aes));

        byte[] seq = new byte[100];
        for (int i = 0; i < 100; i++) {
            seq[i] = (byte) i;
        }
        check(expected, "b64spaces", DmCrypto.b64Spaces(seq));

        String session = "Ab3dEfGh1jKlMn0p";
        String seg0 = DmCrypto.b64Spaces(DmCrypto.aesCbcEncrypt(
                session.getBytes(StandardCharsets.US_ASCII),
                DmCrypto.AES_IV_RE,
                DmCrypto.fastJson(params).getBytes(StandardCharsets.UTF_8)));
        check(expected, "seg0", seg0);

        String d = DmCrypto.makeD(params, session);
        byte[] inner = Base64.getDecoder().decode(d.replace(" ", "").replace("\n", ""));
        String innerText = new String(inner, StandardCharsets.US_ASCII);
        // seg0 自身可能以 "==" 结尾，分隔符是最后一个 "=="（seg1 固定 128 字节，只以单个 "=" 结尾）
        int sep = innerText.lastIndexOf("==");
        String dSeg0 = innerText.substring(0, sep);
        byte[] rsaCipher = Base64.getDecoder().decode(innerText.substring(sep + 2));
        structure("makeD.seg0 与预期一致", dSeg0.equals(expected.get("seg0")));
        structure("makeD.seg1(RSA密文) 长度 128 字节", rsaCipher.length == 128);

        checkDes(expected, "des_pwd_8", DmDes.encryptPassword("Passw0rd"));
        checkDes(expected, "des_pwd_short", DmDes.encryptPassword("abc"));
        checkDes(expected, "des_pwd_cn", DmDes.encryptPassword("密码测试123"));

        System.out.println();
        System.out.println("结果: PASS=" + pass + " FAIL=" + fail);
        if (fail > 0) {
            System.exit(1);
        }
    }

    private static void check(Map<String, String> expected, String name, String actual) {
        String exp = expected.get(name);
        if (exp == null) {
            System.out.println("[SKIP] " + name + " 无预期值");
            return;
        }
        if (exp.equals(actual)) {
            pass++;
            System.out.println("[PASS] " + name);
        } else {
            fail++;
            System.out.println("[FAIL] " + name);
            System.out.println("  期望: " + exp);
            System.out.println("  实际: " + actual);
        }
    }

    private static void checkDes(Map<String, String> expected, String name, String actual) {
        String exp = expected.get(name);
        if (exp == null || "MISSING".equals(exp)) {
            System.out.println("[INFO] " + name + " Python 侧无 DES 库，仅结构检查: " + actual
                    + " (长度 " + actual.length() + ")");
            structure(name + " 长度为 8 的倍数且全大写十六进制",
                    actual.length() % 8 == 0 && actual.matches("[0-9A-F]+"));
            return;
        }
        check(expected, name, actual);
    }

    private static void structure(String name, boolean ok) {
        if (ok) {
            pass++;
            System.out.println("[PASS] " + name);
        } else {
            fail++;
            System.out.println("[FAIL] " + name);
        }
    }
}
