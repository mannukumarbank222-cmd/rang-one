package app.bachatmela.deals;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import static app.bachatmela.deals.Ui.*;

/** Native deal detail. "Buy" hands the link to the store's app or the browser — no in-app WebView. */
public class DetailActivity extends Activity {
    private Deal d;
    private ImageView favIcon;
    private TextView favText;
    private LinearLayout cashBox;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.window(this);
        String id = getIntent().getStringExtra("id");
        d = id == null ? null : DealRepo.byId(id);
        if (d == null) {
            try { d = Deal.fromJson(new JSONObject(getIntent().getStringExtra("json"))); } catch (Exception e) { finish(); return; }
        }
        Saved.addRecent(this, d);
        build();
    }

    private void build() {
        LinearLayout root = col(this);
        root.setBackgroundColor(BG);

        LinearLayout bar = row(this);
        bar.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{ORANGE_DARK, ORANGE, SAFFRON}));
        bar.setPadding(dp(this, 4), dp(this, 4), dp(this, 4), dp(this, 4));
        ImageView back = barIcon(R.drawable.ic_back, "वापस / Back");
        back.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { finish(); } });
        bar.addView(back);
        TextView title = tv(this, "डील की जानकारी", 18, 0xFFFFFFFF, true);
        title.setPadding(dp(this, 6), 0, 0, 0);
        bar.addView(title, lpw(1));
        ImageView share = barIcon(R.drawable.ic_share, "शेयर करें / Share");
        share.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { share(); } });
        bar.addView(share);
        root.addView(bar, lp(MATCH, WRAP));

        ScrollView sv = new ScrollView(this);
        LinearLayout col = col(this);
        sv.addView(col);
        root.addView(sv, new LinearLayout.LayoutParams(MATCH, 0, 1));

        FrameLayout imgBox = new FrameLayout(this);
        imgBox.setBackground(round(SURFACE, dp(this, 16)));
        imgBox.setClipToOutline(true);
        SquareImageView iv = new SquareImageView(this);
        iv.ratio = 0.7f;   // big, but leaves the price and cashback box on the first screen
        imgBox.addView(iv, new FrameLayout.LayoutParams(MATCH, WRAP));
        ImageLoader.get(this).load(d, iv);
        if (d.percentOff() > 0) {
            TextView off = offBadge(this, d.percentOff());
            off.setTextSize(14);
            FrameLayout.LayoutParams op = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP | Gravity.START);
            op.setMargins(dp(this, 12), dp(this, 12), 0, 0);
            imgBox.addView(off, op);
        }
        // keep the photo from taking the whole screen
        LinearLayout.LayoutParams ip = lp(MATCH, WRAP);
        ip.setMargins(dp(this, 24), dp(this, 12), dp(this, 24), 0);
        col.addView(imgBox, ip);

        LinearLayout info = col(this);
        info.setPadding(dp(this, 16), dp(this, 14), dp(this, 16), dp(this, 16));
        LinearLayout badges = row(this);
        badges.addView(storeBadge(this, d.store));
        TextView catT = tv(this, Cats.hi(d.category) + " · " + Cats.en(d.category), 12, TEXT2, false);
        catT.setPadding(dp(this, 8), 0, 0, 0);
        badges.addView(catT);
        info.addView(badges);
        info.addView(tv(this, d.title, 19, TEXT, true), margins(lp(MATCH, WRAP), this, 0, 8, 0, 8));

        LinearLayout pr = row(this);
        pr.setGravity(Gravity.BOTTOM);
        pr.addView(tv(this, Deal.rupees(d.price), 28, TEXT, true));
        if (d.hasMrp()) {
            TextView mrp = strike(tv(this, "MRP " + Deal.rupees(d.mrp), 15, TEXT2, false));
            mrp.setPadding(dp(this, 10), 0, 0, dp(this, 4));
            pr.addView(mrp);
            if (d.percentOff() > 0) {
                TextView pct = tv(this, d.percentOff() + "% छूट", 15, d.isLoot() ? RED : GREEN, true);
                pct.setPadding(dp(this, 10), 0, 0, dp(this, 4));
                pr.addView(pct);
            }
        }
        info.addView(pr);

        if (d.hasMrp()) {
            TextView save = tv(this, "आप बचाते हैं " + Deal.rupees(d.savings()) + "  ·  You save " + Deal.rupees(d.savings()), 15, GREEN, true);
            save.setBackground(round(GREEN_LIGHT, dp(this, 10)));
            save.setPadding(dp(this, 12), dp(this, 10), dp(this, 12), dp(this, 10));
            info.addView(save, margins(lp(MATCH, WRAP), this, 0, 12, 0, 0));
        } else {
            TextView save = tv(this, "दाम " + d.store + " पर अभी का — ख़रीदने से पहले स्टोर में देख लें", 13, TEXT2, false);
            info.addView(save, margins(lp(MATCH, WRAP), this, 0, 6, 0, 0));
        }

        cashBox = col(this);
        info.addView(cashBox, margins(lp(MATCH, WRAP), this, 0, 10, 0, 0));
        fillCashback();

        info.addView(tv(this, "विवरण · Description", 15, TEXT, true), margins(lp(WRAP, WRAP), this, 0, 16, 0, 4));
        TextView desc = tv(this, d.description, 14, TEXT, false);
        desc.setLineSpacing(0, 1.15f);
        info.addView(desc);
        TextView note = tv(this, "दाम और स्टॉक स्टोर पर बदल सकते हैं। ख़रीदारी " + d.store
                + " पर होगी। यह लिंक affiliate हो सकता है — आपके लिए दाम नहीं बदलता।", 12, TEXT2, false);
        info.addView(note, margins(lp(MATCH, WRAP), this, 0, 14, 0, 0));
        col.addView(info);

        // bottom action bar
        View div = new View(this);
        div.setBackgroundColor(DIVIDER);
        root.addView(div, lp(MATCH, 1));
        LinearLayout act = row(this);
        act.setBackgroundColor(SURFACE);
        act.setPadding(dp(this, 12), dp(this, 10), dp(this, 12), dp(this, 10));
        LinearLayout fav = row(this);
        fav.setGravity(Gravity.CENTER);
        fav.setPadding(dp(this, 12), dp(this, 12), dp(this, 14), dp(this, 12));
        fav.setBackground(stroke(SURFACE, ORANGE, dp(this, 1), dp(this, 24)));
        favIcon = icon(this, R.drawable.ic_heart_o, ORANGE, 22);
        fav.addView(favIcon);
        favText = tv(this, "", 14, ORANGE, true);
        favText.setPadding(dp(this, 6), 0, 0, 0);
        fav.addView(favText);
        fav.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                boolean on = Saved.toggleFav(DetailActivity.this, d);
                syncFav();
                Toast.makeText(DetailActivity.this, on ? "पसंदीदा में सेव हुआ" : "पसंदीदा से हटाया", Toast.LENGTH_SHORT).show();
            }
        });
        act.addView(fav);
        TextView buy = tv(this, "ख़रीदें · Buy on " + d.store, 16, 0xFFFFFFFF, true);
        buy.setGravity(Gravity.CENTER);
        buy.setPadding(dp(this, 12), dp(this, 13), dp(this, 12), dp(this, 13));
        Ui.ripple(buy, GREEN, dp(this, 24));
        buy.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { buy(); } });
        LinearLayout.LayoutParams bp = lpw(1);
        bp.setMargins(dp(this, 10), 0, 0, 0);
        act.addView(buy, bp);
        root.addView(act, lp(MATCH, WRAP));
        setContentView(root);
        syncFav();
    }

    private ImageView barIcon(int res, String desc) {
        ImageView i = icon(this, res, 0xFFFFFFFF, 24);
        i.setLayoutParams(lp(dp(this, 48), dp(this, 48)));
        i.setPadding(dp(this, 12), dp(this, 12), dp(this, 12), dp(this, 12));
        i.setContentDescription(desc);
        i.setBackgroundResource(android.R.drawable.list_selector_background);
        return i;
    }

    private void syncFav() {
        boolean on = Saved.isFav(this, d.id);
        favIcon.setImageResource(on ? R.drawable.ic_heart : R.drawable.ic_heart_o);
        favText.setText(on ? "सेव है" : "सेव करें");
    }

    private void buy() { Buy.start(this, d); }

    @Override protected void onResume() {
        super.onResume();
        if (cashBox != null) fillCashback();
    }

    /** Logged out: a teaser with an optional login button. Logged in: the estimated cashback in rupees. */
    private void fillCashback() {
        cashBox.removeAllViews();
        if (d.cashbackPercent <= 0) return;
        cashBox.setBackground(round(0xFFFFF4D6, dp(this, 10)));
        cashBox.setPadding(dp(this, 12), dp(this, 10), dp(this, 12), dp(this, 10));
        if (Fb.loggedIn(this)) {
            cashBox.addView(tv(this, "अनुमानित कैशबैक: " + Deal.rupees(d.estCashback()) + "  (" + d.cashbackLabel() + ")", 15, 0xFF7A4B00, true));
            cashBox.addView(tv(this, "यहीं से \"ख़रीदें\" दबाकर ऑर्डर करें। स्टोर से पक्का होने पर 30–60 दिन में वॉलेट में आएगा।", 12, 0xFF7A4B00, false),
                    margins(lp(MATCH, WRAP), this, 0, 4, 0, 0));
        } else {
            LinearLayout r = row(this);
            LinearLayout t = col(this);
            t.addView(tv(this, d.cashbackLabel() + " — लगभग " + Deal.rupees(d.estCashback()) + " वापस", 15, 0xFF7A4B00, true));
            t.addView(tv(this, "लॉगिन करके ख़रीदें तो कैशबैक मिलेगा। बिना लॉगिन भी ख़रीद सकते हैं।", 12, 0xFF7A4B00, false));
            r.addView(t, lpw(1));
            TextView lg = tv(this, "लॉगिन", 13, 0xFFFFFFFF, true);
            lg.setPadding(dp(this, 14), dp(this, 7), dp(this, 14), dp(this, 8));
            Ui.ripple(lg, ORANGE, dp(this, 16));
            lg.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { PageActivity.open(DetailActivity.this, PageActivity.LOGIN); } });
            r.addView(lg);
            cashBox.addView(r, lp(MATCH, WRAP));
        }
    }

    private void share() {
        String text = d.title + "\n" + Deal.rupees(d.price)
                + (d.hasMrp() ? " (MRP " + Deal.rupees(d.mrp) + ", " + d.percentOff() + "% छूट)" : "") + " — "
                + d.store + "\n" + Buy.finalUrl(d, "share") + "\n\nबचत मेला ऐप पर मिली डील";
        Intent s = new Intent(Intent.ACTION_SEND);
        s.setType("text/plain");
        s.putExtra(Intent.EXTRA_SUBJECT, d.title);
        s.putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(s, "डील शेयर करें"));
    }
}
