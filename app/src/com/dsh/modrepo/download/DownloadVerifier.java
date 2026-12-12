package com.dsh.modrepo.download;

import java.io.File;
import java.io.FileInputStream;
import java.security.MessageDigest;

/**
 * 下载文件校验。
 *
 * 原则：
 * - 有可信摘要才比摘要，没有就只比大小和结构，不自己生成摘要冒充"和源一致"；
 * - 校验失败绝不返回成功。
 */
public final class DownloadVerifier {

    private DownloadVerifier() {}

    /** 文件大小是否与预期一致（expected <= 0 表示不校验大小） */
    public static boolean sizeOk(File f, long expected) {
        return f != null && f.isFile() && (expected <= 0 || f.length() == expected);
    }

    /** 计算 SHA-256（小写十六进制）；文件超大时也算得动，按 64KB 分块读 */
    public static String sha256(File f) {
        if (f == null || !f.isFile()) return null;
        FileInputStream in = null;
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            in = new FileInputStream(f);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            byte[] d = md.digest();
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte b : d) sb.append(String.format("%02x", b & 0xff));
            return sb.toString();
        } catch (Exception e) {
            return null;
        } finally {
            if (in != null) try { in.close(); } catch (Exception ignored) {}
        }
    }

    /**
     * 对照可信摘要校验。
     *
     * @param expected 可信 SHA-256（可为 null，表示不校验）
     * @return null 通过；否则失败原因
     */
    public static String verify(File f, long expectedSize, String expectedSha256) {
        if (f == null || !f.isFile()) return "文件不存在";
        if (expectedSize > 0 && f.length() != expectedSize) {
            return "大小不符：期望 " + expectedSize + "，实际 " + f.length();
        }
        if (expectedSha256 != null && expectedSha256.length() == 64) {
            String actual = sha256(f);
            if (actual == null) return "无法计算 SHA-256";
            if (!actual.equalsIgnoreCase(expectedSha256)) {
                return "SHA-256 不符：期望 " + expectedSha256 + "，实际 " + actual;
            }
        }
        return null;
    }

    /** ZIP/APK 结构完整性：能打开 ZipFile 且至少有 1 个条目 */
    public static String verifyZip(File f) {
        if (f == null || !f.isFile()) return "文件不存在";
        java.util.zip.ZipFile z = null;
        try {
            z = new java.util.zip.ZipFile(f);
            int n = z.size();
            if (n <= 0) return "ZIP 为空";
            return null;
        } catch (Exception e) {
            return "ZIP 结构损坏: " + e.getMessage();
        } finally {
            if (z != null) try { z.close(); } catch (Exception ignored) {}
        }
    }
}
