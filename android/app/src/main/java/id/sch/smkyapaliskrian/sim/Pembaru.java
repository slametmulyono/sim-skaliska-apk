package id.sch.smkyapaliskrian.sim;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.widget.ProgressBar;
import android.widget.Toast;
import androidx.core.content.FileProvider;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/**
 * Cek & pasang update APK dari SIM (/unduh-apk/versi.json).
 * - Otomatis saat aplikasi dibuka dan setelah login (halaman dashboard), paling sering tiap JEDA_MS.
 * - Manual lewat tombol "Cek update aplikasi" di SIM (JavaScript: SimApk.perbarui()).
 * APK baru diunduh ke cache aplikasi lalu penginstal Android dibuka; tanda tangan sama, jadi
 * terpasang di atas versi lama tanpa menghapus data login.
 */
class Pembaru {
    private static final long JEDA_MS = 60 * 60 * 1000L;

    private final Activity act;
    private final String server;
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private long terakhirCek = 0;
    private boolean sibuk = false;

    Pembaru(Activity act, String server) {
        this.act = act;
        this.server = server;
    }

    int versiKode() {
        try {
            PackageInfo p = act.getPackageManager().getPackageInfo(act.getPackageName(), 0);
            return (int) (Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode);
        } catch (Exception e) {
            return 0;
        }
    }

    String versiNama() {
        try {
            return act.getPackageManager().getPackageInfo(act.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    /** Cek otomatis (diam bila tidak ada update), dibatasi sekali per jam. */
    void cekOtomatis() {
        long now = System.currentTimeMillis();
        if (now - terakhirCek < JEDA_MS) return;
        terakhirCek = now;
        cek(true);
    }

    /** @param diam true = tidak memberi tahu bila sudah versi terbaru / gagal. */
    void cek(boolean diam) {
        if (sibuk) return;
        sibuk = true;
        bg.execute(() -> {
            try {
                JSONObject j = new JSONObject(ambilTeks(server + "/unduh-apk/versi.json"));
                int kode = j.optInt("kode", 0);
                String nama = j.optString("versi", "");
                String url = j.optString("url", server + "/unduh-apk/SIM-SKALISKA.apk");
                ui.post(() -> {
                    sibuk = false;
                    if (kode > versiKode()) tawarkan(nama, url);
                    else if (!diam) Toast.makeText(act, "Aplikasi sudah versi terbaru (" + versiNama() + ").", Toast.LENGTH_SHORT).show();
                });
            } catch (Exception e) {
                ui.post(() -> {
                    sibuk = false;
                    if (!diam) Toast.makeText(act, "Gagal cek update. Periksa internet lalu coba lagi.", Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    private void tawarkan(String nama, String url) {
        if (act.isFinishing()) return;
        new AlertDialog.Builder(act)
            .setTitle("Update tersedia")
            .setMessage("SIM SKALISKA versi " + nama + " sudah tersedia (terpasang: " + versiNama() + ").\n\nTekan UPDATE untuk mengunduh dan memasangnya.")
            .setPositiveButton("Update", (d, w) -> unduh(url))
            .setNegativeButton("Nanti", null)
            .show();
    }

    private void unduh(String url) {
        ProgressBar bar = new ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setPadding(48, 24, 48, 24);
        AlertDialog dlg = new AlertDialog.Builder(act)
            .setTitle("Mengunduh update…")
            .setView(bar)
            .setCancelable(false)
            .show();
        bg.execute(() -> {
            File dir = new File(act.getCacheDir(), "update");
            File apk = new File(dir, "SIM-SKALISKA.apk");
            try {
                dir.mkdirs();
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(15000);
                c.setReadTimeout(30000);
                if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
                long total = c.getContentLengthLong();
                try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(apk)) {
                    byte[] buf = new byte[16384];
                    long baca = 0;
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        baca += n;
                        if (total > 0) {
                            int persen = (int) (baca * 100 / total);
                            ui.post(() -> bar.setProgress(persen));
                        }
                    }
                }
                ui.post(() -> { dlg.dismiss(); pasang(apk); });
            } catch (Exception e) {
                ui.post(() -> {
                    dlg.dismiss();
                    Toast.makeText(act, "Unduhan update gagal. Coba lagi nanti.", Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void pasang(File apk) {
        try {
            Uri uri = FileProvider.getUriForFile(act, act.getPackageName() + ".fileprovider", apk);
            Intent i = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            act.startActivity(i);
            Toast.makeText(act, "Bila diminta, izinkan \"Instal aplikasi tidak dikenal\" untuk SIM SKALISKA, lalu tekan Update/Instal.", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(server + "/unduh-apk")));
        }
    }

    private static String ambilTeks(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(10000);
        c.setUseCaches(false);
        try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        }
    }
}
