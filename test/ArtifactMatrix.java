import com.dsh.modrepo.download.Artifact;
import java.io.*;
import java.util.zip.*;

/** Artifact 类型矩阵实测：造真实 ZIP 结构，验证判定结果。 */
public class ArtifactMatrix {
    static int fail = 0;

    public static void main(String[] a) throws Exception {
        File tmp = new File("build/artifact-test");
        tmp.mkdirs();

        // 1. APK
        File apk = mk(tmp, "sample.apk", new String[]{"classes.dex", "AndroidManifest.xml", "res/values.xml"});
        check(apk, Artifact.APK, Artifact.POST_INSTALL_APK);

        // 2. Root 模块
        File mod = mk(tmp, "mod.zip", new String[]{"module.prop", "META-INF/com/google/android/update-binary", "system/bin/foo"});
        check(mod, Artifact.ROOT_MODULE_ZIP, Artifact.POST_INSTALL_MODULE);

        // 3. LSPosed 框架
        File lsp = mk(tmp, "lsp.zip", new String[]{"module.prop", "system/framework/xposed_init"});
        check(lsp, Artifact.LSPOSED_FRAMEWORK_ZIP, Artifact.POST_INSTALL_MODULE);

        // 4. OTA
        File ota = mk(tmp, "ota.zip", new String[]{"payload.bin", "payload_properties.txt", "META-INF/com/android/metadata"});
        check(ota, Artifact.ROM_OTA_ZIP, Artifact.POST_EXTRACT_PAYLOAD);

        // 5. Fastboot ROM
        File fb = mk(tmp, "rom.tgz", new String[]{"images/boot.img", "images/system.img", "flash-all.sh"});
        check(fb, Artifact.FASTBOOT_ROM, Artifact.POST_EXTRACT_IMAGES);

        // 6. 普通 ZIP
        File gen = mk(tmp, "data.zip", new String[]{"a.txt", "b.json"});
        check(gen, Artifact.GENERIC, Artifact.POST_NONE);

        // 7. 按扩展名
        check(new File(tmp, "boot.img"), Artifact.PARTITION_IMAGE, Artifact.POST_SAVE_ONLY, "boot.img");
        check(new File(tmp, "theme.mtz"), Artifact.MTZ, Artifact.POST_IMPORT_THEME, "theme.mtz");

        System.out.println(fail == 0 ? "\n全部通过" : "\n失败 " + fail + " 项");
        if (fail > 0) System.exit(1);
    }

    static void check(File f, String expectType, String expectPost) {
        check(f, expectType, expectPost, f.getName());
    }

    static void check(File f, String expectType, String expectPost, String name) {
        Artifact r = Artifact.inspect(f, name, "");
        boolean ok = expectType.equals(r.type) && expectPost.equals(r.postAction);
        System.out.println((ok ? "  PASS  " : "  FAIL  ") + name
                + " → " + r.type + "/" + r.postAction
                + (ok ? "" : "  (期望 " + expectType + "/" + expectPost + ")")
                + "  [" + r.detail + "]");
        if (!ok) fail++;
    }

    static File mk(File dir, String name, String[] entries) throws Exception {
        File f = new File(dir, name);
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(f))) {
            for (String e : entries) {
                z.putNextEntry(new ZipEntry(e));
                z.write(("x").getBytes());
                z.closeEntry();
            }
        }
        return f;
    }
}
