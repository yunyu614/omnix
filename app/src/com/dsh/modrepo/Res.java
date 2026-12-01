package com.dsh.modrepo;

/**
 * 统一返回格式：状态 \u0001 用户信息 \u0001 技术细节 \u0001 错误码
 *
 * 状态只有 ok / err；错误码供前端决定展示方式（提示重试、给出替代方案、跳授权等）。
 * 保留前两段与旧格式兼容：旧代码按 indexOf('\u0001') 切分也能正常工作。
 */
class Res {

    static final String OK = "OK";
    static final String NO_ROOT = "NO_ROOT";          // 没有 root / su 不可用
    static final String NO_PERM = "NO_PERM";          // 有 root 但权限不足
    static final String ROM_BLOCKED = "ROM_BLOCKED";  // ROM 拦截了该操作
    static final String NOT_FOUND = "NOT_FOUND";      // 目标不存在
    static final String TIMEOUT = "TIMEOUT";          // 超时
    static final String UNSUPPORTED = "UNSUPPORTED";  // 后端/环境不支持
    static final String INVALID = "INVALID";          // 参数非法

    static String ok(String msg) { return ok(msg, ""); }

    static String ok(String msg, String detail) {
        return "ok\u0001" + clean(msg) + "\u0001" + clean(detail) + "\u0001" + OK;
    }

    static String err(String code, String msg) { return err(code, msg, ""); }

    static String err(String code, String msg, String detail) {
        return "err\u0001" + clean(msg) + "\u0001" + clean(detail) + "\u0001"
                + (code == null || code.isEmpty() ? UNSUPPORTED : code);
    }

    /** 从命令输出里猜错误码：给 Root/Rom 这类地方兜底用 */
    static String guess(String out) {
        if (out == null) return UNSUPPORTED;
        String l = out.toLowerCase();
        if (l.contains("failed transaction") || l.contains("rom ") ) return ROM_BLOCKED;
        if (l.contains("permission denied") || l.contains("operation not permitted")) return NO_PERM;
        if (l.contains("not found") || l.contains("no such file")) return NOT_FOUND;
        if (l.contains("timeout") || l.contains("timed out")) return TIMEOUT;
        if (l.contains("uid=0") && l.contains("denied")) return NO_ROOT;
        if (l.contains("unknown command") || l.contains("not supported") || l.contains("unsupported"))
            return UNSUPPORTED;
        return UNSUPPORTED;
    }

    private static String clean(String s) {
        return s == null ? "" : s.replace("\u0001", " ").trim();
    }
}
