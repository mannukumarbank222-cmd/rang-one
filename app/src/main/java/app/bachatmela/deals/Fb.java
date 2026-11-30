package app.bachatmela.deals;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * Firebase over plain REST (no SDK): Identity Toolkit for email/password accounts and Firestore REST v1 for data.
 * The API key is the public client key; access is enforced by the Firestore security rules.
 * Every network method here is blocking — call it through {@link #run}.
 */
public final class Fb {
    public static final String API_KEY = "AIzaSyB6MTLcQjQbn-m0EDXLjvWnPSeRw-IAWA4";
    public static final String PROJECT = "bachat-mela";
    static final String AUTH = "https://identitytoolkit.googleapis.com/v1/accounts:";
    static final String TOKEN = "https://securetoken.googleapis.com/v1/token?key=" + API_KEY;
    static final String DB = "projects/" + PROJECT + "/databases/(default)/documents";
    static final String FS = "https://firestore.googleapis.com/v1/" + DB;

    /** A Firebase call failed. {@code code} is the API's error message (EMAIL_EXISTS, PERMISSION_DENIED, …). */
    public static class FbError extends Exception {
        public final String code; public final int http;
        FbError(int http, String code) { super(code); this.http = http; this.code = code; }
    }

    // ------------------------------------------------------------------ session

    private static final String P = "bachat_auth";
    private static SharedPreferences sp(Context c) { return c.getApplicationContext().getSharedPreferences(P, Context.MODE_PRIVATE); }

    public static boolean loggedIn(Context c) { return !sp(c).getString("refresh", "").isEmpty(); }
    public static String uid(Context c) { return sp(c).getString("uid", ""); }
    public static String email(Context c) { return sp(c).getString("email", ""); }
    /** Cached: is the logged-in user an admin (admins/{uid} exists). Refreshed by {@link #checkAdmin}. */
    public static boolean isAdminCached(Context c) { return loggedIn(c) && sp(c).getBoolean("admin", false); }

    private static void saveSession(Context c, JSONObject r) {
        long exp = System.currentTimeMillis() + 1000L * Long.parseLong(r.optString("expiresIn", "3600"));
        sp(c).edit().putString("uid", r.optString("localId")).putString("email", r.optString("email"))
                .putString("id", r.optString("idToken")).putString("refresh", r.optString("refreshToken"))
                .putLong("exp", exp).putBoolean("admin", false).apply();
    }

    public static void logout(Context c) { sp(c).edit().clear().apply(); }

    /** A valid ID token, refreshed with the stored refresh token when it is (nearly) expired. */
    public static synchronized String token(Context c) throws Exception {
        SharedPreferences s = sp(c);
        String id = s.getString("id", ""), rt = s.getString("refresh", "");
        if (rt.isEmpty()) throw new FbError(401, "NOT_LOGGED_IN");
        if (!id.isEmpty() && s.getLong("exp", 0) - System.currentTimeMillis() > 5 * 60 * 1000) return id;
        String body = "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(rt, "UTF-8");
        JSONObject r = new JSONObject(http("POST", TOKEN, body, "application/x-www-form-urlencoded", null));
        long exp = System.currentTimeMillis() + 1000L * Long.parseLong(r.optString("expires_in", "3600"));
        s.edit().putString("id", r.optString("id_token")).putString("refresh", r.optString("refresh_token", rt))
                .putLong("exp", exp).apply();
        return r.optString("id_token");
    }

    // ------------------------------------------------------------------ accounts

    private static JSONObject auth(String method, JSONObject body) throws Exception {
        return new JSONObject(http("POST", AUTH + method + "?key=" + API_KEY, body.toString(), "application/json", null));
    }

    /** Creates the account, saves the session, writes users/{uid} and sends the verification email. */
    public static void signUp(Context c, String name, String email, String pass, String referredBy) throws Exception {
        JSONObject r = auth("signUp", new JSONObject().put("email", email).put("password", pass).put("returnSecureToken", true));
        saveSession(c, r);
        Map<String, Object> u = new LinkedHashMap<>();
        u.put("name", name);
        u.put("email", email);
        u.put("upiId", "");
        u.put("createdAt", new Date());
        u.put("referralCode", referralCode(r.optString("localId")));
        if (referredBy != null && !referredBy.trim().isEmpty()) u.put("referredBy", referredBy.trim().toUpperCase(Locale.ROOT));
        createDoc(c, "users", r.optString("localId"), u);
        cacheName(c, name);
        try { sendVerify(c); } catch (Exception ignored) { }
    }

    public static void signIn(Context c, String email, String pass) throws Exception {
        JSONObject r = auth("signInWithPassword", new JSONObject().put("email", email).put("password", pass).put("returnSecureToken", true));
        saveSession(c, r);
        // make sure a profile exists (e.g. account created elsewhere)
        try { cacheName(c, str(profile(c), "name")); } catch (FbError e) {
            if (e.http == 404) {
                Map<String, Object> u = new LinkedHashMap<>();
                u.put("name", ""); u.put("email", email); u.put("upiId", "");
                u.put("createdAt", new Date()); u.put("referralCode", referralCode(uid(c)));
                createDoc(c, "users", uid(c), u);
            }
        }
    }

    public static void sendReset(String email) throws Exception {
        auth("sendOobCode", new JSONObject().put("requestType", "PASSWORD_RESET").put("email", email));
    }

    public static void sendVerify(Context c) throws Exception {
        auth("sendOobCode", new JSONObject().put("requestType", "VERIFY_EMAIL").put("idToken", token(c)));
    }

    public static boolean emailVerified(Context c) throws Exception {
        JSONObject r = auth("lookup", new JSONObject().put("idToken", token(c)));
        JSONArray us = r.optJSONArray("users");
        return us != null && us.length() > 0 && us.getJSONObject(0).optBoolean("emailVerified");
    }

    /**
     * Re-checks the password (deletion needs a recent sign-in), clears the profile document (the rules do not
     * let a client delete it) and deletes the Firebase Auth account.
     */
    public static void deleteAccount(Context c, String pass) throws Exception {
        String email = email(c);
        signInRaw(c, email, pass);
        Map<String, Object> wipe = new LinkedHashMap<>();
        wipe.put("name", ""); wipe.put("email", ""); wipe.put("upiId", ""); wipe.put("deleted", Boolean.TRUE);
        wipe.put("deletedAt", new Date());
        try { patchDoc(c, "users/" + uid(c), wipe); } catch (Exception ignored) { }
        auth("delete", new JSONObject().put("idToken", token(c)));
        logout(c);
    }

    private static void signInRaw(Context c, String email, String pass) throws Exception {
        saveSession(c, auth("signInWithPassword", new JSONObject().put("email", email).put("password", pass).put("returnSecureToken", true)));
    }

    public static String referralCode(String uid) {
        StringBuilder sb = new StringBuilder();
        for (char ch : uid.toCharArray()) {
            if (Character.isLetterOrDigit(ch)) sb.append(Character.toUpperCase(ch));
            if (sb.length() == 6) break;
        }
        while (sb.length() < 6) sb.append('X');
        return sb.toString();
    }

    public static boolean checkAdmin(Context c) throws Exception {
        boolean admin;
        try { getDoc(c, "admins/" + uid(c)); admin = true; }
        catch (FbError e) { if (e.http == 404 || e.http == 403) admin = false; else throw e; }
        sp(c).edit().putBoolean("admin", admin).apply();
        return admin;
    }

    public static Map<String, Object> profile(Context c) throws Exception { return getDoc(c, "users/" + uid(c)); }

    // ------------------------------------------------------------------ firestore

    private static String bearer(Context c) throws Exception { return "Bearer " + token(c); }

    public static Map<String, Object> getDoc(Context c, String path) throws Exception {
        return decodeDoc(new JSONObject(http("GET", FS + "/" + path, null, null, bearer(c))));
    }

    /** Creates collection/id (id may be null for an auto id). Returns the new document id. */
    public static String createDoc(Context c, String collection, String id, Map<String, Object> fields) throws Exception {
        String url = FS + "/" + collection + (id != null ? "?documentId=" + URLEncoder.encode(id, "UTF-8") : "");
        JSONObject r = new JSONObject(http("POST", url, new JSONObject().put("fields", encode(fields)).toString(), "application/json", bearer(c)));
        String name = r.optString("name");
        return name.substring(name.lastIndexOf('/') + 1);
    }

    /** Deletes a document (admin only for deals/*). */
    public static void deleteDoc(Context c, String path) throws Exception {
        http("DELETE", FS + "/" + path, null, null, bearer(c));
    }

    /** Lists a publicly readable collection without a login (API key only). */
    public static List<Map<String, Object>> listPublic(String collection) throws Exception {
        List<Map<String, Object>> out = new ArrayList<>();
        String pageToken = null;
        for (int page = 0; page < 10; page++) {
            String url = FS + "/" + collection + "?pageSize=300&key=" + API_KEY
                    + (pageToken != null ? "&pageToken=" + URLEncoder.encode(pageToken, "UTF-8") : "");
            JSONObject r = new JSONObject(http("GET", url, null, null, null));
            JSONArray docs = r.optJSONArray("documents");
            if (docs != null) for (int i = 0; i < docs.length(); i++) out.add(decodeDoc(docs.getJSONObject(i)));
            pageToken = r.optString("nextPageToken", "");
            if (pageToken.isEmpty()) break;
        }
        return out;
    }

    /**
     * Updates only the given fields of an existing document. Uses documents:commit (a POST with an update write and
     * an updateMask) because HttpURLConnection cannot send PATCH.
     */
    public static void patchDoc(Context c, String path, Map<String, Object> fields) throws Exception {
        JSONArray mask = new JSONArray();
        for (String k : fields.keySet()) mask.put(k);
        JSONObject w = new JSONObject()
                .put("update", new JSONObject().put("name", DB + "/" + path).put("fields", encode(fields)))
                .put("updateMask", new JSONObject().put("fieldPaths", mask))
                .put("currentDocument", new JSONObject().put("exists", true));
        http("POST", FS + ":commit", new JSONObject().put("writes", new JSONArray().put(w)).toString(), "application/json", bearer(c));
    }

    /** Cached profile name (set at sign-up / profile load) for greetings. */
    public static String cachedName(Context c) { return sp(c).getString("name", ""); }
    public static void cacheName(Context c, String n) { sp(c).edit().putString("name", n == null ? "" : n).apply(); }

    /** One-time flags (for example the "log in for cashback" hint). */
    public static boolean once(Context c, String key) {
        SharedPreferences s = c.getApplicationContext().getSharedPreferences("bachat_flags", Context.MODE_PRIVATE);
        if (s.getBoolean(key, false)) return false;
        s.edit().putBoolean(key, true).apply();
        return true;
    }

    /**
     * runQuery on one collection. {@code where} pairs are field, value (EQUAL filters, ANDed). orderField may be
     * null. Keep ordering off when there is an equality filter — that combination needs a composite index.
     */
    public static List<Map<String, Object>> query(Context c, String collection, String orderField, int limit, Object... where) throws Exception {
        JSONObject sq = new JSONObject();
        sq.put("from", new JSONArray().put(new JSONObject().put("collectionId", collection)));
        List<JSONObject> filters = new ArrayList<>();
        for (int i = 0; i + 1 < where.length; i += 2) {
            filters.add(new JSONObject().put("fieldFilter", new JSONObject()
                    .put("field", new JSONObject().put("fieldPath", where[i]))
                    .put("op", "EQUAL").put("value", value(where[i + 1]))));
        }
        if (filters.size() == 1) sq.put("where", filters.get(0));
        else if (filters.size() > 1) {
            JSONArray fa = new JSONArray();
            for (JSONObject f : filters) fa.put(f);
            sq.put("where", new JSONObject().put("compositeFilter", new JSONObject().put("op", "AND").put("filters", fa)));
        }
        if (orderField != null) sq.put("orderBy", new JSONArray().put(new JSONObject()
                .put("field", new JSONObject().put("fieldPath", orderField)).put("direction", "DESCENDING")));
        if (limit > 0) sq.put("limit", limit);
        String res = http("POST", FS + ":runQuery", new JSONObject().put("structuredQuery", sq).toString(), "application/json", bearer(c));
        JSONArray arr = new JSONArray(res);
        List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            if (o.has("document")) out.add(decodeDoc(o.getJSONObject("document")));
        }
        return out;
    }

    // ------------------------------------------------------------------ value encoding

    static JSONObject encode(Map<String, Object> m) throws Exception {
        JSONObject o = new JSONObject();
        for (Map.Entry<String, Object> e : m.entrySet()) o.put(e.getKey(), value(e.getValue()));
        return o;
    }

    static JSONObject value(Object v) throws Exception {
        JSONObject o = new JSONObject();
        if (v == null) o.put("nullValue", JSONObject.NULL);
        else if (v instanceof Boolean) o.put("booleanValue", v);
        else if (v instanceof Integer || v instanceof Long) o.put("integerValue", String.valueOf(v));
        else if (v instanceof Number) o.put("doubleValue", ((Number) v).doubleValue());
        else if (v instanceof Date) o.put("timestampValue", iso((Date) v));
        else o.put("stringValue", String.valueOf(v));
        return o;
    }

    /** Document -> map of plain values; adds "_id" (document id). Timestamps become Date. */
    static Map<String, Object> decodeDoc(JSONObject doc) {
        Map<String, Object> m = new LinkedHashMap<>();
        String name = doc.optString("name");
        m.put("_id", name.substring(name.lastIndexOf('/') + 1));
        JSONObject f = doc.optJSONObject("fields");
        if (f == null) return m;
        Iterator<String> it = f.keys();
        while (it.hasNext()) {
            String k = it.next();
            JSONObject v = f.optJSONObject(k);
            if (v == null) continue;
            if (v.has("stringValue")) m.put(k, v.optString("stringValue"));
            else if (v.has("doubleValue")) m.put(k, v.optDouble("doubleValue"));
            else if (v.has("integerValue")) m.put(k, (double) Long.parseLong(v.optString("integerValue", "0")));
            else if (v.has("booleanValue")) m.put(k, v.optBoolean("booleanValue"));
            else if (v.has("timestampValue")) m.put(k, parseIso(v.optString("timestampValue")));
        }
        return m;
    }

    static String iso(Date d) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(d);
    }

    static Date parseIso(String s) {
        try {
            String t = s.replaceAll("\\.(\\d{3})\\d*Z$", ".$1Z");
            if (!t.contains(".")) t = t.replace("Z", ".000Z");
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            return f.parse(t);
        } catch (Exception e) { return new Date(0); }
    }

    public static String str(Map<String, Object> m, String k) { Object v = m.get(k); return v == null ? "" : String.valueOf(v); }
    public static double num(Map<String, Object> m, String k) { Object v = m.get(k); return v instanceof Number ? ((Number) v).doubleValue() : 0; }
    public static Date date(Map<String, Object> m, String k) { Object v = m.get(k); return v instanceof Date ? (Date) v : new Date(0); }

    public static String when(Date d) {
        if (d == null || d.getTime() == 0) return "";
        return new SimpleDateFormat("d MMM yyyy, h:mm a", new Locale("en", "IN")).format(d);
    }

    private static final String AZ = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
    private static final SecureRandom RND = new SecureRandom();
    /** 20-char id like Firestore's own auto ids, so the click id is known before the request goes out. */
    public static String newId() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 20; i++) sb.append(AZ.charAt(RND.nextInt(AZ.length())));
        return sb.toString();
    }

    // ------------------------------------------------------------------ http

    static String http(String method, String url, String body, String type, String auth) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        try {
            if ("PATCH".equals(method)) {
                con.setRequestMethod("POST");
                con.setRequestProperty("X-HTTP-Method-Override", "PATCH");
            } else con.setRequestMethod(method);
            con.setConnectTimeout(10000);
            con.setReadTimeout(15000);
            if (auth != null) con.setRequestProperty("Authorization", auth);
            if (body != null) {
                con.setDoOutput(true);
                con.setRequestProperty("Content-Type", type + "; charset=utf-8");
                OutputStream os = con.getOutputStream();
                os.write(body.getBytes("UTF-8"));
                os.close();
            }
            int code = con.getResponseCode();
            InputStream in = code < 400 ? con.getInputStream() : con.getErrorStream();
            String res = in == null ? "" : DealRepo.readAll(in);
            if (code >= 400) {
                String msg = "HTTP_" + code;
                try {
                    Object e = new JSONObject(res).opt("error");
                    if (e instanceof JSONObject) {
                        JSONObject eo = (JSONObject) e;
                        msg = eo.optString("status", "");
                        String m2 = eo.optString("message", "");
                        // Identity Toolkit puts the code in message ("WEAK_PASSWORD : Password should be…")
                        if (url.startsWith(AUTH) || url.startsWith(TOKEN) || msg.isEmpty()) msg = m2.split(" ")[0];
                    } else if (e instanceof String) msg = (String) e;
                } catch (Exception ignored) { }
                throw new FbError(code, msg);
            }
            return res;
        } finally { con.disconnect(); }
    }

    /** Hindi message for an error, for toasts and form errors. */
    public static String hindi(Exception e) {
        if (!(e instanceof FbError)) return "इंटरनेट से जुड़ नहीं पाए। कनेक्शन देखकर फिर कोशिश करें।";
        String c = ((FbError) e).code;
        if (c == null) c = "";
        if (c.startsWith("EMAIL_EXISTS")) return "यह ईमेल पहले से रजिस्टर है — लॉगिन करें।";
        if (c.startsWith("INVALID_LOGIN_CREDENTIALS") || c.startsWith("INVALID_PASSWORD") || c.startsWith("EMAIL_NOT_FOUND"))
            return "ईमेल या पासवर्ड ग़लत है।";
        if (c.startsWith("INVALID_EMAIL")) return "ईमेल सही नहीं है।";
        if (c.startsWith("WEAK_PASSWORD")) return "पासवर्ड कम से कम 6 अक्षर का रखें।";
        if (c.startsWith("TOO_MANY_ATTEMPTS")) return "बहुत बार कोशिश हुई। थोड़ी देर बाद फिर करें।";
        if (c.startsWith("USER_DISABLED")) return "यह अकाउंट बंद कर दिया गया है।";
        if (c.startsWith("CREDENTIAL_TOO_OLD") || c.startsWith("TOKEN_EXPIRED") || c.startsWith("NOT_LOGGED_IN")
                || c.startsWith("INVALID_REFRESH_TOKEN") || c.startsWith("USER_NOT_FOUND")) return "फिर से लॉगिन करें।";
        if (c.startsWith("PERMISSION_DENIED")) return "इसकी अनुमति नहीं है।";
        return "कुछ गड़बड़ हुई (" + c + ")। फिर कोशिश करें।";
    }

    // ------------------------------------------------------------------ async

    public interface Job<T> { T call() throws Exception; }
    public interface Done<T> { void ok(T v); void fail(Exception e); }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public static <T> void run(final Job<T> job, final Done<T> done) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    final T v = job.call();
                    MAIN.post(new Runnable() { public void run() { done.ok(v); } });
                } catch (final Exception e) {
                    android.util.Log.w("BM_FB", "call failed: " + e);
                    MAIN.post(new Runnable() { public void run() { done.fail(e); } });
                }
            }
        }, "fb").start();
    }

    private Fb() { }
}
