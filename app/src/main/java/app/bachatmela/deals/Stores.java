package app.bachatmela.deals;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.util.Log;
import android.widget.Toast;

/**
 * Opens a deal link in the store's own app when it is installed, otherwise in the browser.
 * The packages are declared in the manifest's &lt;queries&gt; so the check works on Android 11+.
 */
public final class Stores {
    public static String pkg(String store) {
        if (store == null) return null;
        switch (store.toLowerCase()) {
            case "meesho": return "com.meesho.supply";
            case "amazon": return "in.amazon.mShop.android.shopping";
            case "flipkart": return "com.flipkart.android";
            case "myntra": return "com.myntra.android";
            case "ajio": return "com.ril.ajio";
            default: return null;
        }
    }

    public static boolean installed(Activity a, String pkg) {
        if (pkg == null) return false;
        try { a.getPackageManager().getPackageInfo(pkg, 0); return true; }
        catch (PackageManager.NameNotFoundException e) { return false; }
    }

    /** ACTION_VIEW on the https link; pinned to the store app when installed, plain (browser/chooser) otherwise. */
    public static void open(Activity a, String url, String store) {
        if (url == null || url.isEmpty()) { Toast.makeText(a, "लिंक उपलब्ध नहीं", Toast.LENGTH_SHORT).show(); return; }
        Uri u = Uri.parse(url);
        String p = pkg(store);
        if (installed(a, p)) {
            Intent app = new Intent(Intent.ACTION_VIEW, u);
            app.setPackage(p);
            app.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                a.startActivity(app);
                Log.i("BM_BUY", "opened in app " + p + " url=" + url);
                return;
            } catch (ActivityNotFoundException ignored) {
                Log.i("BM_BUY", p + " did not take the link, falling back to browser");
            }
        }
        Intent i = new Intent(Intent.ACTION_VIEW, u);
        i.addCategory(Intent.CATEGORY_BROWSABLE);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            a.startActivity(i);
            Log.i("BM_BUY", "opened in browser url=" + url);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(a, "इसे खोलने के लिए कोई ब्राउज़र नहीं मिला", Toast.LENGTH_LONG).show();
        }
    }

    private Stores() { }
}
