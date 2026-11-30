package app.bachatmela.deals;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Locale;

import static app.bachatmela.deals.Ui.*;

public class MainActivity extends Activity {
    static final int HOME = 0, CATS = 1, FAVS = 2, WALLET = 3, ACCOUNT = 4;
    private static final String[] TAB_HI = {"होम", "श्रेणियाँ", "पसंदीदा", "वॉलेट", "खाता"};
    private static final int[] TAB_IC = {R.drawable.ic_home, R.drawable.ic_grid, R.drawable.ic_heart, R.drawable.ic_wallet, R.drawable.ic_user};

    private FrameLayout content;
    private TextView banner;
    private final LinearLayout[] tabViews = new LinearLayout[5];
    private int tab = HOME;

    // Home filter state
    private String query = "", cat = null, store = null;
    private boolean grid = true, favRecent = false;
    private LinearLayout dealsBox;
    private TextView countLine;
    private final List<TextView> catChips = new ArrayList<>(), storeChips = new ArrayList<>();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.window(this);
        DealRepo.loadLocal(this);
        buildShell();
        if (!handleIntent(getIntent())) show(HOME);
        refresh(false);
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        handleIntent(i);
    }

    private int shownVersion = -1;

    @Override protected void onResume() {
        super.onResume();
        // favourites may have changed in the detail screen; login state may have changed in a page
        if (tab == FAVS || tab == WALLET || tab == ACCOUNT) show(tab);
        // the owner may have added / changed a deal in the admin screens
        else if (tab == HOME && shownVersion != -1 && shownVersion != DealRepo.version()) renderDeals();
    }

    private View.OnClickListener addDeal() {
        return new View.OnClickListener() { public void onClick(View v) { AddDealActivity.open(MainActivity.this, null); } };
    }

    /** Extras let the CI screenshot script jump to a screen: tab, cat, store, q, deal, fav. */
    private boolean handleIntent(Intent i) {
        if (i == null || i.getExtras() == null) return false;
        String t = i.getStringExtra("tab");
        if (i.hasExtra("cat")) cat = emptyToNull(i.getStringExtra("cat"));
        if (i.hasExtra("store")) store = emptyToNull(i.getStringExtra("store"));
        if (i.hasExtra("q")) query = i.getStringExtra("q");
        if (i.hasExtra("list")) grid = !"1".equals(i.getStringExtra("list"));
        if (i.hasExtra("recent")) favRecent = "1".equals(i.getStringExtra("recent"));
        int target = HOME;
        if ("cats".equals(t)) target = CATS;
        else if ("favs".equals(t)) target = FAVS;
        else if ("wallet".equals(t)) target = WALLET;
        else if ("account".equals(t)) target = ACCOUNT;
        show(target);
        String page = i.getStringExtra("page");
        if (page != null) PageActivity.open(this, page);
        String dealId = i.getStringExtra("deal");
        if (dealId != null) {
            Deal d = DealRepo.byId(dealId);
            if (d != null) DealViews.open(this, d);
        }
        return true;
    }

    private static String emptyToNull(String s) { return s == null || s.isEmpty() || "all".equals(s) ? null : s; }

    // ---------------------------------------------------------------- shell

    private void buildShell() {
        LinearLayout root = col(this);
        root.setBackgroundColor(BG);

        LinearLayout bar = row(this);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{ORANGE_DARK, ORANGE, SAFFRON});
        bar.setBackground(g);
        bar.setPadding(dp(this, 16), dp(this, 10), dp(this, 8), dp(this, 10));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_launcher);
        bar.addView(logo, lp(dp(this, 38), dp(this, 38)));
        LinearLayout titles = col(this);
        titles.setPadding(dp(this, 10), 0, 0, 0);
        titles.addView(tv(this, "बचत मेला", 21, 0xFFFFFFFF, true));
        titles.addView(tv(this, "Bachat Mela · रोज़ की बेस्ट डील्स", 12, 0xEEFFFFFF, false));
        bar.addView(titles, lpw(1));
        ImageView ref = icon(this, R.drawable.ic_refresh, 0xFFFFFFFF, 24);
        ref.setPadding(dp(this, 10), dp(this, 10), dp(this, 10), dp(this, 10));
        ref.setLayoutParams(lp(dp(this, 46), dp(this, 46)));
        ref.setContentDescription("रीफ्रेश / Refresh");
        ref.setBackgroundResource(android.R.drawable.list_selector_background);
        ref.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { refresh(true); } });
        bar.addView(ref);
        root.addView(bar, lp(MATCH, WRAP));

        banner = tv(this, "", 12, 0xFF7A4B00, false);
        banner.setBackgroundColor(0xFFFFF1C9);
        banner.setPadding(dp(this, 16), dp(this, 6), dp(this, 16), dp(this, 6));
        banner.setVisibility(View.GONE);
        root.addView(banner, lp(MATCH, WRAP));

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(MATCH, 0, 1));

        View div = new View(this);
        div.setBackgroundColor(DIVIDER);
        root.addView(div, lp(MATCH, 1));
        LinearLayout nav = row(this);
        nav.setBackgroundColor(SURFACE);
        for (int i = 0; i < 5; i++) {
            final int idx = i;
            LinearLayout it = col(this);
            it.setGravity(Gravity.CENTER);
            it.setPadding(0, dp(this, 7), 0, dp(this, 7));
            it.addView(icon(this, TAB_IC[i], TEXT2, 24));
            TextView l = tv(this, TAB_HI[i], 11, TEXT2, false);
            l.setGravity(Gravity.CENTER);
            l.setSingleLine(true);
            it.addView(l);
            it.setBackgroundResource(android.R.drawable.list_selector_background);
            it.setContentDescription(TAB_HI[i]);
            it.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { show(idx); } });
            nav.addView(it, lpw(1));
            tabViews[i] = it;
        }
        root.addView(nav, lp(MATCH, WRAP));
        setContentView(root);
    }

    private void show(int t) {
        tab = t;
        for (int i = 0; i < 5; i++) {
            int c = i == t ? ORANGE : TEXT2;
            ((ImageView) tabViews[i].getChildAt(0)).setColorFilter(c);
            TextView l = (TextView) tabViews[i].getChildAt(1);
            l.setTextColor(c);
            l.setTypeface(i == t ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        hideKeyboard();
        content.removeAllViews();
        View v;
        switch (t) {
            case CATS: v = categories(); break;
            case FAVS: v = favourites(); break;
            case WALLET: v = wallet(); break;
            case ACCOUNT: v = account(); break;
            default: v = home();
        }
        content.addView(v, new FrameLayout.LayoutParams(MATCH, MATCH));
    }

    @Override public void onBackPressed() {
        if (tab != HOME) { show(HOME); return; }
        if (cat != null || store != null || !query.isEmpty()) {
            cat = null; store = null; query = ""; show(HOME); return;
        }
        super.onBackPressed();
    }

    private void hideKeyboard() {
        View f = getCurrentFocus();
        if (f != null) {
            InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (im != null) im.hideSoftInputFromWindow(f.getWindowToken(), 0);
        }
    }

    private void refresh(final boolean manual) {
        if (manual) Toast.makeText(this, "नई डील्स ला रहे हैं…", Toast.LENGTH_SHORT).show();
        DealRepo.refresh(this, new DealRepo.Callback() {
            public void onDeals(List<Deal> deals, DealRepo.Source src, boolean offline) {
                if (isFinishing()) return;
                if (offline) {
                    banner.setText("आप ऑफ़लाइन हैं — सेव की हुई डील्स दिखा रहे हैं (Offline: showing saved deals)");
                    banner.setVisibility(View.VISIBLE);
                } else {
                    banner.setVisibility(View.GONE);
                }
                if (manual) Toast.makeText(MainActivity.this, offline ? "इंटरनेट नहीं मिला" : "डील्स अपडेट हो गईं", Toast.LENGTH_SHORT).show();
                if (tab == HOME) renderDeals();
                else if (tab == CATS) show(CATS);
            }
        });
    }

    // ---------------------------------------------------------------- home

    private View home() {
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        LinearLayout col = col(this);
        col.setPadding(0, 0, 0, dp(this, 16));
        sv.addView(col);

        LinearLayout search = row(this);
        search.setBackground(stroke(SURFACE, DIVIDER, dp(this, 1), dp(this, 24)));
        search.setPadding(dp(this, 14), 0, dp(this, 6), 0);
        search.addView(icon(this, R.drawable.ic_search, TEXT2, 22));
        final EditText et = new EditText(this);
        et.setHint("डील खोजें… (Search deals)");
        et.setText(query);
        et.setSingleLine(true);
        et.setTextSize(15);
        et.setBackground(null);
        et.setTextColor(TEXT);
        et.setHintTextColor(0xFF9C928A);
        et.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        et.setPadding(dp(this, 10), dp(this, 11), dp(this, 4), dp(this, 11));
        search.addView(et, lpw(1));
        final ImageView clear = icon(this, R.drawable.ic_close, TEXT2, 20);
        clear.setPadding(dp(this, 6), dp(this, 6), dp(this, 6), dp(this, 6));
        clear.setLayoutParams(lp(dp(this, 34), dp(this, 34)));
        clear.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
        clear.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { et.setText(""); } });
        search.addView(clear);
        et.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) {
                query = s.toString();
                clear.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
                renderDeals();
            }
        });
        col.addView(search, margins(lp(MATCH, WRAP), this, 12, 12, 12, 4));

        // category chips
        catChips.clear();
        LinearLayout cr = row(this);
        cr.setPadding(dp(this, 12), dp(this, 8), dp(this, 4), dp(this, 2));
        addCatChip(cr, null, "सभी · All", ORANGE);
        for (int i = 0; i < Cats.KEYS.length; i++) addCatChip(cr, Cats.KEYS[i], Cats.HI[i], Cats.COLOR[i]);
        col.addView(hscroll(cr));

        // store chips
        storeChips.clear();
        LinearLayout sr = row(this);
        sr.setPadding(dp(this, 12), dp(this, 6), dp(this, 4), dp(this, 2));
        TextView lbl = tv(this, "स्टोर:", 13, TEXT2, true);
        lbl.setPadding(0, 0, dp(this, 8), 0);
        sr.addView(lbl);
        addStoreChip(sr, null, "सभी");
        for (String s : Cats.STORES) addStoreChip(sr, s, s);
        col.addView(hscroll(sr));

        LinearLayout head = row(this);
        head.setPadding(dp(this, 16), dp(this, 10), dp(this, 8), dp(this, 2));
        countLine = tv(this, "", 14, TEXT, true);
        head.addView(countLine, lpw(1));
        final TextView toggle = tv(this, grid ? "☰ सूची" : "▦ ग्रिड", 13, ORANGE, true);
        toggle.setPadding(dp(this, 10), dp(this, 6), dp(this, 10), dp(this, 6));
        toggle.setBackground(round(CHIP, dp(this, 14)));
        toggle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                grid = !grid;
                toggle.setText(grid ? "☰ सूची" : "▦ ग्रिड");
                renderDeals();
            }
        });
        head.addView(toggle);
        col.addView(head, lp(MATCH, WRAP));

        dealsBox = col(this);
        dealsBox.setPadding(0, dp(this, 4), 0, 0);
        col.addView(dealsBox, lp(MATCH, WRAP));
        renderDeals();
        return sv;
    }

    private HorizontalScrollView hscroll(View v) {
        HorizontalScrollView h = new HorizontalScrollView(this);
        h.setHorizontalScrollBarEnabled(false);
        h.addView(v);
        return h;
    }

    private void addCatChip(LinearLayout parent, final String key, String label, final int color) {
        final TextView c = chip(this, label);
        c.setTag(key);
        c.setTag(R.id.tag_url, color);
        c.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { cat = key; styleChips(); renderDeals(); }
        });
        parent.addView(c);
        catChips.add(c);
    }

    private void addStoreChip(LinearLayout parent, final String key, String label) {
        final TextView c = chip(this, label);
        c.setTag(key);
        c.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { store = key; styleChips(); renderDeals(); }
        });
        parent.addView(c);
        storeChips.add(c);
    }

    private void styleChips() {
        for (TextView c : catChips) {
            Object k = c.getTag();
            boolean on = k == null ? cat == null : k.equals(cat);
            setChip(c, on, (Integer) c.getTag(R.id.tag_url));
        }
        for (TextView c : storeChips) {
            Object k = c.getTag();
            boolean on = k == null ? store == null : k.equals(store);
            setChip(c, on, k == null ? ORANGE : Cats.storeColor((String) k));
        }
    }

    static List<Deal> filter(List<Deal> all, String q, String cat, String store) {
        List<Deal> out = new ArrayList<>();
        String qq = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        for (Deal d : all) {
            if (cat != null) {
                if (Cats.LOOT.equals(cat)) { if (!d.isLoot()) continue; }
                else if (!cat.equals(d.category)) continue;
            }
            if (store != null && !store.equalsIgnoreCase(d.store)) continue;
            if (!qq.isEmpty()) {
                String hay = (d.title + " " + d.description + " " + d.store + " " + Cats.hi(d.category) + " " + Cats.en(d.category)).toLowerCase(Locale.ROOT);
                if (!hay.contains(qq)) continue;
            }
            out.add(d);
        }
        return out;
    }

    private void renderDeals() {
        shownVersion = DealRepo.version();
        if (dealsBox == null || tab != HOME) return;
        styleChips();
        List<Deal> l = filter(DealRepo.all(), query, cat, store);
        String what = cat == null ? "सभी डील्स" : Cats.hi(cat);
        if (store != null) what += " · " + store;
        countLine.setText(what + " (" + l.size() + ")");
        if (l.isEmpty()) {
            dealsBox.removeAllViews();
            TextView e = tv(this, "कोई डील नहीं मिली।\nNo deals match — फ़िल्टर बदलकर देखें।", 15, TEXT2, false);
            e.setGravity(Gravity.CENTER);
            e.setPadding(dp(this, 24), dp(this, 48), dp(this, 24), dp(this, 48));
            dealsBox.addView(e, lp(MATCH, WRAP));
            return;
        }
        DealViews.fill(this, dealsBox, l, grid);
    }

    // ---------------------------------------------------------------- categories

    private View categories() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = col(this);
        col.setPadding(dp(this, 6), 0, dp(this, 6), dp(this, 16));
        sv.addView(col);
        col.addView(sectionTitle(this, "श्रेणियाँ", "Categories"));
        List<Deal> all = DealRepo.all();
        for (int i = 0; i < Cats.KEYS.length; i += 2) {
            LinearLayout r = row(this);
            r.setBaselineAligned(false);
            for (int j = i; j < i + 2 && j < Cats.KEYS.length; j++) {
                final String key = Cats.KEYS[j];
                int n = filter(all, "", key, null).size();
                LinearLayout tile = col(this);
                tile.setPadding(dp(this, 14), dp(this, 16), dp(this, 14), dp(this, 16));
                GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                        new int[]{Cats.COLOR[j], (Cats.COLOR[j] & 0x00FFFFFF) | 0xAA000000});
                g.setCornerRadius(dp(this, 14));
                tile.setBackground(g);
                tile.setElevation(dp(this, 2));
                TextView initial = tv(this, Cats.HI[j].substring(0, 1), 26, 0xFFFFFFFF, true);
                tile.addView(initial);
                tile.addView(ellipsize(tv(this, Cats.HI[j], 16, 0xFFFFFFFF, true), 2));
                tile.addView(tv(this, Cats.EN[j], 12, 0xE6FFFFFF, false));
                tile.addView(tv(this, n + " डील्स →", 13, 0xFFFFFFFF, true), margins(lp(WRAP, WRAP), this, 0, 8, 0, 0));
                tile.setMinimumHeight(dp(this, 140));
                tile.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { cat = key; store = null; query = ""; show(HOME); }
                });
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, MATCH, 1);
                p.setMargins(dp(this, 6), dp(this, 6), dp(this, 6), dp(this, 6));
                r.addView(tile, p);
            }
            col.addView(r, lp(MATCH, WRAP));
        }
        col.addView(sectionTitle(this, "स्टोर के हिसाब से", "By store"));
        LinearLayout sr = col(this);
        for (final String s : Cats.STORES) {
            int n = filter(all, "", null, s).size();
            LinearLayout r = row(this);
            r.setPadding(dp(this, 14), dp(this, 12), dp(this, 14), dp(this, 12));
            r.addView(storeBadge(this, s));
            TextView t = tv(this, n + " डील्स", 14, TEXT, false);
            t.setPadding(dp(this, 12), 0, 0, 0);
            r.addView(t, lpw(1));
            r.addView(tv(this, "देखें →", 13, ORANGE, true));
            Ui.ripple(r, SURFACE, dp(this, 10));
            r.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { store = s; cat = null; query = ""; show(HOME); }
            });
            sr.addView(r, margins(lp(MATCH, WRAP), this, 6, 3, 6, 3));
        }
        col.addView(sr);
        return sv;
    }

    // ---------------------------------------------------------------- favourites + recent

    private View favourites() {
        LinearLayout outer = col(this);
        LinearLayout seg = row(this);
        seg.setPadding(dp(this, 12), dp(this, 12), dp(this, 12), dp(this, 6));
        final List<Deal> favs = Saved.favourites(this), recent = Saved.recent(this);
        TextView a = chip(this, "♥ पसंदीदा (" + favs.size() + ")");
        TextView b = chip(this, "हाल ही में देखे (" + recent.size() + ")");
        setChip(a, !favRecent, ORANGE);
        setChip(b, favRecent, ORANGE);
        a.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { favRecent = false; show(FAVS); } });
        b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { favRecent = true; show(FAVS); } });
        seg.addView(a);
        seg.addView(b);
        outer.addView(seg, lp(MATCH, WRAP));

        ScrollView sv = new ScrollView(this);
        LinearLayout col = col(this);
        col.setPadding(0, 0, 0, dp(this, 16));
        sv.addView(col);
        outer.addView(sv, new LinearLayout.LayoutParams(MATCH, 0, 1));
        List<Deal> l = favRecent ? recent : favs;
        if (l.isEmpty()) {
            TextView e = tv(this, favRecent
                    ? "अभी तक कोई डील नहीं देखी।\nRecently viewed deals will appear here."
                    : "अभी कोई डील सेव नहीं है।\nडील खोलकर ♥ सेव करें दबाएँ।\nSaved deals will appear here.", 15, TEXT2, false);
            e.setGravity(Gravity.CENTER);
            e.setPadding(dp(this, 24), dp(this, 64), dp(this, 24), dp(this, 24));
            col.addView(e, lp(MATCH, WRAP));
            return outer;
        }
        if (!favRecent) {
            double save = 0;
            for (Deal d : l) save += d.savings();
            TextView t = tv(this, "सेव की गई डील्स पर कुल संभावित बचत: " + Deal.rupees(save), 13, GREEN, true);
            t.setBackground(round(GREEN_LIGHT, dp(this, 10)));
            t.setPadding(dp(this, 12), dp(this, 8), dp(this, 12), dp(this, 8));
            col.addView(t, margins(lp(MATCH, WRAP), this, 12, 2, 12, 4));
        }
        LinearLayout box = col(this);
        DealViews.fill(this, box, l, false);
        col.addView(box, lp(MATCH, WRAP));
        if (favRecent) {
            TextView clr = tv(this, "इतिहास साफ़ करें · Clear history", 13, RED, true);
            clr.setGravity(Gravity.CENTER);
            clr.setPadding(dp(this, 12), dp(this, 14), dp(this, 12), dp(this, 14));
            clr.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { Saved.clearRecent(MainActivity.this); show(FAVS); }
            });
            col.addView(clr, lp(MATCH, WRAP));
        }
        return outer;
    }

    // ---------------------------------------------------------------- wallet

    private int gen = 0;   // bumps on every tab render so late network replies don't draw on another tab
    private Wallet lastWallet;
    private String profileUpi = "";

    private ScrollView pageScroll(LinearLayout col) {
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        col.setPadding(dp(this, 16), dp(this, 4), dp(this, 16), dp(this, 24));
        sv.addView(col);
        return sv;
    }

    private View loginPrompt(String head, String sub) {
        LinearLayout b = box(this);
        b.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView ic = icon(this, R.drawable.ic_wallet, ORANGE, 56);
        b.addView(ic);
        TextView h = tv(this, head, 19, TEXT, true);
        h.setGravity(Gravity.CENTER);
        h.setPadding(0, dp(this, 8), 0, dp(this, 4));
        b.addView(h, lp(MATCH, WRAP));
        TextView s = tv(this, sub, 14, TEXT2, false);
        s.setGravity(Gravity.CENTER);
        b.addView(s, lp(MATCH, WRAP));
        TextView lg = button(this, "लॉगिन करें", ORANGE);
        lg.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { PageActivity.open(MainActivity.this, PageActivity.LOGIN); } });
        b.addView(lg);
        TextView rg = button(this, "नया अकाउंट बनाएँ", GREEN);
        rg.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { PageActivity.open(MainActivity.this, PageActivity.REGISTER); } });
        b.addView(rg);
        TextView n = tv(this, "डील्स देखना और ख़रीदना बिना लॉगिन भी चलता है।", 12, TEXT2, false);
        n.setGravity(Gravity.CENTER);
        n.setPadding(0, dp(this, 8), 0, 0);
        b.addView(n, lp(MATCH, WRAP));
        return b;
    }

    private View wallet() {
        final int g = ++gen;
        final LinearLayout col = col(this);
        ScrollView sv = pageScroll(col);
        if (!Fb.loggedIn(this)) {
            col.addView(loginPrompt("कैशबैक वॉलेट", "लॉगिन करके ख़रीदें — हर ऑर्डर पर कैशबैक यहाँ जुड़ेगा और ₹100 होते ही UPI में निकालें।"));
            return sv;
        }
        final TextView wait = tv(this, "वॉलेट लोड हो रहा है…", 14, TEXT2, false);
        wait.setGravity(Gravity.CENTER);
        wait.setPadding(0, dp(this, 40), 0, 0);
        col.addView(wait, lp(MATCH, WRAP));
        Fb.run(new Fb.Job<Wallet>() {
            public Wallet call() throws Exception {
                Wallet w = Wallet.load(MainActivity.this);
                try { profileUpi = Fb.str(Fb.profile(MainActivity.this), "upiId"); } catch (Exception ignored) { }
                return w;
            }
        }, new Fb.Done<Wallet>() {
            public void ok(Wallet w) { if (g == gen && tab == WALLET) { lastWallet = w; renderWallet(col, w); } }
            public void fail(Exception e) { if (g == gen && tab == WALLET) wait.setText(Fb.hindi(e)); }
        });
        return sv;
    }

    private View amountTile(String label, double v, int color, int bg) {
        LinearLayout t = col(this);
        t.setBackground(round(bg, dp(this, 12)));
        t.setPadding(dp(this, 12), dp(this, 12), dp(this, 12), dp(this, 12));
        t.addView(tv(this, label, 12, TEXT2, true));
        t.addView(tv(this, Deal.rupeesExact(v), 20, color, true));
        return t;
    }

    private void renderWallet(LinearLayout col, final Wallet w) {
        col.removeAllViews();
        LinearLayout big = col(this);
        GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF1E9E4A, 0xFF13803A});
        gd.setCornerRadius(dp(this, 16));
        big.setBackground(gd);
        big.setPadding(dp(this, 18), dp(this, 16), dp(this, 18), dp(this, 16));
        big.addView(tv(this, "निकालने के लिए उपलब्ध · Available", 13, 0xE6FFFFFF, true));
        big.addView(tv(this, Deal.rupeesExact(w.available()), 34, 0xFFFFFFFF, true));
        big.addView(tv(this, "पक्का कैशबैक − निकाला गया − पेंडिंग निकासी", 11, 0xCCFFFFFF, false));
        TextView wd = tv(this, "पैसे निकालें (UPI)", 15, 0xFF13803A, true);
        wd.setId(R.id.b_withdraw);
        wd.setGravity(Gravity.CENTER);
        wd.setPadding(dp(this, 14), dp(this, 10), dp(this, 14), dp(this, 10));
        Ui.ripple(wd, 0xFFFFFFFF, dp(this, 20));
        wd.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { withdrawDialog(w); } });
        big.addView(wd, margins(lp(MATCH, WRAP), this, 0, 12, 0, 0));
        col.addView(big, margins(lp(MATCH, WRAP), this, 0, 12, 0, 0));

        LinearLayout r = row(this);
        r.setBaselineAligned(false);
        r.addView(amountTile("पेंडिंग", w.pending, 0xFFB7791F, 0xFFFFF4D6), new LinearLayout.LayoutParams(0, WRAP, 1));
        View g1 = new View(this); r.addView(g1, lp(dp(this, 8), 1));
        r.addView(amountTile("पक्का", w.confirmed, GREEN, GREEN_LIGHT), new LinearLayout.LayoutParams(0, WRAP, 1));
        View g2 = new View(this); r.addView(g2, lp(dp(this, 8), 1));
        r.addView(amountTile("निकाला गया", w.paid, 0xFF2D6CDF, 0xFFE7EFFC), new LinearLayout.LayoutParams(0, WRAP, 1));
        col.addView(r, margins(lp(MATCH, WRAP), this, 0, 10, 0, 0));
        if (w.pendingWithdraw > 0) col.addView(tv(this, "निकासी प्रोसेस में: " + Deal.rupeesExact(w.pendingWithdraw), 13, 0xFFB7791F, true), margins(lp(WRAP, WRAP), this, 0, 8, 0, 0));

        TextView info = tv(this, "• कैशबैक स्टोर से पक्का होने में 30–60 दिन लगते हैं (रिटर्न का समय ख़त्म होने के बाद)।\n"
                + "• कम से कम ₹100 पक्का होने पर निकाल सकते हैं।\n• भुगतान हाथ से UPI में होता है — अनुरोध के बाद 7 कामकाजी दिन तक।\n"
                + "• सिर्फ़ लॉगिन रहते \"ख़रीदें\" दबाकर किए ऑर्डर गिने जाते हैं।", 12, 0xFF7A4B00, false);
        info.setLineSpacing(0, 1.15f);
        info.setBackground(round(0xFFFFF1C9, dp(this, 12)));
        info.setPadding(dp(this, 12), dp(this, 10), dp(this, 12), dp(this, 10));
        col.addView(info, margins(lp(MATCH, WRAP), this, 0, 12, 0, 0));

        TextView my = link(this, "मेरी ख़रीदारी (क्लिक) देखें →");
        my.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { PageActivity.open(MainActivity.this, PageActivity.CLICKS); } });
        col.addView(my);

        col.addView(sectionTitleFlat("कैशबैक इतिहास"));
        if (w.cashback.isEmpty()) col.addView(muted("अभी कोई कैशबैक नहीं। लॉगिन रहते किसी डील पर \"ख़रीदें\" दबाकर ऑर्डर करें।"));
        for (Map<String, Object> m : w.cashback) col.addView(historyRow(Fb.str(m, "store").isEmpty() ? "कैशबैक" : Fb.str(m, "store") + " कैशबैक",
                Fb.str(m, "note"), Fb.date(m, "createdAt"), Fb.num(m, "amount"), Fb.str(m, "status")));
        col.addView(sectionTitleFlat("निकासी इतिहास"));
        if (w.withdrawals.isEmpty()) col.addView(muted("अभी कोई निकासी नहीं।"));
        for (Map<String, Object> m : w.withdrawals) col.addView(historyRow("UPI: " + Fb.str(m, "upiId"), Fb.str(m, "note"),
                Fb.date(m, "createdAt"), Fb.num(m, "amount"), Fb.str(m, "status")));
    }

    private TextView sectionTitleFlat(String s) {
        TextView t = tv(this, s, 15, TEXT, true);
        t.setPadding(0, dp(this, 18), 0, dp(this, 2));
        return t;
    }

    private TextView muted(String s) {
        TextView t = tv(this, s, 13, TEXT2, false);
        t.setPadding(0, dp(this, 6), 0, 0);
        return t;
    }

    private View historyRow(String title, String note, java.util.Date when, double amt, String status) {
        LinearLayout b = box(this);
        b.setPadding(dp(this, 14), dp(this, 10), dp(this, 14), dp(this, 10));
        LinearLayout r = row(this);
        LinearLayout l = col(this);
        l.addView(tv(this, title, 14, TEXT, true));
        l.addView(tv(this, Fb.when(when) + (note == null || note.isEmpty() ? "" : " · " + note), 12, TEXT2, false));
        r.addView(l, lpw(1));
        LinearLayout rt = col(this);
        rt.setGravity(Gravity.END);
        rt.addView(tv(this, Deal.rupeesExact(amt), 15, TEXT, true));
        rt.addView(tv(this, Wallet.statusHi(status), 12, Wallet.statusColor(status), true));
        r.addView(rt);
        b.addView(r);
        LinearLayout.LayoutParams p = lp(MATCH, WRAP);
        p.setMargins(0, dp(this, 6), 0, 0);
        b.setLayoutParams(p);
        return b;
    }

    private void withdrawDialog(final Wallet w) {
        LinearLayout f = col(this);
        f.setPadding(dp(this, 20), dp(this, 8), dp(this, 20), 0);
        f.addView(tv(this, "उपलब्ध: " + Deal.rupeesExact(w.available()) + "  ·  कम से कम " + Deal.rupees(Wallet.MIN_WITHDRAW), 14, GREEN, true));
        final EditText amt = field(this, "राशि ₹ (कम से कम 100)", R.id.f_amount, InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        f.addView(amt);
        final EditText upi = field(this, "UPI ID (जैसे naam@okaxis)", R.id.f_upi, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        upi.setText(profileUpi);
        f.addView(upi);
        final TextView err = errorText(this);
        f.addView(err);
        f.addView(muted("भुगतान हाथ से किया जाता है, 7 कामकाजी दिन तक लग सकते हैं। UPI ID ध्यान से जाँच लें।"));
        final AlertDialog d = new AlertDialog.Builder(this).setTitle("पैसे निकालें").setView(f)
                .setPositiveButton("अनुरोध भेजें", null).setNegativeButton("रद्द करें", null).create();
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface di) {
                final Button ok = d.getButton(AlertDialog.BUTTON_POSITIVE);
                ok.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        double a;
                        try { a = Double.parseDouble(amt.getText().toString().trim()); } catch (Exception e) { a = 0; }
                        final String u = upi.getText().toString().trim();
                        StringBuilder sb = new StringBuilder();
                        if (a < Wallet.MIN_WITHDRAW) sb.append("• कम से कम ₹100 निकाल सकते हैं।\n");
                        else if (a > w.available() + 0.001) sb.append("• आपके पास सिर्फ़ ").append(Deal.rupeesExact(w.available())).append(" उपलब्ध है।\n");
                        if (!validUpi(u)) sb.append("• UPI ID सही नहीं है (जैसे naam@okaxis या 98xxxxxx10@ybl)।\n");
                        if (sb.length() > 0) { showError(err, sb.toString().trim()); return; }
                        showError(err, "");
                        ok.setEnabled(false);
                        final double amount = Math.floor(a * 100) / 100.0;
                        Fb.run(new Fb.Job<Boolean>() {
                            public Boolean call() throws Exception {
                                Map<String, Object> m = new LinkedHashMap<>();
                                m.put("uid", Fb.uid(MainActivity.this));
                                m.put("email", Fb.email(MainActivity.this));
                                m.put("amount", amount);
                                m.put("upiId", u);
                                m.put("status", "pending");
                                m.put("note", "");
                                m.put("createdAt", new java.util.Date());
                                Fb.createDoc(MainActivity.this, "withdrawals", null, m);
                                if (!u.equals(profileUpi)) {
                                    Map<String, Object> p = new LinkedHashMap<>();
                                    p.put("upiId", u);
                                    try { Fb.patchDoc(MainActivity.this, "users/" + Fb.uid(MainActivity.this), p); } catch (Exception ignored) { }
                                }
                                return true;
                            }
                        }, new Fb.Done<Boolean>() {
                            public void ok(Boolean v) {
                                d.dismiss();
                                Toast.makeText(MainActivity.this, "अनुरोध भेज दिया — 7 कामकाजी दिन में UPI में आएगा।", Toast.LENGTH_LONG).show();
                                if (tab == WALLET) show(WALLET);
                            }
                            public void fail(Exception e) { ok.setEnabled(true); showError(err, Fb.hindi(e)); }
                        });
                    }
                });
            }
        });
        d.show();
    }

    // ---------------------------------------------------------------- account

    private View menuRow(String label, int color, View.OnClickListener l) {
        LinearLayout r = row(this);
        r.setPadding(dp(this, 16), dp(this, 14), dp(this, 16), dp(this, 14));
        r.addView(tv(this, label, 15, color, true), lpw(1));
        r.addView(tv(this, "›", 20, TEXT2, false));
        Ui.ripple(r, SURFACE, dp(this, 12));
        r.setOnClickListener(l);
        LinearLayout.LayoutParams p = lp(MATCH, WRAP);
        p.setMargins(0, dp(this, 8), 0, 0);
        r.setLayoutParams(p);
        r.setElevation(dp(this, 1));
        return r;
    }

    private View.OnClickListener page(final String p) {
        return new View.OnClickListener() { public void onClick(View v) { PageActivity.open(MainActivity.this, p); } };
    }

    private View account() {
        final int g = ++gen;
        final LinearLayout col = col(this);
        ScrollView sv = pageScroll(col);
        if (!Fb.loggedIn(this)) {
            LinearLayout b = box(this);
            b.addView(tv(this, "आप लॉगिन नहीं हैं", 18, TEXT, true));
            b.addView(tv(this, "डील्स देखने और ख़रीदने के लिए लॉगिन ज़रूरी नहीं। कैशबैक पाने के लिए अकाउंट बनाएँ।", 13, TEXT2, false));
            TextView lg = button(this, "लॉगिन करें", ORANGE);
            lg.setOnClickListener(page(PageActivity.LOGIN));
            b.addView(lg);
            TextView rg = button(this, "नया अकाउंट बनाएँ", GREEN);
            rg.setOnClickListener(page(PageActivity.REGISTER));
            b.addView(rg);
            col.addView(b);
            col.addView(menuRow("बचत कैलकुलेटर", TEXT, page(PageActivity.CALC)));
            col.addView(menuRow("जानकारी और प्राइवेसी नीति", TEXT, page(PageActivity.ABOUT)));
            return sv;
        }
        final LinearLayout prof = box(this);
        String nm = Fb.cachedName(this);
        final TextView name = tv(this, nm.isEmpty() ? "नमस्ते!" : "नमस्ते, " + nm, 19, TEXT, true);
        prof.addView(name);
        prof.addView(tv(this, Fb.email(this), 14, TEXT2, false));
        LinearLayout uidRow = row(this);
        uidRow.addView(tv(this, "UID: " + Fb.uid(this), 12, TEXT2, false), lpw(1));
        TextView copy = smallButton(this, "कॉपी", ORANGE);
        copy.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { copyText("UID", Fb.uid(MainActivity.this)); }
        });
        uidRow.addView(copy);
        prof.addView(uidRow, margins(lp(MATCH, WRAP), this, 0, 6, 0, 0));
        final TextView verify = tv(this, "ईमेल स्थिति देख रहे हैं…", 13, TEXT2, true);
        verify.setPadding(0, dp(this, 8), 0, 0);
        prof.addView(verify);
        final LinearLayout verifyRow = row(this);
        prof.addView(verifyRow);
        col.addView(prof);

        final LinearLayout refBox = box(this);
        refBox.addView(tv(this, "दोस्तों को बुलाएँ", 15, TEXT, true));
        final TextView code = tv(this, "रेफ़रल कोड: " + Fb.referralCode(Fb.uid(this)), 16, ORANGE_DARK, true);
        refBox.addView(code);
        TextView share = smallButton(this, "कोड शेयर करें", GREEN);
        share.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Intent s = new Intent(Intent.ACTION_SEND);
                s.setType("text/plain");
                s.putExtra(Intent.EXTRA_TEXT, "बचत मेला ऐप पर रोज़ की बेस्ट डील्स और कैशबैक! रजिस्टर करते समय मेरा रेफ़रल कोड डालें: "
                        + Fb.referralCode(Fb.uid(MainActivity.this)));
                startActivity(Intent.createChooser(s, "रेफ़रल कोड शेयर करें"));
            }
        });
        refBox.addView(share, margins(lp(WRAP, WRAP), this, 0, 8, 0, 0));
        col.addView(refBox);

        final LinearLayout upiBox = box(this);
        final TextView upiT = tv(this, "UPI ID: …", 15, TEXT, true);
        LinearLayout ur = row(this);
        ur.addView(upiT, lpw(1));
        TextView edit = smallButton(this, "बदलें", ORANGE);
        edit.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { editUpi(upiT); } });
        ur.addView(edit);
        upiBox.addView(ur);
        upiBox.addView(tv(this, "कैशबैक इसी UPI ID पर भेजा जाएगा।", 12, TEXT2, false));
        col.addView(upiBox);

        col.addView(menuRow("मेरी ख़रीदारी", TEXT, page(PageActivity.CLICKS)));
        col.addView(menuRow("कैशबैक वॉलेट", TEXT, new View.OnClickListener() { public void onClick(View v) { show(WALLET); } }));
        final LinearLayout adminSlot = col(this);
        col.addView(adminSlot, lp(MATCH, WRAP));
        if (Fb.isAdminCached(this)) { adminSlot.addView(menuRow("एडमिन पैनल", ORANGE_DARK, page(PageActivity.ADMIN))); adminSlot.addView(menuRow("डील जोड़ें", ORANGE_DARK, addDeal())); }
        col.addView(menuRow("बचत कैलकुलेटर", TEXT, page(PageActivity.CALC)));
        col.addView(menuRow("जानकारी और प्राइवेसी नीति", TEXT, page(PageActivity.ABOUT)));
        col.addView(menuRow("लॉगआउट", TEXT, new View.OnClickListener() {
            public void onClick(View v) {
                Fb.logout(MainActivity.this);
                Toast.makeText(MainActivity.this, "लॉगआउट हो गया", Toast.LENGTH_SHORT).show();
                show(ACCOUNT);
            }
        }));
        col.addView(menuRow("अकाउंट डिलीट करें", RED, new View.OnClickListener() { public void onClick(View v) { deleteDialog(); } }));

        Fb.run(new Fb.Job<Object[]>() {
            public Object[] call() throws Exception {
                Map<String, Object> p = Fb.profile(MainActivity.this);
                boolean ver = false, adm = false;
                try { ver = Fb.emailVerified(MainActivity.this); } catch (Exception ignored) { }
                try { adm = Fb.checkAdmin(MainActivity.this); } catch (Exception ignored) { }
                return new Object[]{p, ver, adm};
            }
        }, new Fb.Done<Object[]>() {
            @SuppressWarnings("unchecked")
            public void ok(Object[] r) {
                if (g != gen || tab != ACCOUNT) return;
                Map<String, Object> p = (Map<String, Object>) r[0];
                String n = Fb.str(p, "name");
                Fb.cacheName(MainActivity.this, n);
                name.setText(n.isEmpty() ? "नमस्ते!" : "नमस्ते, " + n);
                profileUpi = Fb.str(p, "upiId");
                upiT.setText("UPI ID: " + (profileUpi.isEmpty() ? "अभी नहीं जोड़ा" : profileUpi));
                if (!Fb.str(p, "referralCode").isEmpty()) code.setText("रेफ़रल कोड: " + Fb.str(p, "referralCode"));
                boolean ver = (Boolean) r[1];
                verify.setText(ver ? "✓ ईमेल वेरिफ़ाइड है" : "ईमेल अभी वेरिफ़ाई नहीं हुआ — inbox में लिंक दबाएँ");
                verify.setTextColor(ver ? GREEN : 0xFFB7791F);
                verifyRow.removeAllViews();
                if (!ver) {
                    TextView again = smallButton(MainActivity.this, "वेरिफ़िकेशन ईमेल फिर भेजें", ORANGE);
                    again.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            Fb.run(new Fb.Job<Boolean>() {
                                public Boolean call() throws Exception { Fb.sendVerify(MainActivity.this); return true; }
                            }, new Fb.Done<Boolean>() {
                                public void ok(Boolean v) { Toast.makeText(MainActivity.this, "ईमेल भेज दिया", Toast.LENGTH_SHORT).show(); }
                                public void fail(Exception e) { Toast.makeText(MainActivity.this, Fb.hindi(e), Toast.LENGTH_LONG).show(); }
                            });
                        }
                    });
                    verifyRow.addView(again, margins(lp(WRAP, WRAP), MainActivity.this, 0, 6, 0, 0));
                }
                adminSlot.removeAllViews();
                if ((Boolean) r[2]) { adminSlot.addView(menuRow("एडमिन पैनल", ORANGE_DARK, page(PageActivity.ADMIN))); adminSlot.addView(menuRow("डील जोड़ें", ORANGE_DARK, addDeal())); }
            }
            public void fail(Exception e) {
                if (g != gen || tab != ACCOUNT) return;
                verify.setText(Fb.hindi(e));
                if (e instanceof Fb.FbError && Fb.hindi(e).startsWith("फिर से लॉगिन")) { Fb.logout(MainActivity.this); show(ACCOUNT); }
            }
        });
        return sv;
    }

    private void copyText(String label, String s) {
        android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText(label, s));
        Toast.makeText(this, label + " कॉपी हुआ", Toast.LENGTH_SHORT).show();
    }

    private void editUpi(final TextView upiT) {
        LinearLayout f = col(this);
        f.setPadding(dp(this, 20), dp(this, 8), dp(this, 20), 0);
        final EditText upi = field(this, "UPI ID (जैसे naam@okaxis)", R.id.f_upi, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        upi.setText(profileUpi);
        f.addView(upi);
        final TextView err = errorText(this);
        f.addView(err);
        final AlertDialog d = new AlertDialog.Builder(this).setTitle("UPI ID").setView(f)
                .setPositiveButton("सेव करें", null).setNegativeButton("रद्द करें", null).create();
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface di) {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        final String u = upi.getText().toString().trim();
                        if (!validUpi(u)) { showError(err, "UPI ID सही नहीं है (जैसे naam@okaxis)।"); return; }
                        Fb.run(new Fb.Job<Boolean>() {
                            public Boolean call() throws Exception {
                                Map<String, Object> p = new LinkedHashMap<>();
                                p.put("upiId", u);
                                Fb.patchDoc(MainActivity.this, "users/" + Fb.uid(MainActivity.this), p);
                                return true;
                            }
                        }, new Fb.Done<Boolean>() {
                            public void ok(Boolean v) { profileUpi = u; upiT.setText("UPI ID: " + u); d.dismiss(); Toast.makeText(MainActivity.this, "UPI ID सेव हुई", Toast.LENGTH_SHORT).show(); }
                            public void fail(Exception e) { showError(err, Fb.hindi(e)); }
                        });
                    }
                });
            }
        });
        d.show();
    }

    private void deleteDialog() {
        LinearLayout f = col(this);
        f.setPadding(dp(this, 20), dp(this, 8), dp(this, 20), 0);
        f.addView(tv(this, "आपका अकाउंट, नाम, ईमेल और UPI ID हटा दिए जाएँगे। बचा हुआ कैशबैक भी चला जाएगा। पक्का करने के लिए पासवर्ड डालें।", 14, TEXT, false));
        final EditText pass = field(this, "पासवर्ड", R.id.f_pass, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        f.addView(pass);
        final TextView err = errorText(this);
        f.addView(err);
        final AlertDialog d = new AlertDialog.Builder(this).setTitle("अकाउंट डिलीट करें?").setView(f)
                .setPositiveButton("हमेशा के लिए डिलीट करें", null).setNegativeButton("रद्द करें", null).create();
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface di) {
                final Button ok = d.getButton(AlertDialog.BUTTON_POSITIVE);
                ok.setTextColor(RED);
                ok.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        final String p = pass.getText().toString();
                        if (p.isEmpty()) { showError(err, "पासवर्ड डालें।"); return; }
                        ok.setEnabled(false);
                        Fb.run(new Fb.Job<Boolean>() {
                            public Boolean call() throws Exception { Fb.deleteAccount(MainActivity.this, p); return true; }
                        }, new Fb.Done<Boolean>() {
                            public void ok(Boolean v) {
                                d.dismiss();
                                android.util.Log.i("BM_ACCOUNT", "account deleted");
                                Toast.makeText(MainActivity.this, "अकाउंट डिलीट हो गया", Toast.LENGTH_LONG).show();
                                show(ACCOUNT);
                            }
                            public void fail(Exception e) { ok.setEnabled(true); showError(err, Fb.hindi(e)); }
                        });
                    }
                });
            }
        });
        d.show();
    }
}
