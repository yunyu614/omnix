package com.dsh.modrepo;

import android.app.Activity;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Root 管理器能力模型。
 *
 * 交接单 3.1 要求：统一定义能力接口，不在 UI 和业务代码里散落管理器名称判断。
 *
 * 这里的做法是「先证据、后能力」：
 *   1. 找 installler 二进制（magisk / ksud / apd），读它的版本输出；
 *   2. 用真实文件系统检查模块目录；
 *   3. 每个能力都要有一条证据，做不到就写进 unsupported 并给出原因。
 *
 * 绝不根据"检测到管理器名字"就推断它支持安装 / 开关 / 卸载。
 */
final class RootCaps {

    static final class Caps {
        String manager = "";        // 展示名
        String pkg = "";            // 包名（探测到才有）
        String version = "";        // 管理器版本
        String installer = "";      // magisk / ksud / apd / 空
        String moduleDir = "";      // 实际存在的模块目录
        String mountBackend = "";   // magic / overlay / hybrid / 未知

        boolean shell;              // 能拿到 root shell
        boolean list;               // 能列模块
        boolean install;            // 能装模块
        boolean toggle;             // 能启停
        boolean uninstall;          // 能卸载
        boolean directModuleDir;    // 模块目录可直接读写（不需要管理器 API）

        List<String> unsupported = new ArrayList<String>();
        List<String> evidence = new ArrayList<String>();
    }

    private RootCaps() {}

    static Caps detect(Activity a) {
        Caps c = new Caps();
        c.shell = Shell.isRoot();
        c.evidence.add("root shell: " + (c.shell ? "ok" : "不可用"));

        // 1. 管理器身份（来自已安装包名，只用于展示）
        if (a != null) {
            for (String[] m : Root.MANAGERS) {
                String v = Env.version(a, m[1]);
                if (!v.isEmpty()) {
                    c.manager = m[0];
                    c.pkg = m[1];
                    c.version = v;
                    c.evidence.add("包 " + m[1] + " v" + v);
                    break;
                }
            }
        }
        if (c.manager.isEmpty()) {
            c.manager = c.shell ? "未知实现" : "无";
            c.unsupported.add("未通过包名识别管理器");
        }

        // 2. installer 二进制：逐个试，谁有版本输出谁是后端
        String[][] installers = {
                {"magisk", "magisk -v"},
                {"ksud", "ksud -V"},
                {"apd", "apd -V"},
                {"ksud", "/data/adb/ksud -V"},
                {"apd", "/data/adb/apd -V"},
        };
        for (String[] b : installers) {
            if (!c.shell) break;
            String out = Shell.suOut(b[1]).trim();
            if (!out.isEmpty() && !out.toLowerCase().contains("not found")
                    && !out.toLowerCase().contains("permission denied")) {
                if (c.installer.isEmpty()) {
                    c.installer = b[0].replace("/data/adb/", "");
                    c.install = true;
                    c.evidence.add("installer " + b[0] + " → " + firstLine(out));
                }
            }
        }
        if (c.installer.isEmpty()) c.unsupported.add("未找到可用的模块安装命令（magisk/ksud/apd）");

        // 3. 模块目录
        String[] dirs = {"/data/adb/modules", "/data/adb/modules_update", "/data/adb/ksu/modules"};
        for (String d : dirs) {
            if (!c.shell) break;
            String r = Shell.suOut("test -d " + d + " && echo yes || echo no").trim();
            if ("yes".equals(r)) {
                c.moduleDir = d;
                c.list = true;
                c.evidence.add("模块目录 " + d);
                break;
            }
        }
        if (c.moduleDir.isEmpty()) {
            c.unsupported.add("模块目录不存在");
            c.list = false;
        }

        // 4. 直接读写能力（决定能否不经管理器 API 启停 / 卸载）
        if (!c.moduleDir.isEmpty()) {
            c.directModuleDir = "yes".equals(Shell.suOut(
                    "test -w " + c.moduleDir + " && echo yes || echo no").trim());
            c.toggle = c.directModuleDir;
            c.uninstall = c.directModuleDir;
            if (!c.directModuleDir) {
                c.unsupported.add("模块目录不可写，启停/卸载需要管理器 API");
            }
        } else {
            c.toggle = false;
            c.uninstall = false;
        }

        // 5. 挂载后端
        if (c.shell) {
            String mb = Shell.suOut("cat /data/adb/modules/hybrid_mount/module.prop 2>/dev/null | grep -m1 name=").trim();
            if (!mb.isEmpty()) c.mountBackend = "hybrid";
            else if (!Shell.suOut("ls /data/adb/modules 2>/dev/null").trim().isEmpty()) c.mountBackend = "magic";
            else c.mountBackend = "未知";
        }

        // 6. 与包名不一致时如实标注
        if (!c.manager.isEmpty() && c.installer.isEmpty()) {
            c.evidence.add("检测到管理器包但无可执行 installer，可能被 SELinux 或权限阻断");
        }
        return c;
    }

    static String json(Activity a) {
        Caps c = detect(a);
        JSONObject o = new JSONObject();
        try {
            o.put("manager", c.manager);
            o.put("pkg", c.pkg);
            o.put("version", c.version);
            o.put("installer", c.installer);
            o.put("moduleDir", c.moduleDir);
            o.put("mountBackend", c.mountBackend);
            o.put("shell", c.shell);
            o.put("list", c.list);
            o.put("install", c.install);
            o.put("toggle", c.toggle);
            o.put("uninstall", c.uninstall);
            o.put("directModuleDir", c.directModuleDir);
            o.put("unsupported", toArr(c.unsupported));
            o.put("evidence", toArr(c.evidence));
        } catch (Throwable ignored) { }
        return o.toString();
    }

    private static JSONArray toArr(List<String> l) {
        JSONArray arr = new JSONArray();
        for (String s : l) arr.put(s);
        return arr;
    }

    private static String firstLine(String s) {
        if (s == null) return "";
        int i = s.indexOf('\n');
        return (i < 0 ? s : s.substring(0, i)).trim();
    }
}
