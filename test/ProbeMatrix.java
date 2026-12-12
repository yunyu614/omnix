import com.dsh.modrepo.download.FirmwareProbe;

/** FirmwareProbe.classify 与 hint 的离线矩阵测试（不发网络请求）。 */
public class ProbeMatrix {
    static int fail = 0;

    public static void main(String[] a) {
        chk("https://x/ota_full.zip", "application/zip", 200, FirmwareProbe.T_OTA_ZIP);
        chk("https://x/payload.bin", "application/octet-stream", 200, FirmwareProbe.T_PAYLOAD);
        chk("https://x/boot.img", "application/octet-stream", 200, FirmwareProbe.T_IMAGE);
        chk("https://x/rom.tgz", "application/x-gzip", 200, FirmwareProbe.T_FASTBOOT);
        chk("https://x/factory_images.zip", "application/zip", 200, FirmwareProbe.T_FACTORY);
        chk("https://x/mod.apk", "application/vnd.android.package-archive", 200, FirmwareProbe.T_APK);
        chk("https://x/download.html", "text/html; charset=utf-8", 200, FirmwareProbe.T_HTML);
        chk("https://x/data.zip", "application/zip", 200, FirmwareProbe.T_ZIP);
        chk("", "text/html", 200, FirmwareProbe.T_HTML);

        // hint 必须区分 Range
        String h1 = FirmwareProbe.hintFor(FirmwareProbe.T_OTA_ZIP, true);
        String h2 = FirmwareProbe.hintFor(FirmwareProbe.T_OTA_ZIP, false);
        ok(!h1.equals(h2), "hint 区分 Range：true=" + h1 + " / false=" + h2);

        // 文件名解析
        ok("boot.img".equals(FirmwareProbe.nameFromUrl("https://a/b/boot.img")), "nameFromUrl");
        ok("x y.zip".equals(FirmwareProbe.nameFromDisposition("attachment; filename=\"x y.zip\"")), "nameFromDisposition");

        // 非 http 拒绝
        FirmwareProbe p = FirmwareProbe.probe("ftp://x/y");
        ok(!p.error.isEmpty(), "非 http 应报错：" + p.error);

        System.out.println(fail == 0 ? "\n全部通过" : "\n失败 " + fail + " 项");
        if (fail > 0) System.exit(1);
    }

    static void chk(String name, String ct, int status, String expect) {
        String got = FirmwareProbe.classify(name, ct, status);
        ok(expect.equals(got), name + " [" + ct + "] → " + got + (expect.equals(got) ? "" : " 期望 " + expect));
    }

    static void ok(boolean c, String msg) {
        System.out.println((c ? "  PASS  " : "  FAIL  ") + msg);
        if (!c) fail++;
    }
}
