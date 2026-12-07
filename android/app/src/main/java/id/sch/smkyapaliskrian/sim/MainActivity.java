package id.sch.smkyapaliskrian.sim;

import android.app.DownloadManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.URLUtil;
import android.widget.Toast;
import androidx.activity.OnBackPressedCallback;
import com.getcapacitor.BridgeActivity;

/**
 * SIM SKALISKA: membuka SIM live di WebView Capacitor (server.url di capacitor.config.json).
 * Kamera & GPS diminta oleh Capacitor saat halaman SIM membutuhkannya (absen QR, foto PKL).
 * Unduhan (PDF rapor, surat, Excel) diteruskan ke Download Manager beserta cookie login,
 * karena WebView sendiri tidak menangani berkas unduhan.
 * Halaman ujian CBT menyalakan mode ujian (lihat ModeUjian); update APK lewat Pembaru.
 */
public class MainActivity extends BridgeActivity {

    private static final String SERVER = "https://simtest.smkyapalis-krian.sch.id";
    private static final String BERANDA = SERVER + "/dashboard";
    private ModeUjian ujian;
    private Pembaru pembaru;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        CookieManager.getInstance().setAcceptCookie(true);
        bridge.getWebView().setDownloadListener((url, userAgent, contentDisposition, mimeType, contentLength) -> {
            if (url.startsWith("blob:") || url.startsWith("data:")) {
                Toast.makeText(this, "Berkas ini tidak bisa diunduh dari aplikasi. Buka SIM lewat Chrome untuk mengunduhnya.", Toast.LENGTH_LONG).show();
                return;
            }
            try {
                String nama = URLUtil.guessFileName(url, contentDisposition, mimeType);
                DownloadManager.Request req = new DownloadManager.Request(Uri.parse(url));
                String cookie = CookieManager.getInstance().getCookie(url);
                if (cookie != null) req.addRequestHeader("Cookie", cookie);
                req.addRequestHeader("User-Agent", userAgent);
                req.setTitle(nama);
                req.setMimeType(mimeType);
                req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, nama);
                ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(req);
                Toast.makeText(this, "Mengunduh " + nama + " — lihat di notifikasi atau folder Download.", Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            }
        });

        ujian = new ModeUjian(this, bridge.getWebView(), BERANDA);
        pembaru = new Pembaru(this, SERVER);
        // Untuk halaman SIM: SimApk.versi() dan tombol "Cek update aplikasi" (SimApk.perbarui()).
        bridge.getWebView().addJavascriptInterface(new Object() {
            @JavascriptInterface public int versi() { return pembaru.versiKode(); }
            @JavascriptInterface public String versiNama() { return pembaru.versiNama(); }
            @JavascriptInterface public void perbarui() {
                runOnUiThread(() -> { if (!ujian.aktif()) pembaru.cek(false); });
            }
        }, "SimApk");
        ujian.saatHalaman(url -> {
            // Cek update otomatis saat aplikasi dibuka dan setelah login (dashboard), tidak saat ujian.
            String p = android.net.Uri.parse(url).getPath();
            if (p != null && (p.equals("/dashboard") || p.equals("/login"))) pembaru.cekOtomatis();
        });
        // Tombol Kembali dinonaktifkan selama mode ujian.
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (ujian.aktif() || ModeUjian.halamanUjian(bridge.getWebView().getUrl())) {
                    Toast.makeText(MainActivity.this, "Tombol kembali tidak aktif selama ujian.", Toast.LENGTH_SHORT).show();
                } else if (bridge.getWebView().canGoBack()) {
                    bridge.getWebView().goBack();
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                    setEnabled(true);
                }
            }
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        ujian.mulai();
    }

    @Override
    public void onDestroy() {
        if (ujian != null) ujian.henti();
        super.onDestroy();
    }
}
