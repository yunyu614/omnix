package com.dsh.modrepo.download;

import java.io.File;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 下载产物的类型识别与后续动作决策。
 *
 * 两条路径：
 *   1. 下载前：只看文件名/URL，给出"预期类型"，用于 UI 提示，不用于决定行为。
 *   2. 下载后：读真实文件（ZIP 中央目录 / 魔数），给出确定类型。
 *
 * 原则（交接单 4.1）：下载完成永远不默认安装。类型只决定"可以做什么"，
 * 具体动作必须由用户再点一次并确认。
 */
public final class Artifact {

    // 类型常量
    public static final String APK = "apk";
    public static final String SPLIT_APK = "split_apk";
    public static final String ROOT_MODULE_ZIP = "root_module_zip";
    public static final String LSPOSED_PLUGIN_APK = "lsposed_plugin_apk";
    public static final String LSPOSED_FRAMEWORK_ZIP = "lsposed_framework_zip";
    public static final String ROM_OTA_ZIP = "rom_ota_zip";
    public static final String FASTBOOT_ROM = "fastboot_rom";
    public static final String PAYLOAD_BIN = "payload_bin";
    public static final String PARTITION_IMAGE = "partition_image";
    public static final String MTZ = "mtz";
    public static final String GENERIC = "generic";

    // 后续动作
    public static final String POST_NONE = "none";
    public static final String POST_INSTALL_APK = "install_apk";       // 需用户确认
    public static final String POST_INSTALL_MODULE = "install_module"; // 需用户确认
    public static final String POST_EXTRACT_PAYLOAD = "extract_payload";
    public static final String POST_EXTRACT_IMAGES = "extract_images";
    public static final String POST_SAVE_ONLY = "save_only";
    public static final String POST_IMPORT_THEME = "import_theme";

    public String type = GENERIC;
    public String postAction = POST_NONE;
    public String detail = "";      // 供 UI 展示的判断依据
    public boolean certain;         // 是否读取了真实文件

    private Artifact() {}

    /** 只看名字的粗判（下载前提示用） */
    public static Artifact fromName(String name, String url) {
        Artifact a = new Artifact();
        String n = (name == null ? "" : name).toLowerCase();
        String u = (url == null ? "" : url).toLowerCase();
        String probe = n.isEmpty() ? u : n;

        if (probe.endsWith(".mtz")) {
            a.type = MTZ;
            a.postAction = POST_IMPORT_THEME;
            a.detail = "小米主题包";
        } else if (probe.endsWith(".apks") || probe.endsWith(".apkm") || probe.endsWith(".xapk")) {
            a.type = SPLIT_APK;
            a.postAction = POST_INSTALL_APK;
            a.detail = "拆分 APK 包";
        } else if (probe.endsWith(".apk")) {
            a.type = APK;
            a.postAction = POST_INSTALL_APK;
            a.detail = "应用安装包";
        } else if (probe.endsWith(".img")) {
            a.type = PARTITION_IMAGE;
            a.postAction = POST_SAVE_ONLY;
            a.detail = "分区镜像";
        } else if (probe.endsWith("payload.bin") || probe.endsWith(".payload")) {
            a.type = PAYLOAD_BIN;
            a.postAction = POST_EXTRACT_PAYLOAD;
            a.detail = "OTA payload";
        } else if (probe.endsWith(".tar.gz") || probe.endsWith(".tgz") || probe.endsWith(".tar")) {
            a.type = FASTBOOT_ROM;
            a.postAction = POST_EXTRACT_IMAGES;
            a.detail = "Fastboot ROM 包";
        } else if (probe.endsWith(".zip")) {
            a.type = GENERIC;
            a.postAction = POST_NONE;
            a.detail = "ZIP（下载后判定结构）";
        }
        return a;
    }

    /** 读真实文件判定。失败时退回粗判结果。 */
    public static Artifact inspect(File f, String fallbackName, String fallbackUrl) {
        if (f == null || !f.exists() || !f.isFile()) {
            return fromName(fallbackName, fallbackUrl);
        }
        String lower = f.getName().toLowerCase();

        // 1. 非 ZIP 的直接按扩展名/魔数
        if (lower.endsWith(".img")) return of(PARTITION_IMAGE, POST_SAVE_ONLY, "分区镜像（按扩展名）");
        if (lower.endsWith(".mtz")) return of(MTZ, POST_IMPORT_THEME, "主题包（按扩展名）");
        if (lower.endsWith(".bin")) return of(PAYLOAD_BIN, POST_EXTRACT_PAYLOAD, "payload（按扩展名）");
        if (lower.endsWith(".tgz") || lower.endsWith(".tar.gz")) {
            return of(FASTBOOT_ROM, POST_EXTRACT_IMAGES, "Fastboot ROM（按扩展名）");
        }

        // 2. ZIP 系：读中央目录
        if (looksLikeZip(f)) {
            return inspectZip(f);
        }

        // 3. 裸 ELF / 其他
        if (looksLikeElf(f)) return of(GENERIC, POST_NONE, "ELF 二进制");
        return fromName(fallbackName, fallbackUrl);
    }

    private static Artifact of(String type, String post, String detail) {
        Artifact a = new Artifact();
        a.type = type;
        a.postAction = post;
        a.detail = detail;
        a.certain = true;
        return a;
    }

    private static Artifact inspectZip(File f) {
        ZipFile zf = null;
        try {
            zf = new ZipFile(f);
            boolean hasModuleProp = false;
            boolean hasUpdateBinary = false;
            boolean hasPayload = false;
            boolean hasImagesDir = false;
            boolean hasXposedInit = false;
            boolean hasClassesDex = false;
            boolean hasAndroidManifest = false;
            int imgCount = 0;
            int entries = 0;

            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                String n = e.getName();
                entries++;
                if ("module.prop".equals(n)) hasModuleProp = true;
                else if (n.startsWith("META-INF/com/google/android/update-binary")
                        || n.startsWith("META-INF/com/google/android/updater-script")) hasUpdateBinary = true;
                else if (n.equals("payload.bin") || n.endsWith("/payload.bin")) hasPayload = true;
                else if (n.equals("images/") || n.startsWith("images/")) hasImagesDir = true;
                else if (n.endsWith("xposed_init")) hasXposedInit = true;
                else if (n.equals("classes.dex")) hasClassesDex = true;
                else if (n.equals("AndroidManifest.xml")) hasAndroidManifest = true;
                if (n.toLowerCase().endsWith(".img")) imgCount++;
            }

            // APK：顶层有 classes.dex + AndroidManifest.xml
            if (hasClassesDex && hasAndroidManifest) {
                return of(APK, POST_INSTALL_APK, "ZIP 内含 classes.dex + AndroidManifest.xml（APK）");
            }
            // Root 模块：module.prop（Magisk/KernelSU 规范）
            if (hasModuleProp) {
                if (hasXposedInit) return of(LSPOSED_FRAMEWORK_ZIP, POST_INSTALL_MODULE, "含 module.prop + xposed_init（LSPosed 框架）");
                return of(ROOT_MODULE_ZIP, POST_INSTALL_MODULE, "含 module.prop（Root 模块）");
            }
            // 老式刷机包
            if (hasUpdateBinary) {
                return of(ROOT_MODULE_ZIP, POST_INSTALL_MODULE, "含 META-INF update-binary（刷机包）");
            }
            // OTA：含 payload.bin
            if (hasPayload) {
                return of(ROM_OTA_ZIP, POST_EXTRACT_PAYLOAD, "含 payload.bin（OTA 包）");
            }
            // Fastboot ROM：含 images/ 或多个 .img
            if (hasImagesDir || imgCount >= 2) {
                return of(FASTBOOT_ROM, POST_EXTRACT_IMAGES, "含 images/ 或 " + imgCount + " 个 .img（Fastboot ROM）");
            }
            return of(GENERIC, POST_NONE, "普通 ZIP（" + entries + " 个条目）");
        } catch (Throwable t) {
            Artifact a = new Artifact();
            a.type = GENERIC;
            a.postAction = POST_NONE;
            a.detail = "读取 ZIP 失败：" + t.getClass().getSimpleName();
            a.certain = false;
            return a;
        } finally {
            if (zf != null) try { zf.close(); } catch (Throwable ignored) { }
        }
    }

    private static boolean looksLikeZip(File f) {
        try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
            byte[] b = new byte[4];
            if (in.read(b) < 4) return false;
            return b[0] == 'P' && b[1] == 'K'
                    && ((b[2] == 3 && b[3] == 4) || (b[2] == 5 && b[3] == 6) || (b[2] == 7 && b[3] == 8));
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean looksLikeElf(File f) {
        try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
            byte[] b = new byte[4];
            if (in.read(b) < 4) return false;
            return b[0] == 0x7f && b[1] == 'E' && b[2] == 'L' && b[3] == 'F';
        } catch (Throwable t) {
            return false;
        }
    }

    /** 给人看的一句话动作提示 */
    public static String actionHint(String type) {
        if (type == null) return "保存";
        switch (type) {
            case APK:
            case SPLIT_APK:
            case LSPOSED_PLUGIN_APK:
                return "可安装应用";
            case ROOT_MODULE_ZIP:
            case LSPOSED_FRAMEWORK_ZIP:
                return "可安装为 Root 模块（需确认）";
            case ROM_OTA_ZIP:
                return "可提取分区（OTA）";
            case FASTBOOT_ROM:
                return "可提取镜像（Fastboot）";
            case PAYLOAD_BIN:
                return "可解析分区";
            case PARTITION_IMAGE:
                return "可保存 / 分享，不会自动刷写";
            case MTZ:
                return "可保存 / 导入主题";
            default:
                return "仅保存 / 分享";
        }
    }
}
