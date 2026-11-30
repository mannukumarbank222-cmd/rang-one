package app.bachatmela.deals;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/**
 * Deals come from two lists that are merged:
 * - the owner's own deals in the Firestore "deals" collection (public read, admin-only write), added in the app
 *   from a shared product link; cached on the device for offline use;
 * - the JSON list: remote copy on GitHub, else its last cached copy, else the copy bundled in assets.
 * Store order is kept everywhere (Meesho, Amazon, Flipkart, Myntra, Ajio). Within a store the owner's active
 * Firestore deals come first (newest first), then the JSON deals. Rows marked "sample": true are hidden as soon
 * as any real deal exists.
 */
public class DealRepo {
    public static final String REMOTE_URL =
            "https://raw.githubusercontent.com/mannukumarbank222-cmd/rang-one/bachat-mela/deals/deals.json";

    public enum Source { REMOTE, CACHE, BUNDLED }

    public interface Callback { void onDeals(List<Deal> deals, Source source, boolean offline); }

    private static List<Deal> current = new ArrayList<>();
    private static List<Deal> jsonDeals = new ArrayList<>(), fsDeals = new ArrayList<>();
    private static Source currentSource = Source.BUNDLED;
    private static int version = 0;

    public static List<Deal> all() { return current; }
    /** Bumps whenever the merged list changes, so screens can redraw on resume. */
    public static int version() { return version; }
    public static Source source() { return currentSource; }

    public static Deal byId(String id) {
        for (Deal d : current) if (d.id.equals(id)) return d;
        return null;
    }

    private static File cacheFile(Context c) { return new File(c.getFilesDir(), "deals_cache.json"); }
    private static File fsCacheFile(Context c) { return new File(c.getFilesDir(), "deals_fs_cache.json"); }

    /** Loads cache or bundled data synchronously so the first screen is never empty. */
    public static void loadLocal(Context c) {
        jsonDeals = null;
        try {
            File f = cacheFile(c);
            if (f.exists()) {
                List<Deal> l = Deal.parseList(readAll(new FileInputStream(f)));
                if (!l.isEmpty()) { jsonDeals = l; currentSource = Source.CACHE; }
            }
        } catch (Exception ignored) { }
        if (jsonDeals == null) {
            try {
                jsonDeals = Deal.parseList(readAll(c.getAssets().open("deals.json")));
                currentSource = Source.BUNDLED;
            } catch (Exception e) {
                jsonDeals = new ArrayList<>();
            }
        }
        try {
            File f = fsCacheFile(c);
            if (f.exists()) {
                List<Deal> l = Deal.parseList(readAll(new FileInputStream(f)));
                for (Deal d : l) d.fromFirestore = true;
                fsDeals = l;
            }
        } catch (Exception ignored) { }
        merge();
    }

    /** Builds the visible list from the Firestore and JSON lists. */
    static synchronized void merge() {
        List<Deal> fs = new ArrayList<>();
        for (Deal d : fsDeals) if (d.active) fs.add(d);
        java.util.Collections.sort(fs, new java.util.Comparator<Deal>() {
            public int compare(Deal a, Deal b) {
                int r = Cats.storeRank(a.store) - Cats.storeRank(b.store);
                if (r != 0) return r;
                return a.createdAt == b.createdAt ? 0 : (a.createdAt > b.createdAt ? -1 : 1);
            }
        });
        List<Deal> all = new ArrayList<>(fs);
        java.util.Set<String> seenLinks = new java.util.HashSet<>();
        for (Deal d : fs) if (d.link != null && !d.link.isEmpty()) seenLinks.add(d.link);
        for (Deal d : jsonDeals) {
            if (d.link != null && seenLinks.contains(d.link)) continue;   // the owner re-added it: keep his copy
            all.add(d);
        }
        boolean anyReal = false;
        for (Deal d : all) if (!d.sample) { anyReal = true; break; }
        if (anyReal) {
            for (int i = all.size() - 1; i >= 0; i--) if (all.get(i).sample) all.remove(i);
        }
        Deal.sortByStore(all);   // stable: Firestore deals stay ahead of JSON deals within each store
        current = all;
        version++;
    }

    /** Every document in deals (active or not) — public read, no login. Null when Firestore refused or failed. */
    public static List<Deal> fetchFirestore() {
        try {
            List<Deal> out = new ArrayList<>();
            for (java.util.Map<String, Object> m : Fb.listPublic("deals")) {
                Deal d = Deal.fromDoc(m);
                if (!d.title.isEmpty()) out.add(d);
            }
            return out;
        } catch (Fb.FbError e) {
            // PERMISSION_DENIED (rules not published yet) or similar: quietly keep what we have
            android.util.Log.i("BM_DEALS", "firestore deals not available: " + e.code);
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    private static void saveFs(Context c, List<Deal> l) {
        try {
            org.json.JSONArray a = new org.json.JSONArray();
            for (Deal d : l) if (d.active) a.put(d.toJson(true));
            FileOutputStream fo = new FileOutputStream(fsCacheFile(c));
            fo.write(new org.json.JSONObject().put("deals", a).toString().getBytes("UTF-8"));
            fo.close();
        } catch (Exception ignored) { }
    }

    /** After the owner adds, edits or deletes a deal: fetch Firestore again (background) and remerge. */
    public static void refreshFirestore(final Context ctx, final Runnable done) {
        final Context c = ctx.getApplicationContext();
        final Handler h = new Handler(Looper.getMainLooper());
        new Thread(new Runnable() {
            public void run() {
                List<Deal> fs = fetchFirestore();
                if (fs != null) { fsDeals = fs; saveFs(c, fs); merge(); }
                if (done != null) h.post(done);
            }
        }, "deals-fs").start();
    }

    public static boolean online(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkInfo ni = cm == null ? null : cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected();
        } catch (Exception e) { return true; }
    }

    /** Fetches the remote JSON in the background; calls back on the main thread. */
    public static void refresh(final Context ctx, final Callback cb) {
        final Context c = ctx.getApplicationContext();
        final Handler h = new Handler(Looper.getMainLooper());
        if (!online(c)) {
            h.post(new Runnable() { public void run() { cb.onDeals(current, currentSource, true); } });
            return;
        }
        new Thread(new Runnable() {
            public void run() {
                boolean ok = false;
                List<Deal> fs = fetchFirestore();
                if (fs != null) { fsDeals = fs; saveFs(c, fs); }
                try {
                    HttpURLConnection con = (HttpURLConnection) new URL(REMOTE_URL + "?t=" + (System.currentTimeMillis() / 60000)).openConnection();
                    con.setConnectTimeout(8000);
                    con.setReadTimeout(10000);
                    con.setRequestProperty("Accept", "application/json");
                    if (con.getResponseCode() == 200) {
                        String body = readAll(con.getInputStream());
                        List<Deal> l = Deal.parseList(body);
                        if (!l.isEmpty()) {
                            FileOutputStream fo = new FileOutputStream(cacheFile(c));
                            fo.write(body.getBytes("UTF-8"));
                            fo.close();
                            jsonDeals = l;
                            currentSource = Source.REMOTE;
                            ok = true;
                        }
                    }
                    con.disconnect();
                } catch (Exception ignored) { }
                merge();
                final boolean offline = !ok && fs == null;
                h.post(new Runnable() { public void run() { cb.onDeals(current, currentSource, offline); } });
            }
        }, "deals-fetch").start();
    }

    static String readAll(InputStream in) throws java.io.IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) > 0) bo.write(b, 0, n);
        in.close();
        return bo.toString("UTF-8");
    }
}
