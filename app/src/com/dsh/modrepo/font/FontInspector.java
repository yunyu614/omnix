package com.dsh.modrepo.font;

import java.io.File;
import java.io.RandomAccessFile;

/**
 * TTF/OTF 字体元数据解析。
 *
 * 只读表头和 name/cmap/OS2/hhea/maxp/head，不做渲染。
 * 目的是给用户一份「这个字体能不能用」的判断，而不是信文件名。
 */
public class FontInspector {

    /** 解析结果 */
    public static class Meta {
        public String family;
        public String subfamily;
        public String postScript;
        public String version;
        public int unitsPerEm = -1;
        public int glyphCount = -1;
        public int cmapEntries = -1;   // cmap 里能映射的码位数
        public int cjkCoverage = -1;   // 常用汉字覆盖（抽样统计）
        public int asciiCoverage = -1;
        public boolean variable;       // 是否含 fvar（可变字体）
        public String error;

        public boolean ok() { return error == null; }
    }

    /** 常用汉字抽样集合（覆盖高频字，用来估算中文可用性） */
    private static final String CJK_SAMPLE =
            "的一是不了人我在有他这为之大来以个中上们到说国和地也子时道出而要于就下得可你年生自会那后能对着事其里所去行过家十用发天如然作方成者多日都三小军二无同么经法当起与好看学进种将还分此心前面又定见只主没公从";

    public static Meta inspect(File f) {
        Meta m = new Meta();
        if (f == null || !f.isFile()) { m.error = "文件不存在"; return m; }
        RandomAccessFile raf = null;
        try {
            raf = new RandomAccessFile(f, "r");
            long len = raf.length();
            if (len < 12) { m.error = "文件太小，不是有效字体"; return m; }

            raf.seek(0);
            int sfntVersion = raf.readInt();
            // 0x00010000 TrueType; 'OTTO' CFF; 'true'/'typ1' 老式
            if (sfntVersion != 0x00010000 && sfntVersion != 0x4F54544F
                    && sfntVersion != 0x74727565) {
                m.error = "不是 TTF/OTF（magic=" + Integer.toHexString(sfntVersion) + "）";
                return m;
            }

            int numTables = raf.readUnsignedShort();
            raf.readUnsignedShort();
            raf.readUnsignedShort();
            raf.readUnsignedShort();

            // 读 table directory
            java.util.Map<String, long[]> tables = new java.util.HashMap<String, long[]>();
            for (int i = 0; i < numTables; i++) {
                byte[] tag = new byte[4];
                raf.readFully(tag);
                String name = new String(tag, "US-ASCII");
                raf.readInt();  // checksum
                long off = raf.readInt() & 0xFFFFFFFFL;
                long size = raf.readInt() & 0xFFFFFFFFL;
                tables.put(name, new long[]{off, size});
            }
            m.variable = tables.containsKey("fvar");

            // head: unitsPerEm
            long[] head = tables.get("head");
            if (head != null && head[1] >= 54) {
                raf.seek(head[0] + 18);
                m.unitsPerEm = raf.readUnsignedShort();
            }

            // maxp: numGlyphs
            long[] maxp = tables.get("maxp");
            if (maxp != null && maxp[1] >= 6) {
                raf.seek(maxp[0] + 4);
                m.glyphCount = raf.readUnsignedShort();
            }

            // name: family/subfamily/postscript/version
            long[] name = tables.get("name");
            if (name != null) parseName(raf, name[0], name[1], m);

            // cmap: ASCII + CJK 覆盖
            long[] cmap = tables.get("cmap");
            if (cmap != null) parseCmap(raf, cmap[0], cmap[1], m);

            if (m.cmapEntries <= 0) {
                m.error = "没有可用的 cmap（字体无法按 Unicode 映射）";
            }
        } catch (Exception e) {
            m.error = e.getClass().getSimpleName() + ": " + e.getMessage();
        } finally {
            if (raf != null) try { raf.close(); } catch (Exception ignored) {}
        }
        return m;
    }

    private static void parseName(RandomAccessFile raf, long off, long size, Meta m)
            throws Exception {
        raf.seek(off);
        raf.readUnsignedShort();  // format
        int count = raf.readUnsignedShort();
        int strOff = raf.readUnsignedShort();
        for (int i = 0; i < count; i++) {
            int platform = raf.readUnsignedShort();
            raf.readUnsignedShort();  // encoding
            raf.readUnsignedShort();  // language
            int nameId = raf.readUnsignedShort();
            int len = raf.readUnsignedShort();
            int rel = raf.readUnsignedShort();
            if (platform != 3 && platform != 0) continue;  // 只看 Unicode/Windows
            if (nameId < 1 || nameId > 6) continue;
            long pos = raf.getFilePointer();
            raf.seek(off + strOff + rel);
            byte[] buf = new byte[Math.min(len, 512)];
            raf.readFully(buf);
            String s;
            if (platform == 3 || platform == 0) {
                s = new String(buf, "UTF-16BE");
            } else {
                s = new String(buf, "UTF-8");
            }
            s = s.replace("\u0000", "").trim();
            if (nameId == 1 && m.family == null) m.family = s;
            else if (nameId == 2 && m.subfamily == null) m.subfamily = s;
            else if (nameId == 5 && m.version == null) m.version = s;
            else if (nameId == 6 && m.postScript == null) m.postScript = s;
            raf.seek(pos);
        }
    }

    private static void parseCmap(RandomAccessFile raf, long off, long size, Meta m)
            throws Exception {
        raf.seek(off);
        raf.readUnsignedShort();  // version
        int num = raf.readUnsignedShort();
        long best = -1;
        int bestScore = -1;
        for (int i = 0; i < num; i++) {
            int platform = raf.readUnsignedShort();
            int encoding = raf.readUnsignedShort();
            long subOff = raf.readInt() & 0xFFFFFFFFL;
            int score = 0;
            if (platform == 3 && encoding == 10) score = 5;
            else if (platform == 3 && encoding == 1) score = 4;
            else if (platform == 0 && encoding >= 3) score = 3;
            else if (platform == 0) score = 2;
            if (score > bestScore) { bestScore = score; best = subOff; }
        }
        if (best < 0) { m.error = "cmap 里没有 Unicode 子表"; return; }

        raf.seek(off + best);
        int format = raf.readUnsignedShort();
        if (format == 4) parseCmap4(raf, off + best, m);
        else if (format == 12) parseCmap12(raf, off + best, m);
        else m.error = "不支持的 cmap 格式 " + format;
    }

    /** format 4: BMP 范围 */
    private static void parseCmap4(RandomAccessFile raf, long base, Meta m) throws Exception {
        raf.seek(base);
        raf.readUnsignedShort();  // format
        int length = raf.readUnsignedShort();
        raf.readUnsignedShort();  // language
        int segCount = raf.readUnsignedShort() / 2;
        raf.readUnsignedShort();  // searchRange
        raf.readUnsignedShort();  // entrySelector
        raf.readUnsignedShort();  // rangeShift
        long endBase = raf.getFilePointer();
        long startBase = endBase + segCount * 2L + 2;
        long deltaBase = startBase + segCount * 2L;
        long rangeBase = deltaBase + segCount * 2L;

        java.util.Set<Integer> mapped = new java.util.HashSet<Integer>();
        for (int i = 0; i < segCount; i++) {
            raf.seek(endBase + i * 2L);
            int end = raf.readUnsignedShort();
            raf.seek(startBase + i * 2L);
            int start = raf.readUnsignedShort();
            raf.seek(deltaBase + i * 2L);
            int delta = raf.readUnsignedShort();
            raf.seek(rangeBase + i * 2L);
            int ro = raf.readUnsignedShort();
            if (start > end) continue;
            for (int c = start; c <= end && c <= 0xFFFF; c++) {
                int gid;
                if (ro == 0) {
                    gid = (c + delta) & 0xFFFF;
                } else {
                    long pos = rangeBase + i * 2L + ro + (c - start) * 2L;
                    if (pos + 2 > base + length) continue;
                    raf.seek(pos);
                    gid = raf.readUnsignedShort();
                    if (gid != 0) gid = (gid + delta) & 0xFFFF;
                }
                if (gid != 0) mapped.add(c);
            }
        }
        m.cmapEntries = mapped.size();
        m.asciiCoverage = 0;
        for (int c = 0x20; c < 0x7F; c++) if (mapped.contains(c)) m.asciiCoverage++;
        m.cjkCoverage = 0;
        for (int i = 0; i < CJK_SAMPLE.length(); i++) {
            if (mapped.contains((int) CJK_SAMPLE.charAt(i))) m.cjkCoverage++;
        }
    }

    /** format 12: 全 Unicode */
    private static void parseCmap12(RandomAccessFile raf, long base, Meta m) throws Exception {
        raf.seek(base);
        raf.readUnsignedShort();  // format
        raf.readUnsignedShort();  // reserved
        raf.readInt();            // length
        raf.readInt();            // language
        long groups = raf.readInt() & 0xFFFFFFFFL;
        java.util.Set<Integer> mapped = new java.util.HashSet<Integer>();
        for (long i = 0; i < groups; i++) {
            long start = raf.readInt() & 0xFFFFFFFFL;
            long end = raf.readInt() & 0xFFFFFFFFL;
            raf.readInt();  // startGlyph
            if (end - start > 200000) continue;  // 防异常表
            for (long c = start; c <= end && c <= 0x10FFFF; c++) {
                if (c <= 0xFFFF) mapped.add((int) c);
                else if (c < 0x20000) mapped.add((int) c);
            }
        }
        m.cmapEntries = mapped.size();
        m.asciiCoverage = 0;
        for (int c = 0x20; c < 0x7F; c++) if (mapped.contains(c)) m.asciiCoverage++;
        m.cjkCoverage = 0;
        for (int i = 0; i < CJK_SAMPLE.length(); i++) {
            if (mapped.contains((int) CJK_SAMPLE.charAt(i))) m.cjkCoverage++;
        }
    }
}
