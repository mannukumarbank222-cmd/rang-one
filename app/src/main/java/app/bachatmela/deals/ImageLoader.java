package app.bachatmela.deals;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Tiny async image loader: memory LRU + disk cache, no third-party libraries. */
public final class ImageLoader {
    private static ImageLoader inst;
    private final LruCache<String, Bitmap> mem;
    private final File dir;
    private final ExecutorService pool = Executors.newFixedThreadPool(4);
    private final Handler main = new Handler(Looper.getMainLooper());

    public static synchronized ImageLoader get(Context c) {
        if (inst == null) inst = new ImageLoader(c.getApplicationContext());
        return inst;
    }

    private ImageLoader(Context c) {
        int maxKb = (int) (Runtime.getRuntime().maxMemory() / 1024 / 8);
        mem = new LruCache<String, Bitmap>(maxKb) {
            @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount() / 1024; }
        };
        dir = new File(c.getCacheDir(), "img");
        if (!dir.exists()) dir.mkdirs();
    }

    public static final String UA = "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36";
    /** No image/avif on purpose: Ajio's CDN sends AVIF when asked, which older Android cannot decode. */
    public static final String ACCEPT = "image/webp,image/jpeg,image/png,*/*";

    /** The store's home page, sent as Referer (some CDNs refuse hot-linked images without it). */
    public static String referer(String store, String url) {
        String s = store == null ? "" : store.toLowerCase(java.util.Locale.ROOT);
        String u = url == null ? "" : url.toLowerCase(java.util.Locale.ROOT);
        if (s.equals("meesho") || u.contains("meesho")) return "https://www.meesho.com/";
        if (s.equals("amazon") || u.contains("media-amazon") || u.contains("amazon.")) return "https://www.amazon.in/";
        if (s.equals("flipkart") || u.contains("flixcart") || u.contains("flipkart")) return "https://www.flipkart.com/";
        if (s.equals("myntra") || u.contains("myntassets") || u.contains("myntra")) return "https://www.myntra.com/";
        if (s.equals("ajio") || u.contains("ajio")) return "https://www.ajio.com/";
        return null;
    }

    public void load(final String url, final ImageView iv, final String category, final String label) {
        load(url, iv, category, label, null);
    }

    public void load(Deal d, ImageView iv) { load(d.imageSrc(), iv, d.category, d.title, d.store); }

    /** Shows the placeholder immediately, then the real image when it arrives (if the view still wants it). */
    public void load(final String url, final ImageView iv, final String category, final String label, final String store) {
        iv.setTag(R.id.tag_url, url);
        iv.setImageDrawable(new Placeholder(Cats.color(category), label));
        if (url == null || url.isEmpty()) return;
        Bitmap b = mem.get(url);
        if (b != null) { iv.setImageBitmap(b); return; }
        pool.execute(new Runnable() {
            public void run() {
                final Bitmap bm = url.startsWith("data:") ? fromDataUri(url) : fetch(url, store);
                if (bm == null) return;
                mem.put(url, bm);
                main.post(new Runnable() {
                    public void run() {
                        if (url.equals(iv.getTag(R.id.tag_url))) iv.setImageBitmap(bm);
                    }
                });
            }
        });
    }

    /** data:image/...;base64,.... (gallery photos saved by the owner). */
    static Bitmap fromDataUri(String uri) {
        try {
            int comma = uri.indexOf(',');
            if (comma < 0) return null;
            byte[] bytes = android.util.Base64.decode(uri.substring(comma + 1), android.util.Base64.DEFAULT);
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
            int s = 1;
            while (o.outWidth / (s * 2) >= 480 && o.outHeight / (s * 2) >= 480) s *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = s;
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o2);
        } catch (Exception e) { return null; }
    }

    /** Opens the URL with browser-like headers, following up to 6 redirects by hand (http↔https too). */
    static HttpURLConnection open(String url, String store) throws java.io.IOException {
        String ref = referer(store, url);
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
            con.setConnectTimeout(8000);
            con.setReadTimeout(12000);
            con.setInstanceFollowRedirects(false);
            con.setRequestProperty("User-Agent", UA);
            con.setRequestProperty("Accept", ACCEPT);
            con.setRequestProperty("Accept-Language", "en-IN,en;q=0.9,hi;q=0.8");
            if (ref != null) con.setRequestProperty("Referer", ref);
            int code = con.getResponseCode();
            if (code >= 300 && code < 400) {
                String loc = con.getHeaderField("Location");
                con.disconnect();
                if (loc == null) return null;
                url = new URL(new URL(url), loc).toString();
                continue;
            }
            return con;
        }
        return null;
    }

    private Bitmap fetch(String url, String store) {
        File f = new File(dir, md5(url));
        try {
            if (f.exists() && f.length() > 0) {
                Bitmap b = decode(f);
                if (b != null) return b;
            }
            HttpURLConnection con = open(url, store);
            if (con == null) return null;
            if (con.getResponseCode() != 200) { con.disconnect(); return null; }
            File tmp = new File(dir, f.getName() + ".tmp");
            InputStream in = con.getInputStream();
            OutputStream out = new FileOutputStream(tmp);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.close();
            in.close();
            con.disconnect();
            if (!tmp.renameTo(f)) return null;
            Bitmap b = decode(f);
            if (b == null) f.delete();   // not an image we can show (e.g. an HTML error page): do not cache it
            return b;
        } catch (Exception e) {
            return null;
        }
    }

    private static Bitmap decode(File f) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        int s = 1;
        while (o.outWidth / (s * 2) >= 480 && o.outHeight / (s * 2) >= 480) s *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = s;
        return BitmapFactory.decodeFile(f.getAbsolutePath(), o2);
    }

    private static String md5(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] d = md.digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte x : d) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }
}
