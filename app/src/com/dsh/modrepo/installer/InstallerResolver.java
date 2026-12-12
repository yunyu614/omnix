package com.dsh.modrepo.installer;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.webkit.MimeTypeMap;

import java.io.File;

/**
 * 安装分流：根据文件类型决定用哪条路径。
 *
 * 判定依据是文件结构（ZIP 里有 module.prop / description.xml），
 * 不是文件名里有没有 "lsposed"。
 */
public final class InstallerResolver {

    public static final String KIND_APK = "apk";
    public static final String KIND_MODULE = "module";
    public static final String KIND_MTZ = "mtz";
    public static final String KIND_ZIP = "zip";
    public static final String KIND_OTHER = "other";

    private InstallerResolver() {}

    /** 判断文件类型 */
    public static String kind(File f) {
        if (f == null || !f.isFile()) return KIND_OTHER;
        String n = f.getName().toLowerCase();
        if (n.endsWith(".apk")) return KIND_APK;
        if (n.endsWith(".mtz")) return KIND_MTZ;
        if (n.endsWith(".zip")) {
            // 用 ApkInstaller.classify 的 ZIP 结构判断
            String c = ApkInstaller.classify(f);
            if (KIND_MODULE.equals(c) || KIND_MTZ.equals(c)) return c;
            return KIND_ZIP;
        }
        return KIND_OTHER;
    }

    /**
     * 打开文件（非安装路径）：交给系统选择器。
     *
     * @return null 成功；非 null 失败原因
     */
    public static String openWith(Activity act, File f) {
        if (act == null || f == null || !f.isFile()) return "文件不存在";
        Uri uri = FileProviderCompat.stage(act, f, f.getName());
        if (uri == null) return "准备共享文件失败";
        String ext = "";
        int i = f.getName().lastIndexOf('.');
        if (i >= 0) ext = f.getName().substring(i + 1).toLowerCase();
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        if (mime == null) mime = "application/octet-stream";
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri, mime);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            act.startActivity(intent);
            return null;
        } catch (Exception e) {
            return "没有能打开该文件的应用: " + e.getMessage();
        }
    }

    /**
     * 打开 MTZ 主题包：优先用小米主题应用。
     * 拿不到对应 Activity 就退回系统选择器。
     */
    public static String importMtz(Activity act, File f) {
        if (act == null || f == null || !f.isFile()) return "文件不存在";
        Uri uri = FileProviderCompat.stage(act, f, f.getName());
        if (uri == null) return "准备共享文件失败";

        // 小米主题应用的常见入口
        String[][] targets = {
                {"com.android.thememanager", "com.android.thememanager.ThemeResourceTabActivity"},
                {"com.android.thememanager", "com.android.thememanager.ThemeZipFileViewActivity"},
        };
        for (String[] t : targets) {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, "application/zip");
            i.setClassName(t[0], t[1]);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                act.startActivity(i);
                return null;
            } catch (Exception ignored) {
                // 试下一个
            }
        }
        // 退回系统选择器
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(uri, "application/zip");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        i.putExtra(Intent.EXTRA_TITLE, "选择主题应用导入");
        try {
            act.startActivity(Intent.createChooser(i, "导入主题"));
            return null;
        } catch (Exception e) {
            return "没有能导入 MTZ 的应用: " + e.getMessage();
        }
    }

    /** 给 UI 用的动作名（下载完成后按钮显示什么） */
    public static String actionLabel(String kind) {
        if (KIND_APK.equals(kind)) return "安装";
        if (KIND_MODULE.equals(kind)) return "安装模块";
        if (KIND_MTZ.equals(kind)) return "导入主题";
        if (KIND_ZIP.equals(kind)) return "打开";
        return "打开";
    }
}
