package app.bachatmela.deals;

import android.content.Context;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * The user's cashback wallet, computed on the device from their own cashback and withdrawals documents.
 * available = confirmed − paid − pending withdrawals. Payouts are made by hand by the owner (admin screen).
 */
public final class Wallet {
    public static final double MIN_WITHDRAW = 100;

    public List<Map<String, Object>> cashback, withdrawals;
    public double pending, confirmed, paid, pendingWithdraw;

    public double available() { return Math.max(0, confirmed - paid - pendingWithdraw); }

    public static Wallet load(Context c) throws Exception {
        Wallet w = new Wallet();
        String uid = Fb.uid(c);
        w.cashback = Fb.query(c, "cashback", null, 0, "uid", uid);
        w.withdrawals = Fb.query(c, "withdrawals", null, 0, "uid", uid);
        sortNewest(w.cashback);
        sortNewest(w.withdrawals);
        for (Map<String, Object> m : w.cashback) {
            String s = Fb.str(m, "status");
            if ("confirmed".equals(s)) w.confirmed += Fb.num(m, "amount");
            else if ("pending".equals(s)) w.pending += Fb.num(m, "amount");
        }
        for (Map<String, Object> m : w.withdrawals) {
            String s = Fb.str(m, "status");
            if ("paid".equals(s)) w.paid += Fb.num(m, "amount");
            else if ("pending".equals(s)) w.pendingWithdraw += Fb.num(m, "amount");
        }
        return w;
    }

    /** Newest first by createdAt (sorted here because uid== plus orderBy would need a composite index). */
    public static void sortNewest(List<Map<String, Object>> l) {
        Collections.sort(l, new Comparator<Map<String, Object>>() {
            public int compare(Map<String, Object> a, Map<String, Object> b) {
                return Fb.date(b, "createdAt").compareTo(Fb.date(a, "createdAt"));
            }
        });
    }

    public static String statusHi(String s) {
        if ("pending".equals(s)) return "पेंडिंग";
        if ("confirmed".equals(s)) return "पक्का";
        if ("rejected".equals(s)) return "रद्द";
        if ("paid".equals(s)) return "भुगतान हुआ";
        return s;
    }

    public static int statusColor(String s) {
        if ("confirmed".equals(s) || "paid".equals(s)) return Ui.GREEN;
        if ("rejected".equals(s)) return Ui.RED;
        return 0xFFB7791F;
    }

    private Wallet() { }
}
