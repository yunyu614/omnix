package com.dsh.modrepo.firmware;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Fastboot ROM（tgz/tar）与 Factory ZIP 的镜像列举 / 提取。
 *
 * 交接单第 5 节把它列为必须项：解包镜像目录，提取 images/ 下真实存在的分区镜像。
 *
 * 只提取用户明确选择的条目，不展开整个包；输出目录必须为空或新建，
 * 不覆盖已有文件；每条提取结果返回实际写入字节数。
 */
public final class FirmwareExtractor {

    public static final class Item {
        public String path;       // 归档内路径
        public long size;         // 未压缩大小（zip 未知时为 -1）
        public boolean image;     // 是否 .img
    }

    public static final class Result {
        public String path;       // 归档内路径
        public File file;         // 输出文件
        public long bytes;
        public String error;
        public boolean ok() { return error == null; }
    }

    private FirmwareExtractor() {}

    /** 判断这个文件是否可被本类处理 */
    public static boolean supports(File f) {
        if (f == null || !f.isFile()) return false;
        String n = f.getName().toLowerCase(Locale.US);
        return n.endsWith(".tar") || n.endsWith(".tar.gz") || n.endsWith(".tgz") || n.endsWith(".zip");
    }

    /** 列出归档内所有条目（tgz/tar 需要完整遍历；zip 走中央目录） */
    public static List<Item> list(File f) throws Exception {
        List<Item> out = new ArrayList<Item>();
        String n = f.getName().toLowerCase(Locale.US);
        if (n.endsWith(".zip")) {
            ZipFile zf = new ZipFile(f);
            try {
                Enumeration<? extends ZipEntry> en = zf.entries();
                while (en.hasMoreElements()) {
                    ZipEntry e = en.nextElement();
                    Item it = new Item();
                    it.path = TarReader.normalize(e.getName());
                    it.size = e.getSize();
                    it.image = it.path.toLowerCase(Locale.US).endsWith(".img");
                    out.add(it);
                }
            } finally {
                try { zf.close(); } catch (Throwable ignored) { }
            }
            return out;
        }
        InputStream base = new FileInputStream(f);
        InputStream in = n.endsWith(".tar") ? base : new GZIPInputStream(base, 64 * 1024);
        try {
            TarReader tr = new TarReader(new BufferedInputStream(in, 64 * 1024));
            TarReader.Entry e;
            while ((e = tr.next()) != null) {
                if (e.type == '5') continue;                 // 目录不列
                if ("pax_global_header".equals(e.path)) continue;
                Item it = new Item();
                it.path = e.path;
                it.size = e.size;
                it.image = e.path.toLowerCase(Locale.US).endsWith(".img");
                out.add(it);
                tr.skip(e.size);
            }
        } finally {
            try { in.close(); } catch (Throwable ignored) { }
        }
        return out;
    }

    /**
     * 提取指定条目。names 为空则抛错（避免误全量展开）。
     */
    public static List<Result> extract(File src, List<String> names, File outDir) throws Exception {
        if (names == null || names.isEmpty()) {
            throw new IllegalArgumentException("没有选择要提取的条目");
        }
        if (!outDir.exists() && !outDir.mkdirs()) {
            throw new java.io.IOException("无法创建输出目录");
        }
        String n = src.getName().toLowerCase(Locale.US);
        List<Result> results = new ArrayList<Result>();
        if (n.endsWith(".zip")) {
            extractZip(src, names, outDir, results);
        } else {
            extractTar(src, names, outDir, results);
        }
        return results;
    }

    private static void extractZip(File src, List<String> names, File outDir, List<Result> results) throws Exception {
        java.util.Set<String> want = new java.util.HashSet<String>();
        for (String s : names) want.add(TarReader.normalize(s));
        ZipFile zf = new ZipFile(src);
        try {
            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                if (e.isDirectory()) continue;
                String p = TarReader.normalize(e.getName());
                if (!want.contains(p)) continue;
                Result r = new Result();
                r.path = p;
                File dst = safeChild(outDir, p);
                if (dst == null) { r.error = "路径非法"; results.add(r); continue; }
                if (dst.exists()) { r.error = "目标已存在，不覆盖"; results.add(r); continue; }
                dst.getParentFile().mkdirs();
                InputStream in = zf.getInputStream(e);
                try {
                    long w = copy(in, dst);
                    r.file = dst; r.bytes = w;
                } catch (Exception ex) {
                    r.error = ex.getClass().getSimpleName() + ": " + ex.getMessage();
                    dst.delete();
                } finally {
                    try { in.close(); } catch (Throwable ignored) { }
                }
                results.add(r);
            }
        } finally {
            try { zf.close(); } catch (Throwable ignored) { }
        }
        for (String s : want) {
            boolean found = false;
            for (Result r : results) if (s.equals(r.path)) { found = true; break; }
            if (!found) {
                Result r = new Result();
                r.path = s;
                r.error = "归档中没有这个条目";
                results.add(r);
            }
        }
    }

    private static void extractTar(File src, List<String> names, File outDir, List<Result> results) throws Exception {
        java.util.Set<String> want = new java.util.HashSet<String>();
        for (String s : names) want.add(TarReader.normalize(s));
        java.util.Set<String> done = new java.util.HashSet<String>();

        InputStream base = new FileInputStream(src);
        String n = src.getName().toLowerCase(Locale.US);
        InputStream in = n.endsWith(".tar") ? base : new GZIPInputStream(base, 64 * 1024);
        try {
            TarReader tr = new TarReader(new BufferedInputStream(in, 64 * 1024));
            TarReader.Entry e;
            while ((e = tr.next()) != null) {
                if (e.type == '5') continue;
                String p = TarReader.normalize(e.path);
                if (!want.contains(p)) { tr.skip(e.size); continue; }

                Result r = new Result();
                r.path = p;
                File dst = safeChild(outDir, p);
                if (dst == null) { r.error = "路径非法"; results.add(r); tr.skip(e.size); continue; }
                if (dst.exists()) { r.error = "目标已存在，不覆盖"; results.add(r); done.add(p); tr.skip(e.size); continue; }
                dst.getParentFile().mkdirs();
                try {
                    OutputStream os = new FileOutputStream(dst);
                    try {
                        long before = dst.length();
                        tr.copyCurrent(os, e.size);
                        r.file = dst;
                        r.bytes = dst.length();
                        if (r.bytes != e.size) r.error = "大小不符（期望 " + e.size + "，实际 " + r.bytes + "）";
                    } finally {
                        try { os.close(); } catch (Throwable ignored) { }
                    }
                } catch (Exception ex) {
                    r.error = ex.getClass().getSimpleName() + ": " + ex.getMessage();
                    dst.delete();
                }
                results.add(r);
                done.add(p);
            }
        } finally {
            try { in.close(); } catch (Throwable ignored) { }
        }
        // 没找到的条目如实报告
        for (String s : want) {
            if (!done.contains(s)) {
                Result r = new Result();
                r.path = s;
                r.error = "归档中没有这个条目";
                results.add(r);
            }
        }
    }

    /** 拼接输出路径并确保不逃出 outDir */
    private static File safeChild(File outDir, String rel) {
        try {
            File root = outDir.getCanonicalFile();
            File f = new File(root, rel).getCanonicalFile();
            if (!f.getPath().startsWith(root.getPath() + File.separator)) return null;
            return f;
        } catch (Exception e) {
            return null;
        }
    }

    private static long copy(InputStream in, File dst) throws Exception {
        OutputStream os = new FileOutputStream(dst);
        try {
            byte[] buf = new byte[64 * 1024];
            long total = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                os.write(buf, 0, n);
                total += n;
            }
            return total;
        } finally {
            try { os.close(); } catch (Throwable ignored) { }
        }
    }
}
