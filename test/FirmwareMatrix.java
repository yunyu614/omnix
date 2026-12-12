import com.dsh.modrepo.firmware.FirmwareExtractor;
import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Fastboot/Factory 包解包矩阵：造真实归档，验证列举与提取。 */
public class FirmwareMatrix {
    static int fail = 0;
    public static void main(String[] a) throws Exception {
        File tmp = new File("build/fw-test");
        deleteAll(tmp);
        tmp.mkdirs();

        // 1. zip（Factory）
        File zip = new File(tmp, "factory.zip");
        zip(zip, new String[]{"images/boot.img", "images/init_boot.img", "images/vendor_boot.img", "flash-all.sh"},
                  new int[]{1024, 2048, 512, 64});

        // 2. tar（Fastboot 未压缩）
        File tar = new File(tmp, "rom.tar");
        writeTar(tar, new String[]{"images/boot.img", "images/system.img"}, new int[]{4096, 8192});

        List<FirmwareExtractor.Item> zi = FirmwareExtractor.list(zip);
        ok(zi.size() == 4, "zip 列出 4 项，实际 " + zi.size());
        ok(countImg(zi) == 3, "zip 识别 3 个 .img");

        List<FirmwareExtractor.Item> ti = FirmwareExtractor.list(tar);
        ok(ti.size() == 2, "tar 列出 2 项，实际 " + ti.size());

        // 3. 提取 zip 单个
        File out1 = new File(tmp, "out1");
        List<FirmwareExtractor.Result> r1 = FirmwareExtractor.extract(zip,
                Arrays.asList("images/init_boot.img"), out1);
        ok(r1.size() == 1 && r1.get(0).ok() && r1.get(0).bytes == 2048,
                "zip 提取 init_boot.img 2048B → " + (r1.isEmpty() ? "空" : r1.get(0).bytes + "B " + r1.get(0).error));

        // 4. 提取 tar 单个
        File out2 = new File(tmp, "out2");
        List<FirmwareExtractor.Result> r2 = FirmwareExtractor.extract(tar,
                Arrays.asList("images/system.img"), out2);
        ok(r2.size() == 1 && r2.get(0).ok() && r2.get(0).bytes == 8192,
                "tar 提取 system.img 8192B → " + (r2.isEmpty() ? "空" : r2.get(0).bytes + "B"));

        // 5. 不覆盖已有文件
        List<FirmwareExtractor.Result> r3 = FirmwareExtractor.extract(tar,
                Arrays.asList("images/system.img"), out2);
        ok(r3.size() == 1 && !r3.get(0).ok(), "重复提取被拒绝：" + (r3.isEmpty() ? "" : r3.get(0).error));

        // 6. 不存在的条目
        List<FirmwareExtractor.Result> r4 = FirmwareExtractor.extract(zip,
                Arrays.asList("images/nope.img"), new File(tmp, "out3"));
        ok(r4.size() == 1 && !r4.get(0).ok(), "缺失条目如实报错：" + (r4.isEmpty() ? "" : r4.get(0).error));

        // 7. 空选择必须抛错
        boolean threw = false;
        try { FirmwareExtractor.extract(zip, new ArrayList<String>(), new File(tmp, "out4")); }
        catch (IllegalArgumentException e) { threw = true; }
        ok(threw, "空选择被拒绝");

        // 8. 路径穿越
        ok(TarReader_path("../../etc/passwd").equals("etc/passwd"), "穿越路径归一化：" + TarReader_path("../../etc/passwd"));

        System.out.println(fail == 0 ? "\n全部通过" : "\n失败 " + fail + " 项");
        if (fail > 0) System.exit(1);
    }

    static String TarReader_path(String s) throws Exception {
        Class<?> c = Class.forName("com.dsh.modrepo.firmware.TarReader");
        return (String) c.getMethod("normalize", String.class).invoke(null, s);
    }

    static int countImg(List<FirmwareExtractor.Item> l) {
        int n = 0;
        for (FirmwareExtractor.Item i : l) if (i.image) n++;
        return n;
    }

    static void ok(boolean c, String msg) {
        System.out.println((c ? "  PASS  " : "  FAIL  ") + msg);
        if (!c) fail++;
    }

    static void zip(File f, String[] names, int[] sizes) throws Exception {
        ZipOutputStream z = new ZipOutputStream(new FileOutputStream(f));
        for (int i = 0; i < names.length; i++) {
            z.putNextEntry(new ZipEntry(names[i]));
            z.write(fill(sizes[i]));
            z.closeEntry();
        }
        z.close();
    }

    /** 手写 ustar 头，不依赖系统 tar */
    static void writeTar(File f, String[] names, int[] sizes) throws Exception {
        OutputStream os = new BufferedOutputStream(new FileOutputStream(f));
        for (int i = 0; i < names.length; i++) {
            byte[] hdr = new byte[512];
            put(hdr, 0, names[i], 100);
            put(hdr, 100, "0000644", 8);
            put(hdr, 108, "0000000", 8);
            put(hdr, 116, "0000000", 8);
            put(hdr, 124, String.format("%011o", sizes[i]), 12);
            put(hdr, 136, String.format("%011o", 0), 12);
            put(hdr, 148, "        ", 8);
            hdr[156] = '0';
            put(hdr, 257, "ustar", 6);
            put(hdr, 263, "00", 2);
            // 校验和
            for (int k = 148; k < 156; k++) hdr[k] = ' ';
            int sum = 0;
            for (byte b : hdr) sum += (b & 0xff);
            put(hdr, 148, String.format("%06o", sum) + "\0 ", 8);
            os.write(hdr);
            byte[] body = fill(sizes[i]);
            os.write(body);
            int pad = (512 - (sizes[i] % 512)) % 512;
            if (pad > 0) os.write(new byte[pad]);
        }
        os.write(new byte[1024]);  // 结束标记
        os.close();
    }

    static void put(byte[] b, int off, String s, int len) throws Exception {
        byte[] src = s.getBytes("UTF-8");
        System.arraycopy(src, 0, b, off, Math.min(src.length, len));
    }

    static byte[] fill(int n) {
        byte[] b = new byte[n];
        for (int i = 0; i < n; i++) b[i] = (byte) (i % 251);
        return b;
    }

    static void deleteAll(File f) {
        if (f == null || !f.exists()) return;
        File[] fs = f.listFiles();
        if (fs != null) for (File c : fs) deleteAll(c);
        f.delete();
    }
}
