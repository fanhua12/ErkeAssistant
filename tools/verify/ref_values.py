# -*- coding: utf-8 -*-
"""生成协议加密的标准答案，供 Java 实现对拍。
AES/fastjson/sign_token 实现逐行复制自 dream-monitor 的 dmcrypto.py（已被真实服务器验证过）。
输出：KEY=VALUE 行。
"""
import base64
import hashlib
import json

AES_IV_RE = b"1628092121312213"


def _gmul(a, b):
    p = 0
    for _ in range(8):
        if b & 1:
            p ^= a
        hi = a & 0x80
        a = (a << 1) & 0xFF
        if hi:
            a ^= 0x1B
        b >>= 1
    return p


def _build_tables():
    inv = [0] * 256
    for x in range(1, 256):
        for y in range(1, 256):
            if _gmul(x, y) == 1:
                inv[x] = y
                break

    def rotl(v, n):
        return ((v << n) | (v >> (8 - n))) & 0xFF

    sbox = [0] * 256
    for i in range(256):
        b = inv[i]
        sbox[i] = b ^ rotl(b, 1) ^ rotl(b, 2) ^ rotl(b, 3) ^ rotl(b, 4) ^ 0x63
    inv_sbox = [0] * 256
    for i, v in enumerate(sbox):
        inv_sbox[v] = i
    return sbox, inv_sbox


_SBOX, _INV_SBOX = _build_tables()


def _expand_key(key):
    nk = len(key) // 4
    nr = nk + 6
    words = [list(key[4 * i:4 * i + 4]) for i in range(nk)]
    rcon = 1
    for i in range(nk, 4 * (nr + 1)):
        t = list(words[i - 1])
        if i % nk == 0:
            t = t[1:] + t[:1]
            t = [_SBOX[b] for b in t]
            t[0] ^= rcon
            rcon = _gmul(rcon, 2)
        elif nk > 6 and i % nk == 4:
            t = [_SBOX[b] for b in t]
        words.append([words[i - nk][j] ^ t[j] for j in range(4)])
    return words, nr


def _add_round_key(s, w, rnd):
    for c in range(4):
        for r in range(4):
            s[r][c] ^= w[rnd * 4 + c][r]


def _encrypt_block(block, words, nr):
    s = [[block[r + 4 * c] for c in range(4)] for r in range(4)]
    _add_round_key(s, words, 0)
    for rnd in range(1, nr + 1):
        for r in range(4):
            for c in range(4):
                s[r][c] = _SBOX[s[r][c]]
        for r in range(1, 4):
            s[r] = s[r][r:] + s[r][:r]
        if rnd != nr:
            for c in range(4):
                a = [s[r][c] for r in range(4)]
                s[0][c] = _gmul(a[0], 2) ^ _gmul(a[1], 3) ^ a[2] ^ a[3]
                s[1][c] = a[0] ^ _gmul(a[1], 2) ^ _gmul(a[2], 3) ^ a[3]
                s[2][c] = a[0] ^ a[1] ^ _gmul(a[2], 2) ^ _gmul(a[3], 3)
                s[3][c] = _gmul(a[0], 3) ^ a[1] ^ a[2] ^ _gmul(a[3], 2)
        _add_round_key(s, words, rnd)
    return bytes(s[r][c] for c in range(4) for r in range(4))


def pkcs7_pad(data, block=16):
    n = block - len(data) % block
    return data + bytes([n]) * n


def aes_cbc_encrypt(key, iv, plain):
    words, nr = _expand_key(key)
    plain = pkcs7_pad(plain)
    out = bytearray()
    prev = iv
    for i in range(0, len(plain), 16):
        blk = bytes(x ^ y for x, y in zip(plain[i:i + 16], prev))
        prev = _encrypt_block(blk, words, nr)
        out += prev
    return bytes(out)


def b64_spaces(raw):
    s = base64.b64encode(raw).decode()
    return " ".join(s[i:i + 60] for i in range(0, len(s), 60))


def fastjson(d):
    norm = {k: ("" if v is None else str(v)) for k, v in d.items()}
    return json.dumps(norm, ensure_ascii=False, separators=(",", ":"), sort_keys=True)


def sign_token(params):
    h = hashlib.sha512(fastjson(params).encode()).hexdigest()
    odd = h[1::2]
    even = odd[0::2]
    return hashlib.md5(even.encode()).hexdigest().upper()


def main():
    params = {
        "uid": "123",
        "token": "abcDEF",
        "version": "5.0.0",
        "timestamp": "1733999999999",
        "activityId": "987654",
    }
    session = "Ab3dEfGh1jKlMn0p"
    key16 = b"0123456789abcdef"
    plain = "活动报名测试 / activity id 12345678".encode("utf-8")

    print("fastjson=" + fastjson(params))
    print("sign_token=" + sign_token(params))
    print("aes_hex=" + aes_cbc_encrypt(key16, AES_IV_RE, plain).hex())
    print("b64spaces=" + b64_spaces(bytes(range(100))))
    print("seg0=" + b64_spaces(aes_cbc_encrypt(
        session.encode("ascii"), AES_IV_RE, fastjson(params).encode("utf-8"))))

    try:
        from Crypto.Cipher import DES

        def des_pwd(pw):
            cipher = DES.new(b"51434574", DES.MODE_ECB)
            data = pw.encode("utf-8")
            pad = 8 - len(data) % 8
            data += bytes([pad]) * pad
            return cipher.encrypt(data).hex().upper()

        print("des_pwd_8=" + des_pwd("Passw0rd"))
        print("des_pwd_short=" + des_pwd("abc"))
        print("des_pwd_cn=" + des_pwd("密码测试123"))
    except ImportError:
        print("des_pwd_8=MISSING")
        print("des_pwd_short=MISSING")
        print("des_pwd_cn=MISSING")


if __name__ == "__main__":
    main()
