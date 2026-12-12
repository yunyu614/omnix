package com.dsh.modrepo.firmware;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 最小只读 tar 解析器（纯 Java，无依赖）。
 *
 * 只做解包需要的三件事：遍历条目、读取内容、解出路径。
 * 支持 ustar 的 name/prefix 拼接、GNU 长文件名（typeflag 'L'）、
 * pax 扩展头（typeflag 'x'/'g'，跳过但读取 path 覆盖）。
 *
 * 不支持的：稀疏文件、硬链接内容（记录但不还原）、设备节点。
 */
public final class TarReader {

    public static final class Entry {
        public String path;     // 拼接后的完整路径
        public long size;
        public char type;       // '0' 普通, '5' 目录, 'L' 长名, 'x' pax, 'g' 全局 pax
        public long offset;     // 内容在流中的偏移（仅用于调试）
    }

    private final InputStream in;
    private long pos;           // 当前已消费字节
    private String pendingName; // 长文件名 / pax path

    public TarReader(InputStream in) {
        this.in = in;
    }

    /**
     * 读下一个条目。返回 null 表示归档结束。
     * 遇到长名前缀、pax 头会内部循环，对调用方透明。
     */
    public Entry next() throws IOException {
        while (true) {
            byte[] hdr = readBlock();
            if (hdr == null) return null;

            // 全零块 = 归档结束
            if (isZero(hdr)) return null;

            char type = (char) hdr[156];
            String name = cstr(hdr, 0, 100);
            String prefix = cstr(hdr, 345, 155);
            long size = octal(hdr, 124, 12);

            if (type == 'L') {
                // GNU 长文件名：内容是完整的下一项名字
                byte[] body = readBody(size);
                pendingName = cstr(body, 0, body.length);
                continue;
            }
            if (type == 'x' || type == 'g') {
                // pax 扩展头：内容是一串 "len key=value\n"
                byte[] body = readBody(size);
                String p = paxPath(new String(body, "UTF-8"));
                if (p != null) pendingName = p;
                continue;
            }

            String full = name;
            if (pendingName != null) {
                full = pendingName;
                pendingName = null;
            } else if (!prefix.isEmpty()) {
                full = prefix + "/" + name;
            }

            Entry e = new Entry();
            e.path = normalize(full);
            e.size = size;
            e.type = type;
            e.offset = pos;
            // 目录没有内容，普通文件需要调用方消费
            if (type == '5' || size == 0) {
                return e;
            }
            return e;
        }
    }

    /** 消费当前条目内容并写入 out（out 可为 null，仅跳过） */
    public void copyCurrent(OutputStream out, long size) throws IOException {
        long left = size;
        byte[] buf = new byte[64 * 1024];
        while (left > 0) {
            int n = in.read(buf, 0, (int) Math.min(buf.length, left));
            if (n < 0) throw new EOFException("tar 内容被截断");
            if (out != null) out.write(buf, 0, n);
            left -= n;
            pos += n;
        }
        skipPadding(size);
    }

    /** 跳过当前条目内容 */
    public void skip(long size) throws IOException {
        copyCurrent(null, size);
    }

    private void skipPadding(long size) throws IOException {
        long pad = (512 - (size % 512)) % 512;
        long left = pad;
        byte[] buf = new byte[512];
        while (left > 0) {
            int n = in.read(buf, 0, (int) Math.min(buf.length, left));
            if (n < 0) throw new EOFException("tar 填充被截断");
            left -= n;
            pos += n;
        }
    }

    private byte[] readBlock() throws IOException {
        byte[] b = new byte[512];
        int got = 0;
        while (got < 512) {
            int n = in.read(b, got, 512 - got);
            if (n < 0) {
                if (got == 0) return null;
                throw new EOFException("tar 头被截断");
            }
            got += n;
        }
        pos += 512;
        return b;
    }

    private byte[] readBody(long size) throws IOException {
        int len = (int) Math.min(size, 1024 * 1024);  // 长名/pax 不会超过 1MB
        byte[] b = new byte[len];
        int got = 0;
        while (got < len) {
            int n = in.read(b, got, len - got);
            if (n < 0) throw new EOFException("tar 扩展头被截断");
            got += n;
        }
        pos += len;
        // 如果 size 大于读取上限，剩余部分跳过
        if (size > len) {
            long left = size - len;
            byte[] buf = new byte[8192];
            while (left > 0) {
                int n = in.read(buf, 0, (int) Math.min(buf.length, left));
                if (n < 0) throw new EOFException("tar 扩展头被截断");
                left -= n;
                pos += n;
            }
        }
        skipPadding(size);
        return b;
    }

    private static boolean isZero(byte[] b) {
        for (byte x : b) if (x != 0) return false;
        return true;
    }

    private static String cstr(byte[] b, int off, int len) {
        int end = off;
        int max = Math.min(off + len, b.length);
        while (end < max && b[end] != 0) end++;
        try {
            return new String(b, off, end - off, "UTF-8").trim();
        } catch (IOException e) {
            return "";
        }
    }

    private static long octal(byte[] b, int off, int len) {
        String s = cstr(b, off, len).trim();
        if (s.isEmpty()) return 0;
        // 某些实现用 base-256（首位 0x80）
        if ((b[off] & 0x80) != 0) {
            long v = 0;
            for (int i = off + 1; i < off + len; i++) {
                v = (v << 8) | (b[i] & 0xff);
            }
            return v;
        }
        try {
            return Long.parseLong(s.replaceAll("[^0-7]", ""), 8);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String paxPath(String body) {
        // 形如: "30 path=images/init_boot.img\n"
        for (String line : body.split("\n")) {
            int eq = line.indexOf('=');
            if (eq > 0) {
                String k = line.substring(0, eq);
                int space = k.lastIndexOf(' ');
                if (space >= 0) k = k.substring(space + 1);
                if ("path".equals(k)) return line.substring(eq + 1);
            }
        }
        return null;
    }

    /** 去掉 ./ 前缀和多余斜杠，阻止路径穿越 */
    public static String normalize(String p) {
        String s = p.trim();
        while (s.startsWith("./")) s = s.substring(2);
        s = s.replaceAll("/+", "/");
        while (s.startsWith("/")) s = s.substring(1);
        if (s.contains("..")) {
            List<String> parts = new ArrayList<String>();
            for (String seg : s.split("/")) {
                if ("..".equals(seg)) {
                    if (!parts.isEmpty()) parts.remove(parts.size() - 1);
                } else if (!seg.isEmpty() && !".".equals(seg)) {
                    parts.add(seg);
                }
            }
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < parts.size(); i++) {
                if (i > 0) sb.append('/');
                sb.append(parts.get(i));
            }
            s = sb.toString();
        }
        return s;
    }
}
