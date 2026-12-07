package id.sch.smkyapaliskrian.sim;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.WindowManager;
import android.webkit.WebView;
import android.widget.Toast;

/**
 * Mode ujian CBT.
 * - Selama membuka halaman CBT siswa (/cbt/): izin "Akses Jangan Ganggu" WAJIB; tanpa izin siswa tidak bisa lanjut.
 * - Hanya selama soal dikerjakan (CBT memberi penanda <html data-ujian="1">):
 *   1. Jangan Ganggu total (telepon & notifikasi dibungkam),
 *   2. sematkan layar (startLockTask) — diminta ulang bila dilepas,
 *   3. FLAG_SECURE: screenshot & rekam layar diblokir,
 *   4. layar tetap menyala, tombol Kembali nonaktif.
 *   Begitu ujian selesai / keluar dari CBT, sematan dilepas dan Jangan Ganggu dikembalikan.
 * Bilah navigasi sengaja tetap tampil agar pengawas bisa melepas sematan (tahan Kembali + Ringkasan)
 * bila darurat. Status Jangan Ganggu sebelumnya disimpan agar tetap dipulihkan walau aplikasi ditutup paksa.
 */
class ModeUjian {
    private static final String PREF = "mode_ujian";
    private static final String KUNCI_DND = "dnd_lama";
    private static final long TICK_MS = 1000;
    private static final long JEDA_SEMAT_MS = 4000;

    private final Activity act;
    private final WebView web;
    private final String beranda;
    private final NotificationManager nm;
    private final SharedPreferences pref;
    private final Handler h = new Handler(Looper.getMainLooper());

    private boolean aktif = false;
    private AlertDialog dialogIzin;
    private long terakhirMintaSemat = 0;
    private String urlTerakhir = null;
    private java.util.function.Consumer<String> pendengarHalaman;

    ModeUjian(Activity act, WebView web, String beranda) {
        this.act = act;
        this.web = web;
        this.beranda = beranda;
        this.nm = (NotificationManager) act.getSystemService(Context.NOTIFICATION_SERVICE);
        this.pref = act.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        pulihkanDnd(); // sisa sesi sebelumnya (aplikasi ditutup paksa saat ujian)
    }

    boolean aktif() { return aktif; }

    /** Dipanggil tiap kali alamat halaman berubah (dipakai untuk cek update setelah login). */
    void saatHalaman(java.util.function.Consumer<String> p) { pendengarHalaman = p; }

    /** Dipanggil tiap onResume; pemantauan tetap jalan di latar (mis. saat siswa di Setelan izin). */
    void mulai() { h.removeCallbacks(tick); h.post(tick); }

    void henti() {
        h.removeCallbacks(tick);
        keluar();
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            try { periksa(); } finally { h.postDelayed(this, TICK_MS); }
        }
    };

    /** Halaman ujian siswa: /cbt, /cbt/, /cbt/index.html (termasuk ?k=… dari QR kartu). */
    static boolean halamanUjian(String url) {
        if (url == null) return false;
        Uri u = Uri.parse(url);
        String p = u.getPath() == null ? "" : u.getPath();
        return p.equals("/cbt") || p.equals("/cbt/") || p.equals("/cbt/index.html");
    }

    private static final String JS_SESI = "document.documentElement.dataset.ujian||''";

    private void periksa() {
        String url = web.getUrl();
        if (url != null && !url.equals(urlTerakhir)) {
            urlTerakhir = url;
            if (pendengarHalaman != null && !halamanUjian(url)) pendengarHalaman.accept(url);
        }
        if (!halamanUjian(url)) { if (aktif || dialogIzin != null) keluar(); return; }

        if (!nm.isNotificationPolicyAccessGranted()) {
            if (aktif) keluar();
            mintaIzinDnd();
            return;
        }
        if (dialogIzin != null) { dialogIzin.dismiss(); dialogIzin = null; }

        web.evaluateJavascript(JS_SESI, v -> {
            boolean sesi = "\"1\"".equals(v) && halamanUjian(web.getUrl());
            if (!sesi) { if (aktif) keluar(); return; }
            if (!aktif) masuk();
            // Jaga terus selama ujian: Jangan Ganggu tetap total, layar tetap tersemat.
            if (nm.getCurrentInterruptionFilter() != NotificationManager.INTERRUPTION_FILTER_NONE) {
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE);
            }
            sematkan();
        });
    }

    private void masuk() {
        aktif = true;
        if (!pref.contains(KUNCI_DND)) {
            pref.edit().putInt(KUNCI_DND, nm.getCurrentInterruptionFilter()).commit();
        }
        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE);
        act.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Toast.makeText(act, "Mode ujian aktif: layar disematkan, telepon & notifikasi dibungkam.", Toast.LENGTH_SHORT).show();
    }

    private void keluar() {
        if (dialogIzin != null) { dialogIzin.dismiss(); dialogIzin = null; }
        if (!aktif) { pulihkanDnd(); return; }
        aktif = false;
        try {
            ActivityManager am = (ActivityManager) act.getSystemService(Context.ACTIVITY_SERVICE);
            if (am.getLockTaskModeState() != ActivityManager.LOCK_TASK_MODE_NONE) act.stopLockTask();
        } catch (Exception ignored) { }
        act.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        pulihkanDnd();
        Toast.makeText(act, "Mode ujian selesai: sematan dilepas, notifikasi kembali normal.", Toast.LENGTH_SHORT).show();
    }

    private void pulihkanDnd() {
        if (!pref.contains(KUNCI_DND)) return;
        int lama = pref.getInt(KUNCI_DND, NotificationManager.INTERRUPTION_FILTER_ALL);
        try {
            if (nm.isNotificationPolicyAccessGranted()) {
                nm.setInterruptionFilter(lama == NotificationManager.INTERRUPTION_FILTER_UNKNOWN
                        ? NotificationManager.INTERRUPTION_FILTER_ALL : lama);
            }
        } catch (Exception ignored) { }
        pref.edit().remove(KUNCI_DND).commit();
    }

    /** Minta ulang sematkan layar bila siswa menolak / melepasnya (tiap beberapa detik, saat aplikasi di depan). */
    private void sematkan() {
        ActivityManager am = (ActivityManager) act.getSystemService(Context.ACTIVITY_SERVICE);
        if (am.getLockTaskModeState() != ActivityManager.LOCK_TASK_MODE_NONE) return;
        if (!act.hasWindowFocus()) return;
        long now = System.currentTimeMillis();
        if (now - terakhirMintaSemat < JEDA_SEMAT_MS) return;
        terakhirMintaSemat = now;
        try { act.startLockTask(); } catch (Exception ignored) { }
    }

    private void mintaIzinDnd() {
        if (dialogIzin != null && dialogIzin.isShowing()) return;
        dialogIzin = new AlertDialog.Builder(act)
            .setTitle("Izin Jangan Ganggu wajib")
            .setMessage("Selama ujian, telepon dan notifikasi akan dibungkam otomatis lalu dikembalikan setelah ujian.\n\n"
                + "Tekan BUKA SETELAN, cari SIM SKALISKA, aktifkan izinnya, lalu kembali ke aplikasi ini.")
            .setCancelable(false)
            .setPositiveButton("Buka Setelan", (d, w) -> {
                dialogIzin = null;
                try {
                    act.startActivity(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
                } catch (Exception e) {
                    act.startActivity(new Intent(Settings.ACTION_SETTINGS));
                }
            })
            .setNegativeButton("Batal", (d, w) -> {
                dialogIzin = null;
                web.loadUrl(beranda);
            })
            .show();
    }
}
