package com.dsh.modrepo.installer;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.HashMap;
import java.util.Map;

/**
 * 轻量 FileProvider 替代实现。
 *
 * 项目不引 androidx.core，所以自己实现一个最小可用的 ContentProvider：
 * 只把「应用私有缓存目录下的文件」暴露成 content:// URI，供系统安装器/分享目标读取。
 *
 * 安全边界：
 * - 只接受 {@link #ROOT_BASE} 下的真实文件；
 * - 解析后做 canonical path 前缀校验，挡掉 ../ 穿越和符号链接逃逸；
 * - 只读（openFile 返回 MODE_READ_ONLY）。
 */
public class FileProviderCompat extends ContentProvider {

    /** authority，需与 AndroidManifest 中一致 */
    public static final String AUTHORITY = "com.dsh.modrepo.files";

    /** 暴露根目录：应用私有 cache/share */
    public static final String ROOT_BASE = "omnix-share";

    private static final Map<String, String> MIME = new HashMap<String, String>();

    static {
        MIME.put("apk", "application/vnd.android.package-archive");
        MIME.put("zip", "application/zip");
        MIME.put("mtz", "application/zip");
        MIME.put("ttf", "font/ttf");
        MIME.put("otf", "font/otf");
        MIME.put("bin", "application/octet-stream");
        MIME.put("img", "application/octet-stream");
        MIME.put("txt", "text/plain");
        MIME.put("jpg", "image/jpeg");
        MIME.put("png", "image/png");
    }

    /** 取暴露根目录（会自动创建） */
    public static File root(Context ctx) {
        File d = new File(ctx.getCacheDir(), ROOT_BASE);
        if (!d.exists() && !d.mkdirs()) {
            // 建不出来就让上层报错，不静默继续
            return d;
        }
        return d;
    }

    /** 把私有文件登记到暴露目录，返回可分享 URI；文件不存在或超界返回 null */
    public static Uri uriFor(Context ctx, File f) {
        if (f == null || !f.isFile()) return null;
        try {
            File root = root(ctx).getCanonicalFile();
            File target = f.getCanonicalFile();
            String rootPath = root.getAbsolutePath();
            String p = target.getAbsolutePath();
            if (!p.startsWith(rootPath + File.separator)) return null;
            String rel = p.substring(rootPath.length() + 1);
            // 逐段校验，拒绝空段、. 和 ..
            for (String seg : rel.split("/")) {
                if (seg.length() == 0 || ".".equals(seg) || "..".equals(seg)) return null;
            }
            return Uri.parse("content://" + AUTHORITY + "/" + Uri.encode(rel, "/"));
        } catch (Exception e) {
            return null;
        }
    }

    /** 把外部文件复制/移动到暴露目录，返回 URI。同目录已存在同名且大小一致则复用 */
    public static Uri stage(Context ctx, File src, String name) {
        if (src == null || !src.isFile()) return null;
        if (name == null || name.length() == 0) name = src.getName();
        // 文件名清洗：去掉路径分隔符和 ..，只留基本名
        name = name.replace('\\', '_').replace('/', '_');
        if (name.contains("..")) name = name.replace("..", "_");
        File dst = new File(root(ctx), name);
        try {
            if (!dst.exists() || dst.length() != src.length()) {
                java.io.FileInputStream in = new java.io.FileInputStream(src);
                java.io.FileOutputStream out = new java.io.FileOutputStream(dst);
                try {
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                } finally {
                    try { in.close(); } catch (Exception ignored) {}
                    try { out.close(); } catch (Exception ignored) {}
                }
            }
            return uriFor(ctx, dst);
        } catch (Exception e) {
            return null;
        }
    }

    /** 从 content URI 反解 File；越界返回 null */
    public static File fileFor(Context ctx, Uri uri) {
        if (uri == null || !AUTHORITY.equals(uri.getAuthority())) return null;
        String rel = uri.getPath();
        if (rel == null) return null;
        while (rel.startsWith("/")) rel = rel.substring(1);
        if (rel.length() == 0) return null;
        for (String seg : rel.split("/")) {
            if (seg.length() == 0 || ".".equals(seg) || "..".equals(seg)) return null;
        }
        try {
            File root = root(ctx).getCanonicalFile();
            File f = new File(root, rel).getCanonicalFile();
            if (!f.getAbsolutePath().startsWith(root.getAbsolutePath() + File.separator)) return null;
            return f.isFile() ? f : null;
        } catch (Exception e) {
            return null;
        }
    }

    static String ext(String name) {
        int i = name.lastIndexOf('.');
        return i < 0 ? "" : name.substring(i + 1).toLowerCase();
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public String getType(Uri uri) {
        File f = fileFor(getContext(), uri);
        if (f == null) return "application/octet-stream";
        String e = ext(f.getName());
        String m = MIME.get(e);
        if (m != null) return m;
        String sys = MimeTypeMap.getSingleton().getMimeTypeFromExtension(e);
        return sys == null ? "application/octet-stream" : sys;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        File f = fileFor(getContext(), uri);
        if (f == null) return null;
        String[] cols = projection != null ? projection
                : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor c = new MatrixCursor(cols, 1);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = f.getName();
            else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = f.length();
            else row[i] = null;
        }
        c.addRow(row);
        return c;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File f = fileFor(getContext(), uri);
        if (f == null) throw new FileNotFoundException("不在共享目录内: " + uri);
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
