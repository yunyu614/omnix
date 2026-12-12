package com.dsh.modrepo.font;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 生成小米字体主题包（MTZ）。
 *
 * 真实结构（来自样本 古韵芳华仿宋体90-粗.mtz 验证）：
 *   description.xml              MIUI-Theme 根，含 title/designer/author/version/uiVersion/description
 *   fonts/Roboto-Regular.ttf     字体文件，固定名
 *   preview/preview_fonts_0.jpg  预览（可选）
 *   preview/preview_fonts_small_0.jpg
 *
 * 不做字体修复，只封装。
 */
public class MtzBuilder {

    /** 生成参数 */
    public static class Spec {
        public String title;
        public String designer = "";
        public String author = "";
        public String version = "1.0";
        public String description = "";
        public String uiVersion = "10";
        public File font;
    }

    /** 生成结果 */
    public static class Result {
        public String path;
        public String error;
        public boolean ok() { return error == null; }
    }

    /**
     * 生成 MTZ。
     *
     * @param spec 标题/作者/字体
     * @param out  输出文件（.mtz）
     */
    public static Result build(Spec spec, File out) {
        Result r = new Result();
        if (spec == null || spec.font == null || !spec.font.isFile()) {
            r.error = "字体文件不存在";
            return r;
        }
        if (spec.title == null || spec.title.trim().length() == 0) {
            r.error = "主题名称不能为空";
            return r;
        }
        File parent = out.getParentFile();
        if (parent != null) parent.mkdirs();

        ZipOutputStream zos = null;
        try {
            zos = new ZipOutputStream(new FileOutputStream(out));
            zos.setLevel(6);

            // 1. description.xml（必须第一个，部分主题应用按顺序读）
            putText(zos, "description.xml", xml(spec), false);

            // 2. 字体
            putFile(zos, "fonts/Roboto-Regular.ttf", spec.font);

            // 3. 预览图（如果 spec 里给了，放进来；没有就不加，主题应用能接受）
            // 预览图需要额外字段，这里不生成

            zos.finish();
            zos.close();
            zos = null;
            r.path = out.getAbsolutePath();
            return r;
        } catch (Exception e) {
            r.error = e.getClass().getSimpleName() + ": " + e.getMessage();
            return r;
        } finally {
            if (zos != null) try { zos.close(); } catch (Exception ignored) {}
        }
    }

    private static String xml(Spec s) {
        StringBuilder b = new StringBuilder();
        b.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>");
        b.append("<MIUI-Theme>");
        b.append("<title>").append(esc(s.title)).append("</title>");
        b.append("<designer>").append(esc(s.designer == null ? "" : s.designer)).append("</designer>");
        b.append("<author>").append(esc(s.author == null ? "" : s.author)).append("</author>");
        b.append("<version>").append(esc(s.version == null ? "1.0" : s.version)).append("</version>");
        b.append("<uiVersion>").append(esc(s.uiVersion == null ? "10" : s.uiVersion)).append("</uiVersion>");
        b.append("<description>").append(esc(s.description == null ? "" : s.description)).append("</description>");
        b.append("</MIUI-Theme>");
        return b.toString();
    }

    private static void putText(ZipOutputStream zos, String name, String text, boolean compress)
            throws Exception {
        ZipEntry e = new ZipEntry(name);
        e.setTime(System.currentTimeMillis());
        zos.putNextEntry(e);
        byte[] data = text.getBytes("UTF-8");
        zos.write(data, 0, data.length);
        zos.closeEntry();
    }

    private static void putFile(ZipOutputStream zos, String name, File f) throws Exception {
        ZipEntry e = new ZipEntry(name);
        e.setTime(f.lastModified());
        zos.putNextEntry(e);
        FileInputStream in = new FileInputStream(f);
        try {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) zos.write(buf, 0, n);
        } finally {
            in.close();
        }
        zos.closeEntry();
    }

    /** XML 转义（属性值和文本都够用） */
    private static String esc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&': b.append("&amp;"); break;
                case '<': b.append("&lt;"); break;
                case '>': b.append("&gt;"); break;
                case '"': b.append("&quot;"); break;
                case '\'': b.append("&apos;"); break;
                default:
                    if (c < 0x20 && c != '\n' && c != '\r' && c != '\t') {
                        b.append(' ');
                    } else {
                        b.append(c);
                    }
            }
        }
        return b.toString();
    }

    /**
     * 校验生成的 MTZ 结构（重新打开检查）。
     */
    public static String validate(File mtz) {
        if (mtz == null || !mtz.isFile()) return "文件不存在";
        java.util.zip.ZipFile z = null;
        try {
            z = new java.util.zip.ZipFile(mtz);
            ZipEntry desc = z.getEntry("description.xml");
            if (desc == null) return "缺少 description.xml";
            ZipEntry font = z.getEntry("fonts/Roboto-Regular.ttf");
            if (font == null) return "缺少 fonts/Roboto-Regular.ttf";
            if (font.getSize() <= 0) return "字体文件为空";
            // 读 description.xml 确认根元素
            java.io.InputStream in = z.getInputStream(desc);
            byte[] buf = new byte[(int) Math.min(desc.getSize(), 8192)];
            int off = 0;
            try {
                int n;
                while (off < buf.length && (n = in.read(buf, off, buf.length - off)) > 0) off += n;
            } finally {
                in.close();
            }
            String xml = new String(buf, 0, off, "UTF-8");
            if (!xml.contains("<MIUI-Theme>")) return "description.xml 根元素不是 MIUI-Theme";
            if (!xml.contains("<title>")) return "description.xml 缺少 title";
            return null;
        } catch (Exception e) {
            return "校验失败: " + e.getMessage();
        } finally {
            if (z != null) try { z.close(); } catch (Exception ignored) {}
        }
    }
}
