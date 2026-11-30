package app.bachatmela.deals;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

import static app.bachatmela.deals.Ui.*;

/** Deal cards in grid and list form. */
public final class DealViews {

    public static void open(Activity a, Deal d) {
        Intent i = new Intent(a, DetailActivity.class);
        i.putExtra("id", d.id);
        i.putExtra("json", d.toJson().toString());
        a.startActivity(i);
    }

    private static FrameLayout shell(final Activity a, final Deal d, View inner) {
        FrameLayout f = new FrameLayout(a);
        f.setBackground(round(SURFACE, dp(a, 12)));
        f.setElevation(dp(a, 2));
        f.setForeground(new RippleDrawable(ColorStateList.valueOf(0x22F26B1D), null, round(0xFFFFFFFF, dp(a, 12))));
        f.setClipToOutline(true);
        f.addView(inner);
        f.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { open(a, d); } });
        f.setContentDescription(d.title);
        return f;
    }

    private static LinearLayout priceRow(Activity a, Deal d, float sp) {
        LinearLayout pr = row(a);
        pr.setGravity(Gravity.BOTTOM);
        pr.addView(tv(a, Deal.rupees(d.price), sp, TEXT, true));
        if (d.hasMrp()) {   // no MRP known (Meesho web shows none): price only, no strike-through
            TextView mrp = strike(tv(a, Deal.rupees(d.mrp), sp - 4, TEXT2, false));
            LinearLayout.LayoutParams p = lp(WRAP, WRAP);
            p.setMargins(dp(a, 6), 0, 0, dp(a, 1));
            pr.addView(mrp, p);
        }
        return pr;
    }

    /** "₹X की बचत", or a plain line when the MRP is not known (keeps card heights equal). */
    static String saveLine(Deal d) {
        if (d.hasMrp()) return Deal.rupees(d.savings()) + " की बचत";
        return d.cashbackPercent > 0 ? "+ " + d.cashbackLabel() : "सबसे कम दाम";
    }

    /** Small "X% कैशबैक" pill. */
    public static TextView cashbackBadge(Activity a, Deal d) {
        TextView t = tv(a, d.cashbackLabel(), 11, 0xFF5A3A00, true);
        t.setBackground(round(SAFFRON, dp(a, 4)));
        t.setPadding(dp(a, 6), dp(a, 2), dp(a, 6), dp(a, 2));
        return t;
    }

    /** Big product photo with the discount and cashback badges over it. */
    private static FrameLayout photo(Activity a, Deal d, float ratio) {
        FrameLayout imgBox = new FrameLayout(a);
        imgBox.setBackgroundColor(0xFFFFF1E6);
        SquareImageView iv = new SquareImageView(a);
        iv.ratio = ratio;
        iv.setContentDescription(d.title + " photo");
        imgBox.addView(iv, new FrameLayout.LayoutParams(MATCH, WRAP));
        ImageLoader.get(a).load(d, iv);
        if (d.percentOff() > 0) {
            FrameLayout.LayoutParams op = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP | Gravity.START);
            op.setMargins(dp(a, 8), dp(a, 8), 0, 0);
            imgBox.addView(offBadge(a, d.percentOff()), op);
        }
        if (d.cashbackPercent > 0) {
            FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM | Gravity.START);
            cp.setMargins(dp(a, 8), 0, 0, dp(a, 8));
            imgBox.addView(cashbackBadge(a, d), cp);
        }
        return imgBox;
    }

    /** Quick buy button on the card: opens the store app (or browser) without going through the detail screen. */
    private static TextView quickBuy(final Activity a, final Deal d, float sp) {
        TextView b = tv(a, "ख़रीदें", sp, 0xFFFFFFFF, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(a, 10), dp(a, 7), dp(a, 10), dp(a, 8));
        Ui.ripple(b, GREEN, dp(a, 18));
        b.setContentDescription("ख़रीदें " + d.store + " " + d.title);
        b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { Buy.start(a, d); } });
        return b;
    }

    public static View gridCard(Activity a, Deal d) {
        LinearLayout col = col(a);
        col.addView(photo(a, d, 1.0f), lp(MATCH, WRAP));
        LinearLayout info = col(a);
        info.setPadding(dp(a, 10), dp(a, 8), dp(a, 10), dp(a, 10));
        info.addView(storeBadge(a, d.store), lp(WRAP, WRAP));
        TextView title = ellipsize(tv(a, d.title, 13, TEXT, false), 2);
        title.setMinLines(2);
        info.addView(title, margins(lp(MATCH, WRAP), a, 0, 5, 0, 4));
        info.addView(priceRow(a, d, 16));
        TextView save = tv(a, saveLine(d), 11, GREEN, true);
        info.addView(save, margins(lp(WRAP, WRAP), a, 0, 2, 0, 6));
        info.addView(quickBuy(a, d, 13), lp(MATCH, WRAP));
        col.addView(info);
        return shell(a, d, col);
    }

    /** One-per-row "feed" card: full-width photo on top. */
    public static View listCard(Activity a, Deal d) {
        LinearLayout col = col(a);
        col.addView(photo(a, d, 0.62f), lp(MATCH, WRAP));
        LinearLayout info = col(a);
        info.setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 12));
        LinearLayout badges = row(a);
        badges.addView(storeBadge(a, d.store));
        TextView catT = tv(a, Cats.hi(d.category), 12, TEXT2, false);
        catT.setPadding(dp(a, 8), 0, 0, 0);
        badges.addView(catT);
        info.addView(badges);
        info.addView(ellipsize(tv(a, d.title, 15, TEXT, true), 2), margins(lp(MATCH, WRAP), a, 0, 6, 0, 4));
        LinearLayout bottom = row(a);
        LinearLayout left = col(a);
        left.addView(priceRow(a, d, 18));
        left.addView(tv(a, saveLine(d), 12, GREEN, true));
        bottom.addView(left, lpw(1));
        bottom.addView(quickBuy(a, d, 14), lp(dp(a, 110), WRAP));
        info.addView(bottom, lp(MATCH, WRAP));
        col.addView(info);
        return shell(a, d, col);
    }

    /** Lays deals out two per row (grid) or one per row (list). */
    public static void fill(Activity a, LinearLayout container, List<Deal> deals, boolean grid) {
        container.removeAllViews();
        int gap = dp(a, 6);
        if (!grid) {
            for (Deal d : deals) {
                LinearLayout.LayoutParams p = lp(MATCH, WRAP);
                p.setMargins(dp(a, 12), gap, dp(a, 12), gap);
                container.addView(listCard(a, d), p);
            }
            return;
        }
        for (int i = 0; i < deals.size(); i += 2) {
            LinearLayout r = row(a);
            r.setGravity(Gravity.TOP);
            r.setPadding(dp(a, 6), 0, dp(a, 6), 0);
            r.setBaselineAligned(false);
            for (int j = i; j < i + 2; j++) {
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, WRAP, 1);
                p.setMargins(gap, gap, gap, gap);
                if (j < deals.size()) r.addView(gridCard(a, deals.get(j)), p);
                else r.addView(new View(a), p);
            }
            container.addView(r, lp(MATCH, WRAP));
        }
    }

    private DealViews() { }
}
