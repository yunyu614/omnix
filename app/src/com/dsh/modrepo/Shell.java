package com.dsh.modrepo;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 统一命令执行层。
 *
 * 旧实现把「退出码」编码进输出（echo "__RC=$?"），每个调用点各自解析，
 * 既容易漏解析，也会把标记串混进给用户看的日志。这里直接用进程退出码，
 * 并把三件事收口：
 *   1. su 串行队列 —— 避免 KernelSU 授权弹窗风暴与 /data/adb 并发抖动；
 *   2. 超时 —— 任何命令都不会把调用线程永久挂住；
 *   3. 输出上限 —— 大日志截断，避免一次 dumpsys 撑爆内存。
 */
final class Shell {

    /** 逐行回调（安装脚本的实时输出） */
    interface Sink { void line(String s); }

    /** 正在跑的流式命令，用于「取消安装」 */
    private static volatile Process ACTIVE = null;
    private static volatile boolean CANCELLED = false;

    /** 一次命令的结果 */
    static final class Run {
        final String out;
        final int rc;
        final boolean timeout;

        Run(String out, int rc, boolean timeout) {
            this.out = out;
            this.rc = rc;
            this.timeout = timeout;
        }

        boolean ok() { return !timeout && rc == 0; }

        /** 输出是否包含某段文字（忽略大小写） */
        boolean has(String s) { return out != null && out.toLowerCase().contains(s.toLowerCase()); }
    }

    private static final int OUT_CAP = 262144;          // 256 KB
    private static final int SH_TIMEOUT = 8000;
    private static final int SU_TIMEOUT = 20000;

    private static final ExecutorService SU_QUEUE =
            Executors.newSingleThreadExecutor(named("omnix-su"));
    private static final AtomicLong LAST_SU = new AtomicLong();
    private static final ThreadLocal<Boolean> IN_QUEUE = new ThreadLocal<Boolean>();

    private Shell() {}

    private static ThreadFactory named(final String n) {
        return new ThreadFactory() {
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, n);
                t.setDaemon(true);
                return t;
            }
        };
    }

    /* ---------------- 对外入口 ---------------- */

    /** 普通 shell（应用自身身份） */
    static Run sh(String cmd) {
        return exec(new String[]{"sh", "-c", cmd}, SH_TIMEOUT);
    }

    /** root shell，默认 20s */
    static Run su(String cmd) {
        return su(cmd, SU_TIMEOUT);
    }

    /**
     * root shell，指定超时。调用会排进单线程队列串行执行；
     * 队列内部再次调用（理论上不该发生）直接执行，避免自锁。
     */
    static Run su(final String cmd, final int timeoutMs) {
        if (Boolean.TRUE.equals(IN_QUEUE.get())) return exec(new String[]{"su", "-c", cmd}, timeoutMs);
        Future<Run> f = SU_QUEUE.submit(new Callable<Run>() {
            public Run call() {
                long gap = 50 - (System.currentTimeMillis() - LAST_SU.get());
                if (gap > 0) {
                    try { Thread.sleep(gap); } catch (InterruptedException ignored) {}
                }
                LAST_SU.set(System.currentTimeMillis());
                IN_QUEUE.set(Boolean.TRUE);
                try { return exec(new String[]{"su", "-c", cmd}, timeoutMs); }
                finally { IN_QUEUE.set(Boolean.FALSE); }
            }
        });
        try {
            return f.get(timeoutMs + 4000L, TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            f.cancel(true);
            return new Run("", -1, true);
        }
    }

    /** 只要输出的简写 */
    static String suOut(String cmd) { return su(cmd).out; }

    /** 是否已拿到 uid 0（带 5 秒上限，避免授权弹窗卡住启动） */
    static boolean isRoot() {
        Run r = su("id -u", 5000);
        return r.out != null && r.out.trim().startsWith("0");
    }

    /* ---------------- 实现 ---------------- */

    /**
     * 流式执行：不排队，直接跑（安装可能要几分钟，不能把 su 队列占死）。
     * 每读到一行就回调 sink，同时累积完整输出作为返回值。
     */
    static Run suStream(final String cmd, final int timeoutMs, final Sink sink) {
        CANCELLED = false;
        return exec(new String[]{"su", "-c", cmd}, timeoutMs, sink);
    }

    /** 上一次流式命令是否被用户取消（读一次即清） */
    static boolean consumeCancelled() {
        boolean c = CANCELLED;
        CANCELLED = false;
        return c;
    }

    /** 取消当前流式命令（音量键模块装到一半想退出时用） */
    static void cancelActive() {
        CANCELLED = true;
        Process p = ACTIVE;
        ACTIVE = null;
        if (p != null) {
            try { p.destroy(); } catch (Exception ignored) {}
        }
    }

    private static Run exec(String[] argv, final int timeoutMs) {
        return exec(argv, timeoutMs, null);
    }

    private static Run exec(String[] argv, final int timeoutMs, final Sink sink) {
        Process p = null;
        final StringBuilder sb = new StringBuilder();
        try {
            p = new ProcessBuilder(argv).redirectErrorStream(true).start();
            if (sink != null) ACTIVE = p;
            final Process fp = p;
            Thread reader = new Thread(new Runnable() {
                public void run() {
                    BufferedReader r = null;
                    try {
                        r = new BufferedReader(new InputStreamReader(fp.getInputStream()));
                        String line;
                        while ((line = r.readLine()) != null) {
                            sb.append(line).append('\n');
                            if (sink != null) {
                                try { sink.line(line); } catch (Exception ignored) {}
                            }
                            if (sb.length() > OUT_CAP) break;
                        }
                    } catch (Exception ignored) {
                    } finally {
                        if (r != null) try { r.close(); } catch (Exception ignored) {}
                    }
                }
            }, "omnix-reader");
            reader.setDaemon(true);
            reader.start();

            long deadline = System.currentTimeMillis() + timeoutMs;
            while (System.currentTimeMillis() < deadline) {
                try {
                    int rc = fp.exitValue();
                    reader.join(500);
                    return new Run(sb.toString().trim(), rc, false);
                } catch (IllegalThreadStateException running) {
                    Thread.sleep(30);
                }
            }
            try { fp.destroy(); } catch (Exception ignored) {}
            reader.join(300);
            return new Run(sb.toString().trim(), -1, true);
        } catch (Exception e) {
            return new Run("", -1, false);
        } finally {
            if (sink != null && ACTIVE == p) ACTIVE = null;
            if (p != null) try { p.destroy(); } catch (Exception ignored) {}
        }
    }

    /** 把值安全地放进单引号 shell 字符串 */
    static String q(String s) {
        return "'" + (s == null ? "" : s.replace("'", "'\\''")) + "'";
    }
}
