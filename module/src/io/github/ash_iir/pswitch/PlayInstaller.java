package io.github.ash_iir.pswitch;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/**
 * Root helper: puts the Play Store build that PSwitch's hooks were written for
 * on the device and starts it.
 *
 * The hooks target obfuscated Finsky classes (poc, wfm, szf, sky, sxk, tct).
 * Those names change with every Play Store build, so the hooks only match one
 * build: 54.3.07 (build id 1022292552, released 2026-11-18).
 */
final class PlayInstaller {

    static final String VENDING = "com.android.vending";

    /** Build id inside versionName, shared by every 54.3.07 variant. */
    static final String COMPATIBLE_BUILD = "1022292552";
    static final String COMPATIBLE_NAME = "54.3.07";

    /** Android 14+ (API 34) variant, universal, 81,600,368 bytes. */
    static final int VARIANT_MIN_SDK = 34;
    static final long VARIANT_VERSION_CODE = 85430740L;
    static final long VARIANT_SIZE = 81600368L;
    static final String VARIANT_SHA256 =
            "b3ff9713028d7c9a9a9a2ed04f639c207f15e7eb05b1e1d5b157714f687dd7bc";
    /** Unmodified Google-signed APK, stored in 3 parts on this repo's play-54.3.07 branch. */
    static final String PART_BASE =
            "https://raw.githubusercontent.com/ash-iir/io.github.ash_iir.pswitch/play-54.3.07/play-store-54.3.07-34.apk.part";
    static final int PARTS = 3;

    interface Progress {
        void step(String msg);
    }

    private PlayInstaller() {
    }

    /** "54.3.07-34 [0] [PR] 1022292552" or null when Play Store is missing. */
    static String installedVersion(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(VENDING, 0);
            return pi.versionName;
        } catch (Throwable t) {
            return null;
        }
    }

    static boolean isCompatible(String versionName) {
        return versionName != null && versionName.contains(COMPATIBLE_BUILD);
    }

    static boolean hasRoot() {
        try {
            String out = su("id");
            return out != null && out.contains("uid=0");
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Downloads (if needed), verifies and installs the compatible build as root,
     * then starts Play Store. Returns a short result line. Runs off the UI thread.
     */
    static String installCompatible(Context ctx, Progress p) throws Exception {
        String before = installedVersion(ctx);
        if (isCompatible(before)) {
            p.step("Play Store " + COMPATIBLE_NAME + " already installed. Starting it…");
            su("am force-stop " + VENDING + "; " + launchCmd());
            return "Already on compatible Play Store " + COMPATIBLE_NAME + ". Started.";
        }

        if (Build.VERSION.SDK_INT < VARIANT_MIN_SDK)
            throw new Exception("This device needs a different Play Store " + COMPATIBLE_NAME
                    + " variant (Android " + Build.VERSION.SDK_INT + "). Only Android 14+ is bundled.");

        p.step("Checking root…");
        if (!hasRoot())
            throw new Exception("Root not granted. Allow PSwitch in KernelSU/Magisk and try again.");

        File apk = new File(ctx.getCacheDir(), "play-" + COMPATIBLE_NAME + ".apk");
        if (!(apk.isFile() && apk.length() == VARIANT_SIZE && VARIANT_SHA256.equals(sha256(apk)))) {
            download(apk, p);
            p.step("Verifying download…");
            String sum = sha256(apk);
            if (!VARIANT_SHA256.equals(sum)) {
                apk.delete();
                throw new Exception("Download checksum mismatch, file removed.");
            }
        }

        p.step("Installing Play Store " + COMPATIBLE_NAME + " as root…");
        String tmp = "/data/local/tmp/pswitch_play.apk";
        String script =
                "cat '" + apk.getAbsolutePath() + "' > " + tmp + " && chmod 644 " + tmp + "\n"
                + "am force-stop " + VENDING + "\n"
                + "OUT=$(pm install -r -d -i " + VENDING + " " + tmp + " 2>&1)\n"
                + "case \"$OUT\" in *Success*) ;; *)\n"
                + "  echo \"direct downgrade: $OUT\"\n"
                + "  pm uninstall-system-updates " + VENDING + " 2>&1\n"
                + "  OUT=$(pm install -r -i " + VENDING + " " + tmp + " 2>&1) ;;\n"
                + "esac\n"
                + "echo \"$OUT\"\n"
                + "rm -f " + tmp + "\n"
                + "am force-stop " + VENDING + "\n"
                + "case \"$OUT\" in *Success*) " + launchCmd() + " ;; esac\n";
        String out = su(script);
        String after = installedVersion(ctx);
        if (!isCompatible(after))
            throw new Exception("Install failed: " + (out == null ? "" : out.trim()));
        apk.delete();
        return "Installed Play Store " + after + " and started it.";
    }

    private static String launchCmd() {
        return "monkey -p " + VENDING + " -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1";
    }

    private static void download(File dst, Progress p) throws Exception {
        OutputStream out = new FileOutputStream(dst);
        long[] done = {0};
        try {
            for (int i = 0; i < PARTS; i++)
                downloadPart(PART_BASE + i, out, done, p);
        } catch (Exception e) {
            out.close();
            dst.delete();
            throw new Exception("Download failed: " + e.getMessage());
        }
        out.close();
    }

    private static void downloadPart(String url, OutputStream out, long[] done, Progress p)
            throws Exception {
        URL u = new URL(url);
        HttpURLConnection c = null;
        for (int hops = 0; hops < 6; hops++) {
            c = (HttpURLConnection) u.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(20000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent", "PSwitch");
            int code = c.getResponseCode();
            if (code >= 300 && code < 400) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null)
                    throw new Exception("redirect without location");
                u = new URL(u, loc);
                continue;
            }
            if (code != 200)
                throw new Exception("HTTP " + code + " for " + url);
            break;
        }
        InputStream in = c.getInputStream();
        try {
            byte[] buf = new byte[1 << 16];
            int lastPct = (int) (done[0] * 100 / VARIANT_SIZE);
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                done[0] += n;
                int pct = (int) (done[0] * 100 / VARIANT_SIZE);
                if (pct != lastPct) {
                    lastPct = pct;
                    if (pct % 5 == 0)
                        p.step("Downloading Play Store " + COMPATIBLE_NAME + "… " + pct + "%");
                }
            }
        } finally {
            in.close();
            c.disconnect();
        }
    }

    static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        InputStream in = new FileInputStream(f);
        try {
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0)
                md.update(buf, 0, n);
        } finally {
            in.close();
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest())
            sb.append(String.format("%02x", b & 0xff));
        return sb.toString();
    }

    /** Runs a script through su and returns stdout+stderr. */
    static String su(String script) throws Exception {
        ProcessBuilder pb = new ProcessBuilder("su");
        pb.redirectErrorStream(true);
        Process proc = pb.start();
        OutputStream os = proc.getOutputStream();
        os.write((script + "\nexit\n").getBytes("UTF-8"));
        os.flush();
        os.close();
        StringBuilder sb = new StringBuilder();
        BufferedReader r = new BufferedReader(new InputStreamReader(proc.getInputStream()));
        String line;
        while ((line = r.readLine()) != null)
            sb.append(line).append('\n');
        proc.waitFor();
        return sb.toString();
    }
}
