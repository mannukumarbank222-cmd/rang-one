package app.bachatmela.deals;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The Buy button. Never forces a login:
 * - logged in: records clicks/{id} (waits at most ~6 s), puts the id into the link's {subid}, opens the store;
 * - logged out: once, a small optional hint about cashback ("अभी नहीं" goes straight to the store), then straight on.
 */
public final class Buy {
    static final long MAX_WAIT_MS = 6000;

    public static void start(final Activity a, final Deal d) {
        if (Fb.loggedIn(a)) { tracked(a, d); return; }
        if (Fb.once(a, "buy_hint_shown")) {
            new AlertDialog.Builder(a)
                    .setTitle("लॉगिन करें तो कैशबैक मिलेगा")
                    .setMessage("इस डील पर लगभग " + Deal.rupees(d.estCashback()) + " (" + d.cashbackLabel()
                            + ") वापस मिल सकता है — बस लॉगिन करके ख़रीदें। बिना लॉगिन भी ख़रीद सकते हैं।")
                    .setPositiveButton("लॉगिन करें", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface di, int w) { PageActivity.open(a, PageActivity.LOGIN); }
                    })
                    .setNegativeButton("अभी नहीं", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface di, int w) { go(a, d, "guest"); }
                    })
                    .show();
            return;
        }
        go(a, d, "guest");
    }

    private static void tracked(final Activity a, final Deal d) {
        final String clickId = Fb.newId();
        final boolean[] done = {false};
        final ProgressDialog pd = new ProgressDialog(a);
        pd.setMessage(d.store + " खोल रहे हैं…");
        pd.setCancelable(false);
        pd.show();
        final Runnable proceed = new Runnable() {
            public void run() {
                if (done[0]) return;
                done[0] = true;
                try { pd.dismiss(); } catch (Exception ignored) { }
                go(a, d, clickId);
            }
        };
        new Handler(Looper.getMainLooper()).postDelayed(proceed, MAX_WAIT_MS);
        Fb.run(new Fb.Job<String>() {
            public String call() throws Exception {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("uid", Fb.uid(a));
                m.put("email", Fb.email(a));
                m.put("dealId", d.id);
                m.put("title", d.title);
                m.put("store", d.store);
                m.put("price", d.price);
                m.put("cashbackPercent", d.cashbackPercent);
                m.put("link", d.link);
                m.put("createdAt", new Date());
                return Fb.createDoc(a, "clicks", clickId, m);
            }
        }, new Fb.Done<String>() {
            public void ok(String id) { Log.i("BM_BUY", "click saved " + id); proceed.run(); }
            public void fail(Exception e) { Log.w("BM_BUY", "click not saved: " + e); proceed.run(); }
        });
    }

    static String finalUrl(Deal d, String subid) {
        String l = d.link == null ? "" : d.link;
        return l.replace("{subid}", subid);
    }

    private static void go(Activity a, Deal d, String subid) {
        String url = finalUrl(d, subid);
        Log.i("BM_BUY", "deal=" + d.id + " store=" + d.store + " subid=" + subid + " url=" + url);
        Stores.open(a, url, d.store);
    }

    private Buy() { }
}
