package app.bachatmela.deals;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

import static app.bachatmela.deals.Ui.*;

/**
 * Owner-only "डील जोड़ें" screen. Opens from the Admin page, or straight from a store app's Share menu
 * (ACTION_SEND text/plain): the shared link is filled in and the photo / name / price are fetched automatically.
 * Not logged in → asks to log in first, then continues. Logged in but not an admin → a polite message.
 * Saves to the Firestore deals collection (the rules allow writes only for admins/{uid}).
 */
public class AddDealActivity extends Activity {
    private static final int RC_LOGIN = 31, RC_PICK = 32;
    static final String[] CAT_KEYS = {"fashion", "electronics", "home", "beauty", "books_toys"};

    private LinearLayout body;
    private String pendingUrl;         // from Share or the caller
    private boolean fromShare;
    private String editId;             // Firestore doc id when editing
    private boolean formShown, clipOffered;

    private EditText link, title, price, mrp, imgUrl, cashback, desc;
    private Spinner storeSp, catSp;
    private CheckBox active;
    private ImageView preview;
    private TextView status, galleryNote, saveBtn, fetchBtn;
    private String imageData = "";
    private boolean catTouched;
    private int fetchGen = 0;

    public static void open(Activity a, String url) {
        Intent i = new Intent(a, AddDealActivity.class);
        if (url != null) i.putExtra("url", url);
        a.startActivity(i);
    }

    public static void edit(Activity a, String docId) {
        Intent i = new Intent(a, AddDealActivity.class);
        i.putExtra("edit", docId);
        a.startActivity(i);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.window(this);
        Intent in = getIntent();
        if (in != null && Intent.ACTION_SEND.equals(in.getAction())) {
            fromShare = true;
            String text = in.getStringExtra(Intent.EXTRA_TEXT);
            if (text == null) text = "";
            String u = Extractor.firstUrl(text);
            if (u == null) u = Extractor.firstUrl(in.getStringExtra(Intent.EXTRA_SUBJECT));
            pendingUrl = u != null ? u : text.trim();
        } else if (in != null) {
            pendingUrl = in.getStringExtra("url");
            editId = in.getStringExtra("edit");
        }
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
        TextView t = tv(this, editId != null ? "डील बदलें" : "डील जोड़ें", 18, 0xFFFFFFFF, true);
        t.setPadding(dp(this, 6), 0, 0, 0);
        bar.addView(t, lpw(1));
        root.addView(bar, lp(MATCH, WRAP));
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        body = col(this);
        body.setPadding(dp(this, 16), dp(this, 8), dp(this, 16), dp(this, 28));
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(MATCH, 0, 1));
        setContentView(root);
        gate();
    }

    /** login → admin check → form. */
    private void gate() {
        body.removeAllViews();
        formShown = false;
        if (!Fb.loggedIn(this)) { loginGate(); return; }
        if (Fb.isAdminCached(this)) { form(); return; }
        body.addView(loading("जाँच रहे हैं…"));
        Fb.run(new Fb.Job<Boolean>() {
            public Boolean call() throws Exception { return Fb.checkAdmin(AddDealActivity.this); }
        }, new Fb.Done<Boolean>() {
            public void ok(Boolean admin) { body.removeAllViews(); if (admin) form(); else notAdmin(); }
            public void fail(Exception e) {
                body.removeAllViews();
                body.addView(msg("जाँच नहीं हो पाई", Fb.hindi(e)));
                TextView again = button(AddDealActivity.this, "फिर कोशिश करें", ORANGE);
                again.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { gate(); } });
                body.addView(again);
            }
        });
    }

    private void loginGate() {
        body.addView(msg("पहले लॉगिन करें", "डील जोड़ना सिर्फ़ ऐप के मालिक के लिए है। अपने एडमिन अकाउंट से लॉगिन करें — लॉगिन के बाद यह लिंक अपने-आप भर जाएगा।"));
        if (pendingUrl != null && !pendingUrl.isEmpty()) body.addView(linkCard(pendingUrl));
        TextView go = button(this, "लॉगिन करें", ORANGE);
        go.setId(R.id.b_submit);
        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(AddDealActivity.this, PageActivity.class);
                i.putExtra("page", PageActivity.LOGIN);
                startActivityForResult(i, RC_LOGIN);
            }
        });
        body.addView(go);
        TextView browse = link(this, "अभी नहीं — डील्स देखें →");
        browse.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { home(); } });
        body.addView(browse);
    }

    private void notAdmin() {
        body.addView(msg("सिर्फ़ मालिक डील जोड़ सकते हैं",
                "माफ़ कीजिए, नई डील सिर्फ़ बचत मेला ऐप के मालिक जोड़ सकते हैं। आप सारी डील्स देख और ख़रीद सकते हैं — "
                        + "लॉगिन करके ख़रीदने पर कैशबैक भी मिलता है।"));
        TextView go = button(this, "डील्स देखें", ORANGE);
        go.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { home(); } });
        body.addView(go);
    }

    private void home() {
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(i);
        finish();
    }

    @Override protected void onActivityResult(int rc, int res, Intent data) {
        super.onActivityResult(rc, res, data);
        if (rc == RC_LOGIN) { if (Fb.loggedIn(this)) gate(); return; }
        if (rc == RC_PICK && res == RESULT_OK && data != null && data.getData() != null) pickGallery(data.getData());
    }

    // ---------------------------------------------------------------- form

    private void form() {
        formShown = true;
        body.addView(tv(this, "प्रोडक्ट का लिंक", 13, TEXT, true), margins(lp(MATCH, WRAP), this, 0, 12, 0, 0));
        body.addView(tv(this, "Meesho / Amazon / Flipkart / Myntra / Ajio ऐप में प्रोडक्ट खोलें → Share → बचत मेला। या लिंक यहाँ पेस्ट करें।", 12, TEXT2, false));
        link = field(this, "https://…", R.id.f_link, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        body.addView(link);
        LinearLayout lr = row(this);
        TextView paste = smallButton(this, "पेस्ट करें", TEXT2);
        paste.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String c = clipText();
                String u = Extractor.firstUrl(c);
                if (u == null) { Toast.makeText(AddDealActivity.this, "क्लिपबोर्ड में कोई लिंक नहीं है", Toast.LENGTH_SHORT).show(); return; }
                link.setText(u);
                fetch();
            }
        });
        lr.addView(paste);
        fetchBtn = smallButton(this, "फ़ोटो, नाम, दाम लाएँ", ORANGE);
        fetchBtn.setId(R.id.b_fetch);
        fetchBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { fetch(); } });
        lr.addView(fetchBtn, margins(lp(WRAP, WRAP), this, 8, 0, 0, 0));
        body.addView(lr, margins(lp(MATCH, WRAP), this, 0, 4, 0, 0));
        status = tv(this, "", 13, TEXT2, false);
        status.setId(R.id.f_status);
        status.setVisibility(View.GONE);
        status.setPadding(dp(this, 12), dp(this, 10), dp(this, 12), dp(this, 10));
        status.setBackground(round(CHIP, dp(this, 10)));
        body.addView(status, margins(lp(MATCH, WRAP), this, 0, 10, 0, 0));

        LinearLayout photoRow = row(this);
        photoRow.setGravity(Gravity.TOP);
        SquareImageView pv = new SquareImageView(this);
        pv.ratio = 1f;
        pv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        pv.setBackground(round(SURFACE, dp(this, 12)));
        pv.setContentDescription("डील की फ़ोटो");
        preview = pv;
        preview.setImageDrawable(new Placeholder(Cats.color("fashion"), "फ़ोटो"));
        photoRow.addView(pv, lp(dp(this, 130), WRAP));
        LinearLayout pcol = col(this);
        pcol.setPadding(dp(this, 12), 0, 0, 0);
        pcol.addView(tv(this, "फ़ोटो", 13, TEXT, true));
        TextView gal = smallButton(this, "गैलरी से फ़ोटो चुनें", GREEN);
        gal.setId(R.id.b_gallery);
        gal.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.setType("image/*");
                i.addCategory(Intent.CATEGORY_OPENABLE);
                try { startActivityForResult(Intent.createChooser(i, "फ़ोटो चुनें"), RC_PICK); }
                catch (Exception e) { Toast.makeText(AddDealActivity.this, "गैलरी नहीं खुली", Toast.LENGTH_SHORT).show(); }
            }
        });
        pcol.addView(gal, margins(lp(WRAP, WRAP), this, 0, 6, 0, 0));
        galleryNote = tv(this, "", 12, GREEN, true);
        galleryNote.setVisibility(View.GONE);
        galleryNote.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { imageData = ""; galleryNote.setVisibility(View.GONE); showPreview(); }
        });
        pcol.addView(galleryNote, margins(lp(WRAP, WRAP), this, 0, 6, 0, 0));
        pcol.addView(tv(this, "या फ़ोटो का लिंक (स्टोर ऐप में फ़ोटो पर लंबा दबाएँ → Copy image link):", 12, TEXT2, false), margins(lp(MATCH, WRAP), this, 0, 8, 0, 0));
        photoRow.addView(pcol, lpw(1));
        body.addView(photoRow, margins(lp(MATCH, WRAP), this, 0, 12, 0, 0));
        imgUrl = field(this, "फ़ोटो का लिंक https://…", R.id.f_imgurl, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        body.addView(imgUrl);
        TextView pasteImg = link(this, "फ़ोटो लिंक पेस्ट करें");
        pasteImg.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String u = Extractor.firstUrl(clipText());
                if (u == null) { Toast.makeText(AddDealActivity.this, "क्लिपबोर्ड में कोई लिंक नहीं है", Toast.LENGTH_SHORT).show(); return; }
                imgUrl.setText(u);
            }
        });
        body.addView(pasteImg);
        imgUrl.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) { if (imageData.isEmpty()) showPreview(); }
        });

        body.addView(label("प्रोडक्ट का नाम"));
        title = field(this, "जैसे boAt Airdopes 141", R.id.f_title, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        body.addView(title);

        LinearLayout two = row(this);
        LinearLayout c1 = col(this), c2 = col(this);
        c1.addView(label("दाम ₹ (Price)"));
        price = field(this, "499", R.id.f_price, InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        c1.addView(price);
        c2.addView(label("MRP ₹ (अगर पता हो)"));
        mrp = field(this, "खाली छोड़ सकते हैं", R.id.f_mrp, InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        c2.addView(mrp);
        two.addView(c1, lpw(1));
        LinearLayout.LayoutParams p2 = lpw(1);
        p2.setMargins(dp(this, 10), 0, 0, 0);
        two.addView(c2, p2);
        body.addView(two, lp(MATCH, WRAP));

        LinearLayout sel = row(this);
        LinearLayout s1 = col(this), s2 = col(this);
        s1.addView(label("स्टोर"));
        storeSp = spinner(Cats.STORES);
        s1.addView(storeSp);
        s2.addView(label("कैटेगरी"));
        String[] catLabels = new String[CAT_KEYS.length];
        for (int i = 0; i < CAT_KEYS.length; i++) catLabels[i] = Cats.hi(CAT_KEYS[i]);
        catSp = spinner(catLabels);
        catSp.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, android.view.MotionEvent e) { catTouched = true; return false; }
        });
        s2.addView(catSp);
        sel.addView(s1, lpw(1));
        LinearLayout.LayoutParams p3 = lpw(1);
        p3.setMargins(dp(this, 10), 0, 0, 0);
        sel.addView(s2, p3);
        body.addView(sel, lp(MATCH, WRAP));

        body.addView(label("कैशबैक % (ग्राहक को कितना वापस)"));
        cashback = field(this, "जैसे 5", R.id.f_cashback, InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        cashback.setText("5");
        body.addView(cashback);
        body.addView(label("विवरण (छोटा, Hinglish चलेगा)"));
        desc = field(this, "जैसे 40 ghante battery, fast charging", R.id.f_desc, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        desc.setSingleLine(false);
        desc.setMinLines(2);
        body.addView(desc);
        active = new CheckBox(this);
        active.setText("ऐप में दिखाएँ (चालू)");
        active.setTextColor(TEXT);
        active.setChecked(true);
        body.addView(active, margins(lp(MATCH, WRAP), this, 0, 8, 0, 0));

        saveBtn = button(this, editId != null ? "बदलाव सेव करें" : "डील सेव करें", GREEN);
        saveBtn.setId(R.id.b_save);
        saveBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { save(); } });
        body.addView(saveBtn);

        if (editId != null) fillFromEdit();
        else if (pendingUrl != null && !pendingUrl.isEmpty()) { link.setText(pendingUrl); fetch(); }
    }

    private void fillFromEdit() {
        Deal d = AdminDeals.cached(editId);
        if (d == null) { setStatus("यह डील नहीं मिली — एडमिन पेज से फिर खोलें।", RED); return; }
        link.setText(d.link);
        title.setText(d.title);
        price.setText(plain(d.price));
        mrp.setText(d.mrp > 0 ? plain(d.mrp) : "");
        imgUrl.setText(d.image);
        cashback.setText(plain(d.cashbackPercent));
        desc.setText(d.description);
        active.setChecked(d.active);
        setStore(d.store);
        int ci = indexOf(CAT_KEYS, d.category);
        if (ci >= 0) { catSp.setSelection(ci); catTouched = true; }
        if (d.imageData != null && !d.imageData.isEmpty()) setGallery(d.imageData);
        showPreview();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        // Android 10+ lets an app read the clipboard only while it has focus
        if (!hasFocus || !formShown || clipOffered || fromShare || editId != null) return;
        clipOffered = true;
        if (link == null || link.getText().length() > 0) return;
        final String u = Extractor.firstUrl(clipText());
        if (u == null || Extractor.store(u).isEmpty()) return;
        new AlertDialog.Builder(this)
                .setTitle("क्लिपबोर्ड में प्रोडक्ट लिंक मिला")
                .setMessage(Extractor.store(u) + " का लिंक कॉपी किया हुआ है:\n\n" + u + "\n\nक्या इसी की डील बनाएँ?")
                .setPositiveButton("हाँ, डालें", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface di, int w) { link.setText(u); fetch(); }
                })
                .setNegativeButton("नहीं", null)
                .show();
    }

    private String clipText() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) return "";
            ClipData cd = cm.getPrimaryClip();
            if (cd == null || cd.getItemCount() == 0) return "";
            CharSequence t = cd.getItemAt(0).coerceToText(this);
            return t == null ? "" : t.toString();
        } catch (Exception e) { return ""; }
    }

    private void fetch() {
        String raw = link.getText().toString().trim();
        final String u = Extractor.firstUrl(raw);
        if (u == null) { setStatus("सही लिंक डालें (https:// से शुरू)।", RED); return; }
        if (!raw.equals(u)) link.setText(u);
        String st = Extractor.store(u);
        if (!st.isEmpty()) setStore(st);
        final int g = ++fetchGen;
        setStatus("पेज से फ़ोटो, नाम और दाम ला रहे हैं…", TEXT2);
        fetchBtn.setEnabled(false);
        fetchBtn.setAlpha(0.6f);
        Fb.run(new Fb.Job<Extractor.Result>() {
            public Extractor.Result call() { return Extractor.fetch(u); }
        }, new Fb.Done<Extractor.Result>() {
            public void ok(Extractor.Result r) {
                if (g != fetchGen || isFinishing()) return;
                fetchBtn.setEnabled(true);
                fetchBtn.setAlpha(1f);
                apply(r);
            }
            public void fail(Exception e) {
                if (g != fetchGen) return;
                fetchBtn.setEnabled(true);
                fetchBtn.setAlpha(1f);
                setStatus(blockedMsg(Extractor.store(u)), 0xFF7A4B00);
            }
        });
    }

    private void apply(Extractor.Result r) {
        String st = !r.store.isEmpty() ? r.store : Extractor.store(r.finalUrl);
        if (!st.isEmpty()) setStore(st);
        // keep the full product URL rather than a short link, when it is a store page
        if (!r.finalUrl.isEmpty() && !Extractor.store(r.finalUrl).isEmpty() && !r.finalUrl.equals(r.url) && r.hasAnything())
            link.setText(r.finalUrl);
        if (!r.title.isEmpty()) title.setText(r.title);
        if (r.price > 0) price.setText(plain(r.price));
        if (r.mrp > r.price) mrp.setText(plain(r.mrp));
        if (!r.image.isEmpty()) { imgUrl.setText(r.image); if (imageData.isEmpty()) showPreview(); }
        if (!r.title.isEmpty() && !catTouched) {
            int ci = indexOf(CAT_KEYS, Extractor.guessCategory(r.title));
            if (ci >= 0) catSp.setSelection(ci);
        }
        if (!r.hasAnything()) { setStatus(blockedMsg(st), 0xFF7A4B00); return; }
        StringBuilder miss = new StringBuilder();
        if (r.image.isEmpty()) miss.append(" फ़ोटो");
        if (r.title.isEmpty()) miss.append(" नाम");
        if (r.price <= 0) miss.append(" दाम");
        if (miss.length() == 0) setStatus("✓ फ़ोटो, नाम और दाम आ गए — एक बार जाँच लें, फिर सेव करें।", GREEN);
        else setStatus("कुछ जानकारी आ गई। ये ख़ुद भरें:" + miss + "। फ़ोटो के लिए नीचे लिंक पेस्ट करें या गैलरी से चुनें।", 0xFF7A4B00);
    }

    static String blockedMsg(String store) {
        String s = store == null || store.isEmpty() ? "यह वेबसाइट" : store;
        return s + " ने अभी पेज से जानकारी लेने नहीं दी (Meesho / Flipkart पर ऐसा अक्सर होता है)। कोई बात नहीं — "
                + "नाम और दाम ख़ुद भर दें। फ़ोटो के लिए स्टोर ऐप में फ़ोटो पर लंबा दबाकर लिंक कॉपी करें और नीचे पेस्ट करें, "
                + "या स्क्रीनशॉट लेकर गैलरी से चुनें।";
    }

    private void setStatus(String s, int color) {
        status.setText(s);
        status.setTextColor(color);
        status.setVisibility(s.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void showPreview() {
        if (!imageData.isEmpty()) {
            ImageLoader.get(this).load("data:image/jpeg;base64," + imageData, preview, catKey(), "फ़ोटो", null);
            return;
        }
        String u = imgUrl.getText().toString().trim();
        ImageLoader.get(this).load(u.startsWith("http") ? u : "", preview, catKey(), "फ़ोटो", Cats.STORES[storeSp.getSelectedItemPosition()]);
    }

    // ---------------------------------------------------------------- gallery

    private void pickGallery(final Uri uri) {
        setStatus("फ़ोटो छोटी कर रहे हैं…", TEXT2);
        Fb.run(new Fb.Job<String>() {
            public String call() throws Exception { return compress(uri); }
        }, new Fb.Done<String>() {
            public void ok(String b64) { setGallery(b64); setStatus("✓ गैलरी की फ़ोटो लग गई।", GREEN); }
            public void fail(Exception e) { setStatus("यह फ़ोटो नहीं खुल पाई — कोई दूसरी चुनें।", RED); }
        });
    }

    private void setGallery(String b64) {
        imageData = b64;
        galleryNote.setText("गैलरी फ़ोटो लगी है (" + (b64.length() * 3 / 4 / 1024) + " KB) · हटाएँ ✕");
        galleryNote.setVisibility(View.VISIBLE);
        showPreview();
    }

    /** ~600 px on the long side, JPEG quality 75, stepped down until the file is under 300 KB. Base64, no wrap. */
    private String compress(Uri uri) throws Exception {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        InputStream in = getContentResolver().openInputStream(uri);
        BitmapFactory.decodeStream(in, null, o);
        if (in != null) in.close();
        if (o.outWidth <= 0 || o.outHeight <= 0) throw new Exception("not an image");
        int s = 1;
        while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= 600) s *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = s;
        in = getContentResolver().openInputStream(uri);
        Bitmap bm = BitmapFactory.decodeStream(in, null, o2);
        if (in != null) in.close();
        if (bm == null) throw new Exception("decode failed");
        int target = 600;
        byte[] out = null;
        for (int attempt = 0; attempt < 6; attempt++) {
            int w = bm.getWidth(), h = bm.getHeight();
            float k = Math.min(1f, target / (float) Math.max(w, h));
            Bitmap sc = k < 1f ? Bitmap.createScaledBitmap(bm, Math.max(1, Math.round(w * k)), Math.max(1, Math.round(h * k)), true) : bm;
            int q = attempt < 3 ? 75 - attempt * 10 : 55;
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            sc.compress(Bitmap.CompressFormat.JPEG, q, bo);
            out = bo.toByteArray();
            if (sc != bm) sc.recycle();
            if (out.length < 300 * 1024) break;
            if (attempt >= 2) target = target * 4 / 5;
        }
        bm.recycle();
        return Base64.encodeToString(out, Base64.NO_WRAP);
    }

    // ---------------------------------------------------------------- save

    private void save() {
        final String l = Extractor.firstUrl(link.getText().toString().trim());
        final String t = title.getText().toString().trim();
        final double p = Extractor.num(price.getText().toString());
        double m = Extractor.num(mrp.getText().toString());
        final String img = imgUrl.getText().toString().trim();
        if (l == null) { setStatus("प्रोडक्ट का सही लिंक डालें।", RED); return; }
        if (t.isEmpty()) { setStatus("प्रोडक्ट का नाम डालें।", RED); title.requestFocus(); return; }
        if (p <= 0) { setStatus("दाम (₹) डालें।", RED); price.requestFocus(); return; }
        if (imageData.isEmpty() && !img.startsWith("http")) { setStatus("फ़ोटो चाहिए — फ़ोटो का लिंक डालें या गैलरी से चुनें।", RED); return; }
        if (m <= p) m = 0;   // no strike-through or "0% छूट" without a real MRP
        double cb = Math.max(0, Math.min(50, Extractor.num(cashback.getText().toString())));
        final Map<String, Object> f = new LinkedHashMap<>();
        f.put("title", t);
        f.put("store", Cats.STORES[storeSp.getSelectedItemPosition()]);
        f.put("category", catKey());
        f.put("price", p);
        f.put("mrp", m);
        f.put("cashbackPercent", cb);
        f.put("image", img.startsWith("http") ? img : "");
        f.put("imageData", imageData);
        f.put("link", l);
        f.put("description", desc.getText().toString().trim());
        f.put("active", active.isChecked());
        f.put("sample", Boolean.FALSE);
        f.put("updatedAt", new Date());
        if (editId == null) f.put("createdAt", new Date());
        saveBtn.setEnabled(false);
        saveBtn.setAlpha(0.6f);
        saveBtn.setText("सेव हो रहा है…");
        Fb.run(new Fb.Job<String>() {
            public String call() throws Exception {
                if (editId != null) { Fb.patchDoc(AddDealActivity.this, "deals/" + editId, f); return editId; }
                return Fb.createDoc(AddDealActivity.this, "deals", null, f);
            }
        }, new Fb.Done<String>() {
            public void ok(String id) {
                Toast.makeText(AddDealActivity.this, editId != null ? "डील बदल गई" : "डील जुड़ गई! ऐप में सबसे ऊपर दिखेगी", Toast.LENGTH_LONG).show();
                DealRepo.refreshFirestore(AddDealActivity.this, null);
                finish();
            }
            public void fail(Exception e) {
                saveBtn.setEnabled(true);
                saveBtn.setAlpha(1f);
                saveBtn.setText(editId != null ? "बदलाव सेव करें" : "डील सेव करें");
                String c = e instanceof Fb.FbError ? ((Fb.FbError) e).code : "";
                setStatus(c != null && c.startsWith("PERMISSION_DENIED")
                        ? "सेव नहीं हुआ: यह अकाउंट एडमिन नहीं है (Firebase में admins/{UID} देखें)।" : "सेव नहीं हुआ: " + Fb.hindi(e), RED);
            }
        });
    }

    // ---------------------------------------------------------------- small helpers

    private String catKey() { return catSp == null ? "fashion" : CAT_KEYS[Math.max(0, catSp.getSelectedItemPosition())]; }

    private void setStore(String st) {
        int i = indexOf(Cats.STORES, st);
        if (i >= 0 && storeSp != null) storeSp.setSelection(i);
    }

    static int indexOf(String[] a, String v) {
        if (v == null) return -1;
        for (int i = 0; i < a.length; i++) if (a[i].equalsIgnoreCase(v)) return i;
        return -1;
    }

    static String plain(double v) {
        return Math.abs(v - Math.round(v)) < 0.005 ? String.valueOf(Math.round(v)) : String.valueOf(v);
    }

    private Spinner spinner(String[] items) {
        Spinner s = new Spinner(this, Spinner.MODE_DROPDOWN);
        ArrayAdapter<String> ad = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, items);
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(ad);
        s.setBackground(stroke(SURFACE, DIVIDER, dp(this, 1), dp(this, 10)));
        s.setPadding(dp(this, 6), dp(this, 6), dp(this, 6), dp(this, 6));
        s.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                if (v instanceof TextView) ((TextView) v).setTextColor(TEXT);
            }
            public void onNothingSelected(AdapterView<?> p) { }
        });
        LinearLayout.LayoutParams lp = lp(MATCH, WRAP);
        lp.setMargins(0, dp(this, 6), 0, dp(this, 4));
        s.setLayoutParams(lp);
        return s;
    }

    private View label(String s) {
        TextView t = tv(this, s, 13, TEXT, true);
        t.setPadding(0, dp(this, 12), 0, 0);
        return t;
    }

    private View msg(String head, String sub) {
        LinearLayout l = box(this);
        l.addView(tv(this, head, 20, TEXT, true));
        TextView s = tv(this, sub, 14, TEXT2, false);
        s.setLineSpacing(0, 1.15f);
        s.setPadding(0, dp(this, 6), 0, 0);
        l.addView(s);
        return l;
    }

    private View linkCard(String u) {
        LinearLayout l = box(this);
        String st = Extractor.store(u);
        l.addView(tv(this, (st.isEmpty() ? "शेयर किया गया लिंक" : st + " का लिंक") + " · लॉगिन के बाद अपने-आप भरेगा", 12, TEXT2, true));
        TextView t = ellipsize(tv(this, u, 13, ORANGE_DARK, false), 3);
        t.setPadding(0, dp(this, 4), 0, 0);
        l.addView(t);
        return l;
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
}
