package app.bachatmela.deals;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static app.bachatmela.deals.Ui.*;

/** Secondary screens: login, register, forgot password, my clicks, admin, calculator, about. */
public class PageActivity extends Activity {
    public static final String LOGIN = "login", REGISTER = "register", FORGOT = "forgot", CLICKS = "clicks",
            ADMIN = "admin", CALC = "calc", ABOUT = "about";
    private static final int RC_REGISTER = 7;

    private String page;
    private LinearLayout body;
    private LinearLayout dealsSection;
    private boolean resumedOnce;

    @Override protected void onResume() {
        super.onResume();
        // back from the add / edit deal screen: show the updated list
        if (resumedOnce && dealsSection != null) AdminDeals.reload(this, dealsSection);
        resumedOnce = true;
    }

    public static void open(Activity a, String page) {
        Intent i = new Intent(a, PageActivity.class);
        i.putExtra("page", page);
        a.startActivity(i);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.window(this);
        page = getIntent().getStringExtra("page");
        if (page == null) page = ABOUT;
        LinearLayout root = col(this);
        root.setBackgroundColor(BG);
        LinearLayout bar = row(this);
        bar.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{ORANGE_DARK, ORANGE, SAFFRON}));
        bar.setPadding(dp(this, 4), dp(this, 4), dp(this, 4), dp(this, 4));
        ImageView back = icon(this, R.drawable.ic_back, 0xFFFFFFFF, 24);
        back.setLayoutParams(lp(dp(this, 48), dp(this, 48)));
        back.setPadding(dp(this, 12), dp(this, 12), dp(this, 12), dp(this, 12));
        back.setContentDescription("वापस / Back");
        back.setBackgroundResource(android.R.drawable.list_selector_background);
        back.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { finish(); } });
        bar.addView(back);
        TextView title = tv(this, title(), 18, 0xFFFFFFFF, true);
        title.setPadding(dp(this, 6), 0, 0, 0);
        bar.addView(title, lpw(1));
        root.addView(bar, lp(MATCH, WRAP));
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        body = col(this);
        body.setPadding(dp(this, 16), dp(this, 8), dp(this, 16), dp(this, 28));
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(MATCH, 0, 1));
        setContentView(root);
        build();
    }

    private String title() {
        switch (page) {
            case LOGIN: return "लॉगिन";
            case REGISTER: return "नया अकाउंट";
            case FORGOT: return "पासवर्ड भूल गए";
            case CLICKS: return "मेरी ख़रीदारी";
            case ADMIN: return "एडमिन";
            case CALC: return "बचत कैलकुलेटर";
            default: return "जानकारी और प्राइवेसी";
        }
    }

    private void build() {
        body.removeAllViews();
        switch (page) {
            case LOGIN: login(); break;
            case REGISTER: register(); break;
            case FORGOT: forgot(); break;
            case CLICKS: clicks(); break;
            case ADMIN: admin(); break;
            case CALC: body.setPadding(0, 0, 0, 0); body.addView(calculator()); break;
            default: body.setPadding(0, 0, 0, 0); body.addView(about());
        }
    }

    @Override protected void onActivityResult(int rc, int res, Intent data) {
        super.onActivityResult(rc, res, data);
        if (rc == RC_REGISTER && res == RESULT_OK) { setResult(RESULT_OK); finish(); }
    }

    private static String txt(EditText e) { return e.getText().toString().trim(); }

    private View label(String s) {
        TextView t = tv(this, s, 13, TEXT, true);
        t.setPadding(0, dp(this, 12), 0, 0);
        return t;
    }

    private void busy(TextView btn, boolean on, String idle) {
        btn.setEnabled(!on);
        btn.setAlpha(on ? 0.6f : 1f);
        btn.setText(on ? "रुकिए…" : idle);
    }

    private View intro(String head, String sub) {
        LinearLayout l = col(this);
        l.setPadding(0, dp(this, 12), 0, dp(this, 4));
        l.addView(tv(this, head, 20, TEXT, true));
        TextView s = tv(this, sub, 13, TEXT2, false);
        s.setPadding(0, dp(this, 4), 0, 0);
        l.addView(s);
        return l;
    }

    // ---------------------------------------------------------------- auth pages

    private void login() {
        body.addView(intro("वापस स्वागत है!", "लॉगिन करके ख़रीदें तो हर ख़रीद पर कैशबैक वॉलेट में जुड़ता है।"));
        body.addView(label("ईमेल · Email"));
        final EditText email = field(this, "aapka@email.com", R.id.f_email, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        body.addView(email);
        body.addView(label("पासवर्ड · Password"));
        final EditText pass = field(this, "पासवर्ड", R.id.f_pass, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        body.addView(pass);
        final TextView err = errorText(this);
        body.addView(err);
        final TextView go = button(this, "लॉगिन करें", ORANGE);
        go.setId(R.id.b_submit);
        body.addView(go);
        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                final String e = txt(email), p = pass.getText().toString();
                if (!validEmail(e)) { showError(err, "सही ईमेल डालें।"); return; }
                if (p.length() < 6) { showError(err, "पासवर्ड कम से कम 6 अक्षर का है।"); return; }
                showError(err, "");
                busy(go, true, "लॉगिन करें");
                Fb.run(new Fb.Job<Boolean>() {
                    public Boolean call() throws Exception {
                        Fb.signIn(PageActivity.this, e, p);
                        try { Fb.checkAdmin(PageActivity.this); } catch (Exception ignored) { }
                        return true;
                    }
                }, new Fb.Done<Boolean>() {
                    public void ok(Boolean v) {
                        Toast.makeText(PageActivity.this, "लॉगिन हो गया", Toast.LENGTH_SHORT).show();
                        setResult(RESULT_OK);
                        finish();
                    }
                    public void fail(Exception x) { busy(go, false, "लॉगिन करें"); showError(err, Fb.hindi(x)); }
                });
            }
        });
        TextView forgot = link(this, "पासवर्ड भूल गए?");
        forgot.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { open(PageActivity.this, FORGOT); } });
        body.addView(forgot);
        TextView reg = link(this, "नया अकाउंट बनाएँ →");
        reg.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(PageActivity.this, PageActivity.class);
                i.putExtra("page", REGISTER);
                startActivityForResult(i, RC_REGISTER);
            }
        });
        body.addView(reg);
        body.addView(note("लॉगिन ज़रूरी नहीं है — डील्स देखना और ख़रीदना बिना लॉगिन भी चलता है। लॉगिन सिर्फ़ कैशबैक वॉलेट के लिए है।"));
    }

    private void register() {
        body.addView(intro("अकाउंट बनाएँ", "मुफ़्त है। ख़रीदारी पर कैशबैक पाएँ और UPI में निकालें।"));
        body.addView(label("आपका नाम · Name"));
        final EditText name = field(this, "जैसे Ramesh Kumar", R.id.f_name, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        body.addView(name);
        body.addView(label("ईमेल · Email"));
        final EditText email = field(this, "aapka@email.com", R.id.f_email, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        body.addView(email);
        body.addView(label("पासवर्ड · Password (कम से कम 6 अक्षर)"));
        final EditText pass = field(this, "पासवर्ड", R.id.f_pass, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        body.addView(pass);
        body.addView(label("रेफ़रल कोड (अगर है)"));
        final EditText ref = field(this, "वैकल्पिक · Optional", R.id.f_ref, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        body.addView(ref);
        final TextView err = errorText(this);
        body.addView(err);
        final TextView go = button(this, "अकाउंट बनाएँ", GREEN);
        go.setId(R.id.b_submit);
        body.addView(go);
        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                final String n = txt(name), e = txt(email), p = pass.getText().toString(), r = txt(ref);
                if (n.length() < 2) { showError(err, "अपना नाम डालें।"); return; }
                if (!validEmail(e)) { showError(err, "सही ईमेल डालें।"); return; }
                if (p.length() < 6) { showError(err, "पासवर्ड कम से कम 6 अक्षर का रखें।"); return; }
                showError(err, "");
                busy(go, true, "अकाउंट बनाएँ");
                Fb.run(new Fb.Job<Boolean>() {
                    public Boolean call() throws Exception { Fb.signUp(PageActivity.this, n, e, p, r); return true; }
                }, new Fb.Done<Boolean>() {
                    public void ok(Boolean v) {
                        Toast.makeText(PageActivity.this, "अकाउंट बन गया! वेरिफ़िकेशन ईमेल भेजा है।", Toast.LENGTH_LONG).show();
                        setResult(RESULT_OK);
                        finish();
                    }
                    public void fail(Exception x) { busy(go, false, "अकाउंट बनाएँ"); showError(err, Fb.hindi(x)); }
                });
            }
        });
        body.addView(note("अकाउंट बनाकर आप हमारी प्राइवेसी नीति से सहमत हैं: हम आपका नाम, ईमेल, UPI ID और \"ख़रीदें\" क्लिक का रिकॉर्ड "
                + "Google Firebase (मुंबई) में रखते हैं — सिर्फ़ कैशबैक देने के लिए।"));
        TextView pol = link(this, "प्राइवेसी नीति पढ़ें");
        pol.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { open(PageActivity.this, ABOUT); } });
        body.addView(pol);
    }

    private void forgot() {
        body.addView(intro("पासवर्ड रीसेट करें", "अपना ईमेल डालें — हम पासवर्ड बदलने का लिंक भेजेंगे।"));
        body.addView(label("ईमेल · Email"));
        final EditText email = field(this, "aapka@email.com", R.id.f_email, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        if (Fb.loggedIn(this)) email.setText(Fb.email(this));
        body.addView(email);
        final TextView err = errorText(this);
        body.addView(err);
        final TextView go = button(this, "रीसेट लिंक भेजें", ORANGE);
        go.setId(R.id.b_submit);
        body.addView(go);
        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                final String e = txt(email);
                if (!validEmail(e)) { showError(err, "सही ईमेल डालें।"); return; }
                showError(err, "");
                busy(go, true, "रीसेट लिंक भेजें");
                Fb.run(new Fb.Job<Boolean>() {
                    public Boolean call() throws Exception { Fb.sendReset(e); return true; }
                }, new Fb.Done<Boolean>() {
                    public void ok(Boolean v) {
                        busy(go, false, "रीसेट लिंक भेजें");
                        err.setTextColor(GREEN);
                        showError(err, "अगर यह ईमेल रजिस्टर है तो लिंक भेज दिया गया है। Inbox / Spam देखें।");
                    }
                    public void fail(Exception x) {
                        busy(go, false, "रीसेट लिंक भेजें");
                        // do not reveal whether an email is registered
                        if (x instanceof Fb.FbError && ((Fb.FbError) x).code.startsWith("EMAIL_NOT_FOUND")) {
                            err.setTextColor(GREEN);
                            showError(err, "अगर यह ईमेल रजिस्टर है तो लिंक भेज दिया गया है। Inbox / Spam देखें।");
                        } else { err.setTextColor(RED); showError(err, Fb.hindi(x)); }
                    }
                });
            }
        });
    }

    private TextView note(String s) {
        TextView t = tv(this, s, 12, TEXT2, false);
        t.setLineSpacing(0, 1.15f);
        t.setPadding(0, dp(this, 14), 0, 0);
        return t;
    }

    private View loading(String s) {
        LinearLayout l = row(this);
        l.setGravity(Gravity.CENTER);
        l.setPadding(0, dp(this, 40), 0, dp(this, 40));
        l.addView(new ProgressBar(this), lp(dp(this, 32), dp(this, 32)));
        TextView t = tv(this, s, 14, TEXT2, false);
        t.setPadding(dp(this, 10), 0, 0, 0);
        l.addView(t);
        return l;
    }

    // ---------------------------------------------------------------- my clicks

    private void clicks() {
        if (!Fb.loggedIn(this)) { finish(); return; }
        body.addView(note("यहाँ वे डील्स हैं जिन पर आपने लॉगिन करके \"ख़रीदें\" दबाया। स्टोर से ऑर्डर पक्का होने पर कैशबैक वॉलेट में पेंडिंग दिखेगा (30–60 दिन तक)."));
        final View ld = loading("लोड हो रहा है…");
        body.addView(ld);
        Fb.run(new Fb.Job<List<Map<String, Object>>>() {
            public List<Map<String, Object>> call() throws Exception {
                List<Map<String, Object>> l = Fb.query(PageActivity.this, "clicks", null, 0, "uid", Fb.uid(PageActivity.this));
                Wallet.sortNewest(l);
                return l;
            }
        }, new Fb.Done<List<Map<String, Object>>>() {
            public void ok(List<Map<String, Object>> l) {
                body.removeView(ld);
                body.addView(tv(PageActivity.this, "कुल " + l.size() + " क्लिक", 15, TEXT, true), margins(lp(WRAP, WRAP), PageActivity.this, 0, 12, 0, 0));
                if (l.isEmpty()) body.addView(note("अभी तक कोई क्लिक नहीं। किसी डील पर \"ख़रीदें\" दबाएँ।"));
                for (Map<String, Object> m : l) {
                    LinearLayout b = box(PageActivity.this);
                    LinearLayout r = row(PageActivity.this);
                    r.addView(storeBadge(PageActivity.this, Fb.str(m, "store")));
                    TextView when = tv(PageActivity.this, Fb.when(Fb.date(m, "createdAt")), 12, TEXT2, false);
                    when.setPadding(dp(PageActivity.this, 8), 0, 0, 0);
                    r.addView(when, lpw(1));
                    b.addView(r);
                    b.addView(ellipsize(tv(PageActivity.this, Fb.str(m, "title"), 15, TEXT, true), 2), margins(lp(MATCH, WRAP), PageActivity.this, 0, 6, 0, 2));
                    double price = Fb.num(m, "price"), pct = Fb.num(m, "cashbackPercent");
                    b.addView(tv(PageActivity.this, Deal.rupees(price) + "  ·  अनुमानित कैशबैक " + Deal.rupees(Math.floor(price * pct / 100)) + " (" + fmtPct(pct) + "%)", 13, GREEN, true));
                    b.addView(tv(PageActivity.this, "क्लिक ID: " + Fb.str(m, "_id"), 11, TEXT2, false));
                    body.addView(b);
                }
            }
            public void fail(Exception e) { body.removeView(ld); body.addView(note(Fb.hindi(e))); }
        });
    }

    static String fmtPct(double p) { return Math.abs(p - Math.round(p)) < 0.01 ? String.valueOf(Math.round(p)) : String.format(Locale.US, "%.1f", p); }

    // ---------------------------------------------------------------- admin

    private void admin() {
        if (!Fb.isAdminCached(this)) {
            body.addView(note("यह पेज सिर्फ़ एडमिन के लिए है।"));
            return;
        }
        dealsSection = AdminDeals.section(this);
        body.addView(dealsSection);
        body.addView(adminAddCashback());
        final LinearLayout dyn = col(this);
        body.addView(dyn, lp(MATCH, WRAP));
        loadAdmin(dyn);
    }

    private View adminAddCashback() {
        LinearLayout b = box(this);
        b.addView(tv(this, "कैशबैक जोड़ें", 16, TEXT, true));
        b.addView(tv(this, "यूज़र का ईमेल (जिसने लॉगिन करके क्लिक किया हो) या UID डालें।", 12, TEXT2, false));
        final EditText user = field(this, "ईमेल या UID", R.id.f_user, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        b.addView(user);
        final EditText amount = field(this, "राशि ₹", R.id.f_amount, InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        b.addView(amount);
        final EditText store = field(this, "स्टोर (Meesho / Amazon …)", R.id.f_store, InputType.TYPE_CLASS_TEXT);
        b.addView(store);
        final EditText note = field(this, "नोट / ऑर्डर नंबर / क्लिक ID", R.id.f_note, InputType.TYPE_CLASS_TEXT);
        b.addView(note);
        final String[] status = {"pending"};
        LinearLayout st = row(this);
        final TextView sp = chip(this, "पेंडिंग"), sc = chip(this, "पक्का");
        setChip(sp, true, ORANGE);
        sp.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { status[0] = "pending"; setChip(sp, true, ORANGE); setChip(sc, false, GREEN); } });
        sc.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { status[0] = "confirmed"; setChip(sp, false, ORANGE); setChip(sc, true, GREEN); } });
        st.addView(sp);
        st.addView(sc);
        b.addView(st, margins(lp(MATCH, WRAP), this, 0, 8, 0, 0));
        final TextView err = errorText(this);
        b.addView(err);
        final TextView go = button(this, "जोड़ें", GREEN);
        b.addView(go);
        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                final String u = txt(user), s = txt(store), n = txt(note);
                final double amt;
                try { amt = Double.parseDouble(txt(amount)); } catch (Exception e) { err.setTextColor(RED); showError(err, "राशि डालें।"); return; }
                if (u.isEmpty() || amt <= 0) { err.setTextColor(RED); showError(err, "यूज़र और सही राशि डालें।"); return; }
                busy(go, true, "जोड़ें");
                Fb.run(new Fb.Job<String>() {
                    public String call() throws Exception {
                        String uid = u, email = "";
                        if (u.contains("@")) {
                            email = u.toLowerCase(Locale.ROOT);
                            uid = null;
                            // users/* is private to each user, so find the uid through the user's clicks (admin can read them)
                            List<Map<String, Object>> l = Fb.query(PageActivity.this, "clicks", null, 1, "email", u);
                            if (l.isEmpty() && !u.equals(email)) l = Fb.query(PageActivity.this, "clicks", null, 1, "email", email);
                            if (!l.isEmpty()) uid = Fb.str(l.get(0), "uid");
                            if (uid == null || uid.isEmpty()) throw new Fb.FbError(404, "NO_USER_FOR_EMAIL");
                        }
                        Map<String, Object> m = new LinkedHashMap<>();
                        m.put("uid", uid);
                        m.put("email", email);
                        m.put("amount", amt);
                        m.put("store", s);
                        m.put("note", n);
                        m.put("status", status[0]);
                        m.put("createdAt", new Date());
                        m.put("updatedAt", new Date());
                        Fb.createDoc(PageActivity.this, "cashback", null, m);
                        return uid;
                    }
                }, new Fb.Done<String>() {
                    public void ok(String uid) {
                        busy(go, false, "जोड़ें");
                        err.setTextColor(GREEN);
                        showError(err, Deal.rupeesExact(amt) + " जोड़ा गया (UID " + uid + ")");
                        amount.setText(""); note.setText("");
                    }
                    public void fail(Exception e) {
                        busy(go, false, "जोड़ें");
                        err.setTextColor(RED);
                        showError(err, e instanceof Fb.FbError && "NO_USER_FOR_EMAIL".equals(((Fb.FbError) e).code)
                                ? "इस ईमेल का कोई क्लिक नहीं मिला — UID डालें (यूज़र के खाता टैब में दिखता है)।" : Fb.hindi(e));
                    }
                });
            }
        });
        return b;
    }

    private static class AdminData {
        List<Map<String, Object>> withdrawals, cashback, clicks;
    }

    private void loadAdmin(final LinearLayout dyn) {
        dyn.removeAllViews();
        final View ld = loading("एडमिन डेटा लोड हो रहा है…");
        dyn.addView(ld);
        Fb.run(new Fb.Job<AdminData>() {
            public AdminData call() throws Exception {
                AdminData a = new AdminData();
                a.withdrawals = Fb.query(PageActivity.this, "withdrawals", null, 0, "status", "pending");
                Wallet.sortNewest(a.withdrawals);
                a.cashback = Fb.query(PageActivity.this, "cashback", "createdAt", 30);
                a.clicks = Fb.query(PageActivity.this, "clicks", "createdAt", 30);
                return a;
            }
        }, new Fb.Done<AdminData>() {
            public void ok(AdminData a) {
                dyn.removeAllViews();
                section(dyn, "पेंडिंग निकासी (" + a.withdrawals.size() + ")");
                if (a.withdrawals.isEmpty()) dyn.addView(note("कोई पेंडिंग निकासी नहीं।"));
                for (Map<String, Object> m : a.withdrawals) dyn.addView(withdrawRow(dyn, m));
                section(dyn, "हाल के कैशबैक");
                if (a.cashback.isEmpty()) dyn.addView(note("अभी कोई कैशबैक नहीं।"));
                for (Map<String, Object> m : a.cashback) dyn.addView(cashbackRow(dyn, m));
                section(dyn, "हाल के क्लिक");
                if (a.clicks.isEmpty()) dyn.addView(note("अभी कोई क्लिक नहीं।"));
                for (Map<String, Object> m : a.clicks) {
                    LinearLayout b = box(PageActivity.this);
                    b.addView(tv(PageActivity.this, Fb.str(m, "store") + " · " + Fb.str(m, "title"), 14, TEXT, true));
                    b.addView(tv(PageActivity.this, Fb.str(m, "email") + "\nUID " + Fb.str(m, "uid") + "\nक्लिक " + Fb.str(m, "_id") + " · "
                            + Fb.when(Fb.date(m, "createdAt")) + " · " + Deal.rupees(Fb.num(m, "price")), 12, TEXT2, false));
                    dyn.addView(b);
                }
            }
            public void fail(Exception e) { dyn.removeAllViews(); dyn.addView(note(Fb.hindi(e))); }
        });
    }

    private void section(LinearLayout p, String s) {
        TextView t = tv(this, s, 16, TEXT, true);
        t.setPadding(0, dp(this, 20), 0, 0);
        p.addView(t);
    }

    private View withdrawRow(final LinearLayout dyn, final Map<String, Object> m) {
        LinearLayout b = box(this);
        b.addView(tv(this, Deal.rupeesExact(Fb.num(m, "amount")) + " → " + Fb.str(m, "upiId"), 16, TEXT, true));
        b.addView(tv(this, Fb.str(m, "email") + "\nUID " + Fb.str(m, "uid") + "\n" + Fb.when(Fb.date(m, "createdAt")), 12, TEXT2, false));
        final EditText note = field(this, "नोट (UPI ref नंबर / कारण)", R.id.f_note, InputType.TYPE_CLASS_TEXT);
        b.addView(note);
        LinearLayout r = row(this);
        TextView paid = smallButton(this, "Paid ✓ भुगतान हुआ", GREEN);
        TextView rej = smallButton(this, "Reject", RED);
        r.addView(paid);
        View gap = new View(this);
        r.addView(gap, lp(dp(this, 10), 1));
        r.addView(rej);
        b.addView(r, margins(lp(MATCH, WRAP), this, 0, 6, 0, 0));
        paid.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                new AlertDialog.Builder(PageActivity.this).setTitle("भुगतान हो गया?")
                        .setMessage("पहले UPI से " + Deal.rupeesExact(Fb.num(m, "amount")) + " " + Fb.str(m, "upiId") + " पर भेजें, फिर यहाँ Paid करें।")
                        .setPositiveButton("हाँ, Paid", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) { setStatus(dyn, "withdrawals/" + Fb.str(m, "_id"), "paid", txt(note)); }
                        }).setNegativeButton("रद्द", null).show();
            }
        });
        rej.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { setStatus(dyn, "withdrawals/" + Fb.str(m, "_id"), "rejected", txt(note)); }
        });
        return b;
    }

    private View cashbackRow(final LinearLayout dyn, final Map<String, Object> m) {
        LinearLayout b = box(this);
        String s = Fb.str(m, "status");
        LinearLayout top = row(this);
        top.addView(tv(this, Deal.rupeesExact(Fb.num(m, "amount")) + " · " + Fb.str(m, "store"), 15, TEXT, true), lpw(1));
        top.addView(tv(this, Wallet.statusHi(s), 13, Wallet.statusColor(s), true));
        b.addView(top);
        b.addView(tv(this, (Fb.str(m, "email").isEmpty() ? "" : Fb.str(m, "email") + "\n") + "UID " + Fb.str(m, "uid") + "\n"
                + Fb.str(m, "note") + " · " + Fb.when(Fb.date(m, "createdAt")), 12, TEXT2, false));
        LinearLayout r = row(this);
        for (final String ns : new String[]{"pending", "confirmed", "rejected"}) {
            if (ns.equals(s)) continue;
            TextView btn = smallButton(this, Wallet.statusHi(ns), Wallet.statusColor(ns));
            btn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { setStatus(dyn, "cashback/" + Fb.str(m, "_id"), ns, null); }
            });
            r.addView(btn);
            View gap = new View(this);
            r.addView(gap, lp(dp(this, 8), 1));
        }
        b.addView(r, margins(lp(MATCH, WRAP), this, 0, 6, 0, 0));
        return b;
    }

    private void setStatus(final LinearLayout dyn, final String path, final String status, final String note) {
        Fb.run(new Fb.Job<Boolean>() {
            public Boolean call() throws Exception {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("status", status);
                m.put("updatedAt", new Date());
                if (note != null) m.put("note", note);
                Fb.patchDoc(PageActivity.this, path, m);
                return true;
            }
        }, new Fb.Done<Boolean>() {
            public void ok(Boolean v) { Toast.makeText(PageActivity.this, "अपडेट हुआ: " + Wallet.statusHi(status), Toast.LENGTH_SHORT).show(); loadAdmin(dyn); }
            public void fail(Exception e) { Toast.makeText(PageActivity.this, Fb.hindi(e), Toast.LENGTH_LONG).show(); }
        });
    }

    // ---------------------------------------------------------------- calculator + about (moved from MainActivity)
    private HorizontalScrollView hscroll(View v) {
        HorizontalScrollView h = new HorizontalScrollView(this);
        h.setHorizontalScrollBarEnabled(false);
        h.addView(v);
        return h;
    }

    // ---------------------------------------------------------------- calculator

    private EditText numField(String hint, String val) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(val);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setSingleLine(true);
        e.setTextSize(18);
        e.setTextColor(TEXT);
        e.setBackground(stroke(SURFACE, DIVIDER, dp(this, 1), dp(this, 10)));
        e.setPadding(dp(this, 14), dp(this, 12), dp(this, 14), dp(this, 12));
        return e;
    }

    private static double num(EditText e) {
        try { return Double.parseDouble(e.getText().toString().trim()); } catch (Exception x) { return -1; }
    }

    private View calculator() {
        LinearLayout sv = col(this);
        LinearLayout col = col(this);
        col.setPadding(dp(this, 16), 0, dp(this, 16), dp(this, 24));
        sv.addView(col);
        TextView h = sectionTitle(this, "बचत कैलकुलेटर", "Bachat Calculator");
        h.setPadding(0, dp(this, 14), 0, dp(this, 4));
        col.addView(h);
        col.addView(tv(this, "दाम और छूट % डालें — तुरंत देखें कितनी बचत होगी।", 13, TEXT2, false));

        col.addView(tv(this, "असली दाम / MRP (₹)", 13, TEXT, true), margins(lp(WRAP, WRAP), this, 0, 14, 0, 6));
        final EditText price = numField("जैसे 2499", "2499");
        col.addView(price, lp(MATCH, WRAP));
        col.addView(tv(this, "छूट / Discount (%)", 13, TEXT, true), margins(lp(WRAP, WRAP), this, 0, 12, 0, 6));
        final EditText pct = numField("जैसे 40", "40");
        col.addView(pct, lp(MATCH, WRAP));

        LinearLayout quick = row(this);
        for (final int q : new int[]{10, 25, 40, 50, 70}) {
            TextView c = chip(this, q + "%");
            c.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pct.setText(String.valueOf(q)); } });
            quick.addView(c);
        }
        col.addView(hscroll(quick), margins(lp(MATCH, WRAP), this, 0, 10, 0, 0));

        LinearLayout res = col(this);
        res.setBackground(round(GREEN_LIGHT, dp(this, 14)));
        res.setPadding(dp(this, 16), dp(this, 14), dp(this, 16), dp(this, 14));
        final TextView saveT = tv(this, "", 26, GREEN, true);
        final TextView payT = tv(this, "", 16, TEXT, true);
        res.addView(tv(this, "आपकी बचत · You save", 13, TEXT2, false));
        res.addView(saveT);
        res.addView(tv(this, "आपको चुकाने होंगे · You pay", 13, TEXT2, false), margins(lp(WRAP, WRAP), this, 0, 8, 0, 0));
        res.addView(payT);
        col.addView(res, margins(lp(MATCH, WRAP), this, 0, 16, 0, 0));

        final Runnable calc1 = new Runnable() {
            public void run() {
                double p = num(price), d = num(pct);
                if (p < 0 || d < 0 || d > 100) { saveT.setText("—"); payT.setText(d > 100 ? "छूट 100% से ज़्यादा नहीं हो सकती" : "सही संख्या डालें"); return; }
                double s = p * d / 100.0;
                saveT.setText(Deal.rupeesExact(s));
                payT.setText(Deal.rupeesExact(p - s));
            }
        };

        // reverse: MRP + sale price -> % off
        TextView h2 = sectionTitle(this, "असली छूट कितनी है?", "Find real % off");
        h2.setPadding(0, dp(this, 22), 0, dp(this, 4));
        col.addView(h2);
        LinearLayout two = row(this);
        final EditText mrp2 = numField("MRP ₹", "1999");
        final EditText sale2 = numField("सेल दाम ₹", "799");
        two.addView(mrp2, lpw(1));
        View sp = new View(this);
        two.addView(sp, lp(dp(this, 10), 1));
        two.addView(sale2, lpw(1));
        col.addView(two, margins(lp(MATCH, WRAP), this, 0, 6, 0, 0));
        final TextView offT = tv(this, "", 16, ORANGE_DARK, true);
        offT.setBackground(round(CHIP, dp(this, 12)));
        offT.setPadding(dp(this, 16), dp(this, 12), dp(this, 16), dp(this, 12));
        col.addView(offT, margins(lp(MATCH, WRAP), this, 0, 12, 0, 0));
        final Runnable calc2 = new Runnable() {
            public void run() {
                double m = num(mrp2), s = num(sale2);
                if (m <= 0 || s < 0) { offT.setText("MRP और सेल दाम डालें"); return; }
                if (s > m) { offT.setText("सेल दाम MRP से ज़्यादा है — यह छूट नहीं है"); return; }
                double off = (m - s) * 100.0 / m;
                offT.setText(String.format(Locale.US, "%.1f%% छूट  ·  बचत %s", off, Deal.rupeesExact(m - s)));
            }
        };
        TextWatcher w = new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) { calc1.run(); calc2.run(); }
        };
        price.addTextChangedListener(w);
        pct.addTextChangedListener(w);
        mrp2.addTextChangedListener(w);
        sale2.addTextChangedListener(w);
        calc1.run();
        calc2.run();
        return sv;
    }

    // ---------------------------------------------------------------- about

    private View about() {
        LinearLayout sv = col(this);
        LinearLayout col = col(this);
        col.setPadding(dp(this, 16), dp(this, 16), dp(this, 16), dp(this, 24));
        sv.addView(col);
        LinearLayout top = row(this);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_launcher);
        top.addView(logo, lp(dp(this, 64), dp(this, 64)));
        LinearLayout t = col(this);
        t.setPadding(dp(this, 14), 0, 0, 0);
        t.addView(tv(this, "बचत मेला", 22, TEXT, true));
        String ver = "1.0";
        try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) { }
        t.addView(tv(this, "Bachat Mela · संस्करण " + ver, 13, TEXT2, false));
        top.addView(t, lpw(1));
        col.addView(top);

        col.addView(block("अस्वीकरण · Disclaimer",
                "Bachat Mela ek deal finder aur price comparison app hai. Hum Meesho, Amazon, Flipkart, Myntra ya Ajio se jude nahi hain. Kuch links affiliate links hain; aapke kharidne par humein chhota commission mil sakta hai, jiska hissa hum cashback ke roop mein dete hain. Aapke liye daam nahi badhta.\n\n"
                        + "बचत मेला एक डील खोजने और दाम तुलना करने वाला ऐप है। हम Meesho, Amazon, Flipkart, Myntra या Ajio से जुड़े नहीं हैं। सभी ब्रांड नाम उनके मालिकों के हैं। दाम बदल सकते हैं — ख़रीदने से पहले स्टोर पर अंतिम दाम ज़रूर देखें।",
                CHIP));
        col.addView(block("प्राइवेसी नीति · Privacy",
                "• डील्स देखने और ख़रीदने के लिए लॉगिन ज़रूरी नहीं। बिना लॉगिन हम कोई निजी डेटा नहीं लेते।\n"
                        + "• अगर आप कैशबैक के लिए अकाउंट बनाते हैं, तो हम ये रखते हैं: नाम, ईमेल, UPI ID (पैसे भेजने के लिए), रेफ़रल कोड, "
                        + "और लॉगिन रहते \"ख़रीदें\" दबाने का रिकॉर्ड (कौन-सी डील, स्टोर, दाम, समय), साथ ही आपका कैशबैक और निकासी इतिहास।\n"
                        + "• यह डेटा Google Firebase (Authentication + Firestore, मुंबई / asia-south1) में सुरक्षित रहता है और सिर्फ़ कैशबैक "
                        + "का हिसाब और भुगतान करने के लिए इस्तेमाल होता है। हम इसे बेचते नहीं हैं।\n"
                        + "• स्टोर (Meesho, Amazon आदि) और affiliate नेटवर्क को सिर्फ़ एक क्लिक ID जाता है, आपका नाम या ईमेल नहीं।\n"
                        + "• पसंदीदा और हाल में देखी डील्स सिर्फ़ आपके फ़ोन में रहती हैं।\n"
                        + "• अकाउंट डिलीट: खाता टैब → \"अकाउंट डिलीट करें\"। या ईमेल करें: mannukumarbank22@gmail.com — हम 30 दिन में डेटा हटा देंगे "
                        + "(क़ानूनी ज़रूरत वाले भुगतान रिकॉर्ड छोड़कर)।\n"
                        + "• अनुमतियाँ: सिर्फ़ इंटरनेट और नेटवर्क स्थिति।\n\n"
                        + "Privacy: no login needed to browse or buy. If you create a cashback account we store your name, email, UPI ID, "
                        + "referral code, records of the deals you tap Buy on while logged in, and your cashback/withdrawal history in Google "
                        + "Firebase (Mumbai), only to track and pay cashback. Delete your account in the Account tab or email "
                        + "mannukumarbank22@gmail.com.",
                GREEN_LIGHT));
        col.addView(block("कैशबैक कैसे मिलता है · Cashback",
                "1. लॉगिन करके किसी डील पर \"ख़रीदें\" दबाएँ और उसी बार स्टोर पर ऑर्डर करें।\n"
                        + "2. स्टोर से ऑर्डर की जानकारी आने पर कैशबैक वॉलेट में \"पेंडिंग\" दिखेगा।\n"
                        + "3. रिटर्न का समय बीतने पर (आमतौर पर 30–60 दिन) यह \"पक्का\" हो जाता है।\n"
                        + "4. ₹100 या ज़्यादा पक्का होने पर UPI में निकालें। भुगतान हाथ से किया जाता है, 7 कामकाजी दिन तक लग सकते हैं।\n"
                        + "रिटर्न या कैंसिल ऑर्डर पर कैशबैक नहीं मिलता। कैशबैक % स्टोर के हिसाब से बदल सकता है।",
                CHIP));
        col.addView(block("कैसे काम करता है · How it works",
                "हम अलग-अलग स्टोर की डील्स एक जगह दिखाते हैं। \"ख़रीदें\" दबाने पर डील उस स्टोर के ऐप में (अगर फ़ोन में है) या ब्राउज़र में खुलती है — ख़रीदारी और भुगतान वहीं होता है, इस ऐप में नहीं।\n\nडील्स की सूची: " + srcLabel(),
                SURFACE));
        return sv;
    }

    private String srcLabel() {
        switch (DealRepo.source()) {
            case REMOTE: return "ऑनलाइन अपडेट (" + DealRepo.all().size() + " डील्स)";
            case CACHE: return "पिछली बार सेव की गई (" + DealRepo.all().size() + " डील्स)";
            default: return "ऐप में शामिल (" + DealRepo.all().size() + " डील्स)";
        }
    }

    private View block(String title, String body, int bg) {
        LinearLayout b = col(this);
        b.setBackground(bg == SURFACE ? stroke(SURFACE, DIVIDER, dp(this, 1), dp(this, 14)) : round(bg, dp(this, 14)));
        b.setPadding(dp(this, 16), dp(this, 14), dp(this, 16), dp(this, 14));
        b.addView(tv(this, title, 15, TEXT, true));
        TextView t = tv(this, body, 14, TEXT, false);
        t.setLineSpacing(0, 1.15f);
        b.addView(t, margins(lp(MATCH, WRAP), this, 0, 6, 0, 0));
        LinearLayout.LayoutParams p = lp(MATCH, WRAP);
        p.setMargins(0, dp(this, 14), 0, 0);
        b.setLayoutParams(p);
        return b;
    }
}
