package com.dsh.modrepo.installer;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import java.io.File;
import java.util.zip.ZipFile;

/**
 * 安装结果验证。
 *
 * 原则：shell 返回 0 不算成功，必须能查到包/模块目录才算。
 */
public final class InstallVerifier {

    private InstallVerifier() {}

    /**
     * APK 是否真的装上了。
     *
     * @param pkg 期望的包名，从 APK 里读出来的
     * @return 已安装返回 null，否则返回原因
     */
    public static String verifyApk(Context ctx, String pkg) {
        if (pkg == null || pkg.length() == 0) return "无法确定包名";
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(pkg, 0);
            if (pi == null) return "包管理器查不到 " + pkg;
            return null;
        } catch (PackageManager.NameNotFoundException e) {
            return "系统里没有安装 " + pkg;
        }
    }

    /**
     * 从 APK 文件里读包名（不安装）。
     * 用 PackageManager.getPackageArchiveInfo，Android 原生能力，不需要额外依赖。
     */
    public static String packageNameOf(Context ctx, File apk) {
        if (apk == null || !apk.isFile()) return null;
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageArchiveInfo(
                    apk.getAbsolutePath(), 0);
            return pi == null ? null : pi.packageName;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 验证 Root 模块是否真的装上了。
     *
     * @param moduleId 从 module.prop 里读出的 id
     * @return 已安装返回 null，否则返回原因
     */
    public static String verifyModule(String moduleDir, String moduleId) {
        if (moduleId == null || moduleId.length() == 0) return "无法确定模块 ID";
        String base = moduleDir == null ? "/data/adb/modules" : moduleDir;
        File d = new File(base, moduleId);
        if (!d.isDirectory()) return "模块目录不存在: " + d.getAbsolutePath();
        File prop = new File(d, "module.prop");
        if (!prop.isFile()) return "模块目录里没有 module.prop";
        String id = moduleIdOf(prop);
        if (id == null || !id.equals(moduleId)) {
            return "module.prop 里的 id 与目录名不一致";
        }
        File disable = new File(d, "disable");
        if (disable.exists()) return "模块已安装但被禁用";
        return null;
    }

    /** 读 module.prop 里的 id= 行 */
    public static String moduleIdOf(File moduleProp) {
        if (moduleProp == null || !moduleProp.isFile()) return null;
        try {
            java.io.BufferedReader r = new java.io.BufferedReader(
                    new java.io.InputStreamReader(new java.io.FileInputStream(moduleProp), "UTF-8"));
            try {
                String line;
                while ((line = r.readLine()) != null) {
                    line = line.trim();
                    if (line.startsWith("id=")) return line.substring(3).trim();
                }
            } finally {
                r.close();
            }
        } catch (Exception ignored) {}
        return null;
    }

    /** ZIP 是否有合法模块结构（module.prop 存在且能读出 id） */
    public static String checkModuleZip(File zip) {
        if (zip == null || !zip.isFile()) return "文件不存在";
        ZipFile z = null;
        try {
            z = new ZipFile(zip);
            java.util.zip.ZipEntry e = z.getEntry("module.prop");
            if (e == null) return "ZIP 里没有 module.prop，不是合法模块";
            // 读 module.prop 内容判断 id
            java.io.InputStream in = z.getInputStream(e);
            try {
                java.io.BufferedReader r = new java.io.BufferedReader(
                        new java.io.InputStreamReader(in, "UTF-8"));
                String line;
                boolean hasId = false;
                boolean hasName = false;
                while ((line = r.readLine()) != null) {
                    line = line.trim();
                    if (line.startsWith("id=") && line.length() > 3) hasId = true;
                    if (line.startsWith("name=") && line.length() > 5) hasName = true;
                }
                if (!hasId) return "module.prop 缺少 id";
                if (!hasName) return "module.prop 缺少 name";
            } finally {
                in.close();
            }
            return null;
        } catch (Exception e) {
            return "读取 ZIP 失败: " + e.getMessage();
        } finally {
            if (z != null) try { z.close(); } catch (Exception ignored) {}
        }
    }
}
