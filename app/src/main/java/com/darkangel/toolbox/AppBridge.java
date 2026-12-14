package com.darkangel.toolbox;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.widget.Toast;

import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import rikka.shizuku.Shizuku;

/**
 * Exposed to the page as window.DarkAngelBridge.
 * - shizukuStatus / requestShizukuPermission : checks Shizuku
 * - exists / writeFile : replace the game's the_inventory / active_companions through Shizuku
 * - saveDownload : saves normal downloads into Downloads/DarkAngel
 */
public class AppBridge {
    private static final String PKG = "com.abstractsoft.hybridanimals";
    private static final String SHIZUKU_PKG = "moe.shizuku.privileged.api";
    private static final int REQUEST_CODE = 4242;
    private static final String BACKUP_DIR = "/sdcard/Download/DarkAngel/backups";

    /** The ONLY files this bridge is allowed to touch. */
    private static final Pattern ALLOWED = Pattern.compile(
            "^/storage/emulated/0/Android/data/com\\.abstractsoft\\.hybridanimals/files/(Slot[0-2])/(the_inventory|active_companions)$");

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());

    public AppBridge(Context ctx) {
        this.ctx = ctx.getApplicationContext();
    }

    /* ---------------- Shizuku status ---------------- */

    @JavascriptInterface
    public String shizukuStatus() {
        try {
            if (Shizuku.pingBinder()) {
                if (Shizuku.isPreV11()) return "not_running";
                return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
                        ? "ready" : "no_permission";
            }
            return isShizukuInstalled() ? "not_running" : "not_installed";
        } catch (Throwable t) {
            return "not_running";
        }
    }

    @JavascriptInterface
    public String requestShizukuPermission() {
        try {
            if (!Shizuku.pingBinder()) return "not_running";
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) return "ready";
            if (Shizuku.shouldShowRequestPermissionRationale()) return "denied";
            main.post(new Runnable() {
                @Override public void run() {
                    try { Shizuku.requestPermission(REQUEST_CODE); } catch (Throwable ignored) { }
                }
            });
            return "requested";
        } catch (Throwable t) {
            return "error";
        }
    }

    private boolean isShizukuInstalled() {
        try {
            ctx.getPackageManager().getPackageInfo(SHIZUKU_PKG, 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean ready() {
        return "ready".equals(shizukuStatus());
    }

    /* ---------------- game files (through Shizuku) ---------------- */

    @JavascriptInterface
    public String exists(String path) {
        try {
            if (path == null || !ALLOWED.matcher(path).matches()) return "false";
            if (!ready()) return "false";
            Result r = exec("[ -f '" + path + "' ] && echo yes", null);
            return (r.code == 0 && r.out.contains("yes")) ? "true" : "false";
        } catch (Throwable t) {
            return "false";
        }
    }

    /** Replaces the game's file with the given bytes. Returns "ok" or "error: ...". */
    @JavascriptInterface
    public String writeFile(String path, String base64) {
        try {
            if (path == null) return "error: no path";
            Matcher m = ALLOWED.matcher(path);
            if (!m.matches()) return "error: this file is not allowed";
            if (!ready()) return "error: Needed Shizuku Access";
            byte[] data = Base64.decode(base64, Base64.DEFAULT);
            if (data.length == 0 || data.length > 8 * 1024 * 1024) return "error: bad file size";

            String slot = m.group(1);
            String name = m.group(2);
            String dir = path.substring(0, path.lastIndexOf('/'));

            String script =
                    "[ -d '" + dir + "' ] || { echo 'slot folder not found' >&2; exit 3; }; "
                  + "mkdir -p '" + BACKUP_DIR + "' 2>/dev/null; "
                  + "[ -f '" + path + "' ] && cp -f '" + path + "' '" + BACKUP_DIR + "/" + slot + "_" + name + "_'$(date +%Y%m%d_%H%M%S) 2>/dev/null; "
                  + "cat > '" + path + "' || exit 4; "
                  + "[ \"$(wc -c < '" + path + "')\" -eq " + data.length + " ] || { echo 'size check failed after writing' >&2; exit 5; }";

            Result r = exec(script, data);
            if (r.code == 0) return "ok";
            String e = r.err.trim();
            return "error: " + (e.isEmpty() ? "exit code " + r.code : e);
        } catch (Throwable t) {
            return "error: " + t.getMessage();
        }
    }

    private static class Result {
        int code;
        String out = "";
        String err = "";
    }

    /** Shizuku.newProcess is private since API 13, so it is called by reflection (this is the usual way). */
    private static Process newProcess(String[] cmd) throws Exception {
        Method m = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
        m.setAccessible(true);
        return (Process) m.invoke(null, new Object[]{cmd, null, null});
    }

    private static Thread pump(final InputStream in, final StringBuilder sb) {
        return new Thread(new Runnable() {
            @Override public void run() {
                try {
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = in.read(buf)) > 0) sb.append(new String(buf, 0, n, "UTF-8"));
                } catch (Throwable ignored) { }
            }
        });
    }

    private static Result exec(String script, byte[] stdin) throws Exception {
        Process p = newProcess(new String[]{"sh", "-c", script});
        StringBuilder out = new StringBuilder();
        StringBuilder err = new StringBuilder();
        Thread t1 = pump(p.getInputStream(), out);
        Thread t2 = pump(p.getErrorStream(), err);
        t1.start();
        t2.start();
        OutputStream os = p.getOutputStream();
        try {
            if (stdin != null) os.write(stdin);
        } finally {
            try { os.close(); } catch (Throwable ignored) { }
        }
        Result r = new Result();
        r.code = p.waitFor();
        t1.join(3000);
        t2.join(3000);
        r.out = out.toString();
        r.err = err.toString();
        return r;
    }

    /* ---------------- normal downloads ---------------- */

    @JavascriptInterface
    public String saveDownload(String fileName, String base64) {
        try {
            String safe = (fileName == null ? "file" : fileName).replaceAll("[\\\\/:*?\"<>|]", "_");
            if (safe.isEmpty()) safe = "file";
            byte[] data = Base64.decode(base64, Base64.DEFAULT);

            ContentResolver cr = ctx.getContentResolver();
            ContentValues v = new ContentValues();
            v.put(MediaStore.Downloads.DISPLAY_NAME, safe);
            v.put(MediaStore.Downloads.MIME_TYPE, safe.endsWith(".json") ? "application/json" : "application/octet-stream");
            v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/DarkAngel");
            Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) throw new IllegalStateException("could not create file");
            OutputStream os = cr.openOutputStream(uri);
            try {
                os.write(data);
            } finally {
                os.close();
            }
            String shown = safe;
            Cursor c = cr.query(uri, new String[]{MediaStore.Downloads.DISPLAY_NAME}, null, null, null);
            if (c != null) {
                try { if (c.moveToFirst()) shown = c.getString(0); } finally { c.close(); }
            }
            toast("Saved to Downloads/DarkAngel/" + shown);
            return "ok";
        } catch (Throwable t) {
            toast("Could not save: " + t.getMessage());
            return "error: " + t.getMessage();
        }
    }

    private void toast(final String msg) {
        main.post(new Runnable() {
            @Override public void run() { Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show(); }
        });
    }
}
