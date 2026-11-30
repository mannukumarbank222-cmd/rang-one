package app.bachatmela.deals;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static app.bachatmela.deals.Ui.*;

/** Admin page section: "डील जोड़ें" button and the owner's Firestore deals with edit / on-off / delete. */
public final class AdminDeals {
    private static final Map<String, Deal> CACHE = new HashMap<>();

    /** A deal loaded by the list, by Firestore document id (used by the edit screen). */
    public static Deal cached(String docId) { return CACHE.get(docId); }

    public static LinearLayout section(final Activity a) {
        final LinearLayout b = box(a);
        b.addView(tv(a, "डील्स", 16, TEXT, true));
        b.addView(tv(a, "नई डील: स्टोर ऐप में प्रोडक्ट → Share → बचत मेला। या यहाँ लिंक पेस्ट करें।", 12, TEXT2, false));
        TextView add = button(a, "+ डील जोड़ें", ORANGE);
        add.setId(R.id.b_add_deal);
        add.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { AddDealActivity.open(a, null); } });
        b.addView(add);
        final LinearLayout list = col(a);
        b.addView(list, lp(MATCH, WRAP));
        b.setTag(list);
        reload(a, b);
        return b;
    }

    public static void reload(final Activity a, LinearLayout section) {
        final LinearLayout list = (LinearLayout) section.getTag();
        if (list == null) return;
        list.removeAllViews();
        list.addView(tv(a, "आपकी डील्स लोड हो रही हैं…", 13, TEXT2, false));
        Fb.run(new Fb.Job<List<Deal>>() {
            public List<Deal> call() throws Exception {
                List<Deal> out = new ArrayList<>();
                for (Map<String, Object> m : Fb.listPublic("deals")) out.add(Deal.fromDoc(m));
                Collections.sort(out, new Comparator<Deal>() {
                    public int compare(Deal x, Deal y) { return x.createdAt == y.createdAt ? 0 : (x.createdAt > y.createdAt ? -1 : 1); }
                });
                return out;
            }
        }, new Fb.Done<List<Deal>>() {
            public void ok(List<Deal> l) {
                list.removeAllViews();
                CACHE.clear();
                if (l.isEmpty()) {
                    list.addView(tv(a, "अभी ऐप से जोड़ी गई कोई डील नहीं है। (deals.json वाली डील्स यहाँ नहीं दिखतीं।)", 13, TEXT2, false),
                            margins(lp(MATCH, WRAP), a, 0, 8, 0, 0));
                    return;
                }
                list.addView(tv(a, "ऐप से जोड़ी गई डील्स: " + l.size(), 13, TEXT, true), margins(lp(MATCH, WRAP), a, 0, 10, 0, 0));
                for (Deal d : l) { CACHE.put(d.docId(), d); list.addView(row(a, d, (LinearLayout) list.getParent())); }
            }
            public void fail(Exception e) {
                list.removeAllViews();
                list.addView(tv(a, "डील्स लोड नहीं हुईं: " + Fb.hindi(e), 13, RED, false));
            }
        });
    }

    private static View row(final Activity a, final Deal d, final LinearLayout section) {
        LinearLayout r = Ui.row(a);
        r.setGravity(Gravity.TOP);
        r.setPadding(0, dp(a, 10), 0, dp(a, 10));
        ImageView iv = new ImageView(a);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackground(round(0xFFFFF1E6, dp(a, 8)));
        iv.setClipToOutline(true);
        ImageLoader.get(a).load(d, iv);
        r.addView(iv, lp(dp(a, 56), dp(a, 56)));
        LinearLayout c = col(a);
        c.setPadding(dp(a, 10), 0, 0, 0);
        LinearLayout top = Ui.row(a);
        top.addView(storeBadge(a, d.store));
        TextView st = tv(a, d.active ? "  चालू" : "  बंद", 12, d.active ? GREEN : RED, true);
        top.addView(st);
        c.addView(top);
        c.addView(ellipsize(tv(a, d.title, 13, TEXT, false), 2));
        c.addView(tv(a, Deal.rupees(d.price) + (d.hasMrp() ? "  (MRP " + Deal.rupees(d.mrp) + ")" : ""), 13, TEXT, true));
        LinearLayout btns = Ui.row(a);
        TextView ed = smallButton(a, "बदलें", ORANGE);
        ed.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { AddDealActivity.edit(a, d.docId()); } });
        btns.addView(ed);
        TextView tg = smallButton(a, d.active ? "बंद करें" : "चालू करें", d.active ? TEXT2 : GREEN);
        tg.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                final Map<String, Object> f = new LinkedHashMap<>();
                f.put("active", !d.active);
                f.put("updatedAt", new Date());
                write(a, section, new Fb.Job<Boolean>() {
                    public Boolean call() throws Exception { Fb.patchDoc(a, "deals/" + d.docId(), f); return true; }
                }, d.active ? "डील बंद कर दी (ऐप में नहीं दिखेगी)" : "डील फिर चालू");
            }
        });
        btns.addView(tg, margins(lp(WRAP, WRAP), a, 8, 0, 0, 0));
        TextView del = smallButton(a, "डिलीट", RED);
        del.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                new AlertDialog.Builder(a)
                        .setTitle("डील डिलीट करें?")
                        .setMessage(d.title + "\n\nयह हमेशा के लिए हट जाएगी। सिर्फ़ छुपाना हो तो \"बंद करें\" दबाएँ।")
                        .setPositiveButton("डिलीट करें", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface di, int w) {
                                write(a, section, new Fb.Job<Boolean>() {
                                    public Boolean call() throws Exception { Fb.deleteDoc(a, "deals/" + d.docId()); return true; }
                                }, "डील डिलीट हो गई");
                            }
                        })
                        .setNegativeButton("रद्द करें", null)
                        .show();
            }
        });
        btns.addView(del, margins(lp(WRAP, WRAP), a, 8, 0, 0, 0));
        c.addView(btns, margins(lp(MATCH, WRAP), a, 0, 6, 0, 0));
        r.addView(c, lpw(1));
        return r;
    }

    private static void write(final Activity a, final LinearLayout section, Fb.Job<Boolean> job, final String okMsg) {
        Fb.run(job, new Fb.Done<Boolean>() {
            public void ok(Boolean v) {
                Toast.makeText(a, okMsg, Toast.LENGTH_SHORT).show();
                DealRepo.refreshFirestore(a, null);
                reload(a, section);
            }
            public void fail(Exception e) { Toast.makeText(a, Fb.hindi(e), Toast.LENGTH_LONG).show(); }
        });
    }

    private AdminDeals() { }
}
