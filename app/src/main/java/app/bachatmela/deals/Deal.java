package app.bachatmela.deals;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** One deal. The link field may be a plain store URL today and an affiliate (EarnKaro / Cuelinks) link later. */
public class Deal {
    public String id, title, store, category, image, link, description;
    /** Photo picked from the owner's gallery, base64 JPEG (no "data:" prefix). Used when not empty. */
    public String imageData = "";
    public double mrp, price;
    /** Owner can switch a deal off without deleting it (Firestore deals). */
    public boolean active = true;
    /** Placeholder/demo row: hidden as soon as any real deal exists. */
    public boolean sample;
    /** Milliseconds; 0 for deals.json rows. */
    public long createdAt;
    /** true for deals that came from the Firestore deals collection (owner added them in the app). */
    public boolean fromFirestore;
    /** Share of the price given back as cashback (owner sets it per deal in deals.json). */
    public double cashbackPercent;

    /** A real MRP above the price exists — only then show strike-through, % off and savings. */
    public boolean hasMrp() { return mrp > 0 && price >= 0 && mrp > price; }

    public int percentOff() {
        if (!hasMrp()) return 0;
        return (int) Math.round((mrp - price) * 100.0 / mrp);
    }

    public double savings() { return hasMrp() ? mrp - price : 0; }

    /** What the image loader should show: the gallery photo when there is one, else the image URL. */
    public String imageSrc() {
        if (imageData != null && !imageData.isEmpty())
            return imageData.startsWith("data:") ? imageData : "data:image/jpeg;base64," + imageData;
        return image;
    }

    /** Estimated cashback on the deal price, rounded down to whole rupees. */
    public double estCashback() { return Math.floor(price * cashbackPercent / 100.0); }

    public String cashbackLabel() {
        double p = cashbackPercent;
        return (Math.abs(p - Math.round(p)) < 0.01 ? String.valueOf(Math.round(p)) : String.valueOf(p)) + "% कैशबैक";
    }

    public boolean isLoot() { return percentOff() >= 70; }

    public static Deal fromJson(JSONObject o) {
        Deal d = new Deal();
        d.id = o.optString("id");
        d.title = o.optString("title");
        d.store = o.optString("store");
        d.category = o.optString("category");
        d.image = o.optString("image");
        d.link = o.optString("link");
        d.description = o.optString("description");
        d.mrp = o.optDouble("mrp", 0);
        d.price = o.optDouble("price", 0);
        d.cashbackPercent = Math.max(0, Math.min(50, o.optDouble("cashbackPercent", 0)));
        d.imageData = o.optString("imageData", "");
        d.active = o.optBoolean("active", true);
        d.sample = o.optBoolean("sample", false);
        d.createdAt = o.optLong("createdAt", 0);
        d.fromFirestore = o.optBoolean("fs", false);
        if (Double.isNaN(d.mrp)) d.mrp = 0;
        if (Double.isNaN(d.price)) d.price = 0;
        return d;
    }

    /** Light JSON (no gallery photo) — for intents, favourites and recents. */
    public JSONObject toJson() { return toJson(false); }

    public JSONObject toJson(boolean withImageData) {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id); o.put("title", title); o.put("store", store); o.put("category", category);
            o.put("image", image); o.put("link", link); o.put("description", description);
            o.put("mrp", mrp); o.put("price", price); o.put("cashbackPercent", cashbackPercent);
            o.put("active", active); o.put("createdAt", createdAt);
            if (sample) o.put("sample", true);
            if (fromFirestore) o.put("fs", true);
            if (withImageData && imageData != null && !imageData.isEmpty()) o.put("imageData", imageData);
        } catch (JSONException ignored) { }
        return o;
    }

    /** A deals/{id} Firestore document (already decoded by {@link Fb#decodeDoc}). */
    public static Deal fromDoc(java.util.Map<String, Object> m) {
        Deal d = new Deal();
        d.id = "fs_" + Fb.str(m, "_id");
        d.title = Fb.str(m, "title");
        d.store = Fb.str(m, "store");
        d.category = Fb.str(m, "category");
        d.image = Fb.str(m, "image");
        d.imageData = Fb.str(m, "imageData");
        d.link = Fb.str(m, "link");
        d.description = Fb.str(m, "description");
        d.mrp = Fb.num(m, "mrp");
        d.price = Fb.num(m, "price");
        d.cashbackPercent = Math.max(0, Math.min(50, Fb.num(m, "cashbackPercent")));
        Object a = m.get("active");
        d.active = !(a instanceof Boolean) || (Boolean) a;
        Object s = m.get("sample");
        d.sample = s instanceof Boolean && (Boolean) s;
        d.createdAt = Fb.date(m, "createdAt").getTime();
        d.fromFirestore = true;
        return d;
    }

    /** Firestore document id for a deal that came from Firestore, else null. */
    public String docId() { return fromFirestore && id.startsWith("fs_") ? id.substring(3) : null; }

    /** Accepts either {"deals":[...]} or a bare array. Skips malformed rows. */
    public static List<Deal> parseList(String json) throws JSONException {
        String s = json.trim();
        JSONArray arr = s.startsWith("[") ? new JSONArray(s) : new JSONObject(s).getJSONArray("deals");
        List<Deal> out = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            Deal d = fromJson(o);
            if (d.id.isEmpty() || d.title.isEmpty() || !d.active) continue;
            out.add(d);
        }
        sortByStore(out);
        return out;
    }

    /** Stable sort by store order (Meesho first); deals keep their JSON order within a store. */
    public static void sortByStore(List<Deal> l) {
        java.util.Collections.sort(l, new java.util.Comparator<Deal>() {
            public int compare(Deal a, Deal b) { return Cats.storeRank(a.store) - Cats.storeRank(b.store); }
        });
    }

    public static String rupees(double v) {
        long r = Math.round(v);
        // Indian grouping: 1,23,456
        String n = Long.toString(Math.abs(r));
        StringBuilder sb = new StringBuilder();
        int len = n.length();
        if (len <= 3) sb.append(n);
        else {
            String head = n.substring(0, len - 3), tail = n.substring(len - 3);
            StringBuilder h = new StringBuilder();
            for (int i = head.length(); i > 0; i -= 2) {
                int st = Math.max(0, i - 2);
                h.insert(0, head.substring(st, i));
                if (st > 0) h.insert(0, ",");
            }
            sb.append(h).append(",").append(tail);
        }
        return (r < 0 ? "-₹" : "₹") + sb;
    }

    public static String rupeesExact(double v) {
        if (Math.abs(v - Math.round(v)) < 0.005) return rupees(v);
        return "₹" + String.format(Locale.US, "%,.2f", v);
    }
}
