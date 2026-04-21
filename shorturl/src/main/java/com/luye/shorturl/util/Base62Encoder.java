package com.luye.shorturl.util;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Base62 编码器，用于将数字或字符串生成短码。
 * 字符集：a-z(26) + A-Z(26) + 0-9(10) = 62 个字符。
 */
public class Base62Encoder {

    private static final String BASE62 = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final int BASE = BASE62.length();
    private static final int SHORT_CODE_LENGTH = 6;

    private static final AtomicLong counter = new AtomicLong(1);

    /**
     * 将 long 值编码为 Base62 字符串。
     */
    public static String encode(long value) {
        if (value < 0) {
            value = Math.abs(value);
        }
        StringBuilder sb = new StringBuilder();
        while (value > 0) {
            sb.append(BASE62.charAt((int) (value % BASE)));
            value /= BASE;
        }
        return sb.reverse().toString();
    }

    /**
     * 基于原始 URL + 盐值（计数器或随机数）生成 MD5 哈希，
     * 再取哈希的部分字节转为 Base62 编码，生成 6 位短码。
     * 通过盐值变化实现冲突时重试。
     */
    public static String generateShortCode(String originalUrl, long salt) {
        try {
            String input = originalUrl + "#" + salt;
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] digest = md.digest(input.getBytes());

            long hash = 0;
            for (int i = 0; i < 8; i++) {
                hash = (hash << 8) | (digest[i] & 0xFF);
            }
            hash = Math.abs(hash);

            String code = encode(hash);
            if (code.length() < SHORT_CODE_LENGTH) {
                code = String.format("%" + SHORT_CODE_LENGTH + "s", code).replace(' ', '0');
            }
            return code.substring(0, SHORT_CODE_LENGTH);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("MD5 algorithm not found", e);
        }
    }

    /**
     * 获取并递增计数器，用于盐值。
     */
    public static long nextSalt() {
        return counter.getAndIncrement();
    }
}
