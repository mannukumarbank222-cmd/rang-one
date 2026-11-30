package app.bachatmela.deals;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a product page and pulls out the name, photo, price and MRP. Pure Java (java.net + regex only) so it runs
 * and is tested on a plain JVM. Sources, best first: og:/product: meta tags, twitter: meta tags, JSON-LD Product,
 * then store-specific patterns (Amazon productTitle / data-old-hires / a-price-whole / M.R.P.; Flipkart's
 * "₹<!-- -->4,490" text). Short links (amzn.in, fkrt.it, myntr.it …) are followed hop by hop.
 */
public final class Extractor {

    public static final String UA = "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36";

    public static final class Result {
        public String url = "", finalUrl = "", store = "", title = "", image = "";
        public double price, mrp;
        /** The store refused the request (bot wall, 403, captcha) — the owner fills the fields by hand. */
        public boolean blocked;
        public int http;
        public String error = "";

        public boolean hasAnything() { return !title.isEmpty() || !image.isEmpty() || price > 0; }

        @Override public String toString() {
            return "store=" + store + " title=" + title + " image=" + image + " price=" + price + " mrp=" + mrp
                    + " blocked=" + blocked + " http=" + http + " final=" + finalUrl;
        }
    }

    // ------------------------------------------------------------------ text helpers

    private static final Pattern URL_IN_TEXT = Pattern.compile("https?://[^\\s<>\"'()\\[\\]{}]+", Pattern.CASE_INSENSITIVE);

    /** First http(s) link in shared text ("Check out this product on Meesho! https://… "), trailing punctuation cut. */
    public static String firstUrl(String text) {
        if (text == null) return null;
        Matcher m = URL_IN_TEXT.matcher(text);
        if (!m.find()) return null;
        String u = m.group();
        while (!u.isEmpty() && ".,;:!?…".indexOf(u.charAt(u.length() - 1)) >= 0) u = u.substring(0, u.length() - 1);
        return u;
    }

    /** Store name from the link's domain, or "" when it is not one of the five stores. */
    public static String store(String url) {
        String h = host(url);
        if (h.isEmpty()) return "";
        if (is(h, "meesho.com") || is(h, "msho.in") || is(h, "meesho.io") || is(h, "meeshosupply.com")) return "Meesho";
        if (is(h, "amazon.in") || is(h, "amazon.com") || is(h, "amzn.in") || is(h, "amzn.to") || is(h, "amzn.eu") || is(h, "a.co")) return "Amazon";
        if (is(h, "flipkart.com") || is(h, "fkrt.it") || is(h, "fkrt.co") || is(h, "fkrt.cc") || is(h, "fktr.in")) return "Flipkart";
        if (is(h, "myntra.com") || is(h, "myntr.it") || is(h, "myntr.in")) return "Myntra";
        if (is(h, "ajio.com") || is(h, "ajiio.in") || is(h, "ajio.page.link") || is(h, "ajio.co")) return "Ajio";
        return "";
    }

    private static boolean is(String host, String domain) { return host.equals(domain) || host.endsWith("." + domain); }

    public static String host(String url) {
        try { String h = new URL(url).getHost(); return h == null ? "" : h.toLowerCase(Locale.ROOT); }
        catch (Exception e) { return ""; }
    }

    // ------------------------------------------------------------------ fetching

    /** Fetches the page (following short links) and parses it. Never throws; check blocked / error. */
    public static Result fetch(String link) {
        Result r = new Result();
        r.url = link == null ? "" : link.trim();
        r.store = store(r.url);
        String url = r.url;
        try {
            for (int hop = 0; hop < 8; hop++) {
                HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
                con.setInstanceFollowRedirects(false);
                con.setConnectTimeout(10000);
                con.setReadTimeout(15000);
                con.setRequestProperty("User-Agent", UA);
                con.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
                con.setRequestProperty("Accept-Language", "en-IN,en;q=0.9,hi;q=0.8");
                int code = con.getResponseCode();
                r.http = code;
                if (code >= 300 && code < 400) {
                    String loc = con.getHeaderField("Location");
                    con.disconnect();
                    if (loc == null) break;
                    url = new URL(new URL(url), loc).toString();
                    if (r.store.isEmpty()) r.store = store(url);
                    continue;
                }
                r.finalUrl = url;
                if (r.store.isEmpty()) r.store = store(url);
                InputStream in = code < 400 ? con.getInputStream() : con.getErrorStream();
                String html = in == null ? "" : read(in, 3 * 1024 * 1024);
                con.disconnect();
                if (code >= 400) { r.blocked = code == 403 || code == 429 || code == 503 || code == 529; r.error = "HTTP " + code; }
                if (code < 400) {
                    parseInto(r, html, url);
                    // a bot wall served with 200: its <title> ("Access Denied") is not a product
                    if (looksBlocked(html) && r.image.isEmpty() && r.price <= 0) { r.blocked = true; r.title = ""; }
                }
                return r;
            }
            if (r.finalUrl.isEmpty()) r.finalUrl = url;
            r.error = "too many redirects";
        } catch (Exception e) {
            r.error = e.getClass().getSimpleName() + ": " + e.getMessage();
            if (r.finalUrl.isEmpty()) r.finalUrl = url;
        }
        return r;
    }

    static boolean looksBlocked(String html) {
        if (html == null) return false;
        String head = html.length() > 6000 ? html.substring(0, 6000) : html;
        String l = head.toLowerCase(Locale.ROOT);
        return l.contains("access denied") || l.contains("errors.edgesuite.net") || l.contains("captcha")
                || l.contains("are you a human") || l.contains("robot check") || l.contains("site maintenance")
                || l.contains("request blocked") || l.contains("pardon our interruption");
    }

    private static String read(InputStream in, int max) throws java.io.IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[16384];
        int n;
        while ((n = in.read(b)) > 0) { bo.write(b, 0, n); if (bo.size() > max) break; }
        in.close();
        return bo.toString("UTF-8");
    }

    // ------------------------------------------------------------------ parsing

    public static Result parse(String html, String url) {
        Result r = new Result();
        r.url = url == null ? "" : url;
        r.finalUrl = r.url;
        r.store = store(r.url);
        parseInto(r, html, r.url);
        return r;
    }

    static void parseInto(Result r, String html, String url) {
        if (html == null) html = "";
        // 1. og: / product: / twitter: meta tags
        String t = meta(html, "og:title");
        if (t.isEmpty()) t = meta(html, "twitter:title");
        String img = meta(html, "og:image");
        if (img.isEmpty()) img = meta(html, "og:image:secure_url");
        if (img.isEmpty()) img = meta(html, "twitter:image");
        if (img.isEmpty()) img = meta(html, "twitter:image:src");
        double price = num(meta(html, "product:price:amount"));
        if (price <= 0) price = num(meta(html, "og:price:amount"));
        double mrp = 0;

        // 2. JSON-LD
        Matcher ld = Pattern.compile("<script[^>]+application/ld\\+json[^>]*>(.*?)</script>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE).matcher(html);
        while (ld.find()) {
            String j = ld.group(1);
            if (!j.contains("Product") && !j.contains("\"offers\"")) continue;
            if (t.isEmpty()) t = jsonStr(j, "name");
            if (img.isEmpty()) img = jsonImage(j);
            if (price <= 0) price = num(jsonStr(j, "price"));
            if (price <= 0) price = num(jsonStr(j, "lowPrice"));
            if (mrp <= 0) {
                double hp = num(jsonStr(j, "highPrice"));
                if (hp > price) mrp = hp;
            }
        }

        // 3. Amazon
        String h = host(url);
        boolean amazon = "Amazon".equals(r.store) || h.contains("amazon.") || html.contains("id=\"productTitle\"");
        if (amazon) {
            String pt = group(html, "id=\"productTitle\"[^>]*>\\s*([^<]+?)\\s*<");
            if (!pt.isEmpty()) t = pt;   // og:title on Amazon carries "Amazon.in: Buy …" noise
            if (img.isEmpty() || img.contains("amazon-avatar") || img.contains("share-icons")) img = "";
            String hires = group(html, "data-old-hires=\"(https?://[^\"]+)\"");
            // mobile pages: <img id="main-image" data-a-image-name="mainImage" data-a-hires="…">
            if (hires.isEmpty()) hires = group(html, "data-a-image-name=\"mainImage\"[^>]*?data-a-hires=\"(https?://[^\"]+)\"");
            if (hires.isEmpty()) hires = group(html, "data-a-hires=\"(https?://[^\"]+)\"[^>]*?data-a-image-name=\"mainImage\"");
            if (!hires.isEmpty()) img = hires;
            if (img.contains("play-button")) img = "";
            if (img.isEmpty()) {
                int at = html.indexOf("detail_main_image_block");
                if (at < 0) at = html.indexOf("landingImage");
                if (at < 0) at = html.indexOf("imgTagWrapperId");
                if (at >= 0) {
                    String near = html.substring(at, Math.min(html.length(), at + 6000));
                    String s = group(near, "(?:data-old-hires|src)=\"(https?://[^\"]+?\\.(?:jpg|jpeg|png|webp)[^\"]*)\"");
                    if (s.isEmpty()) s = group(near, "&quot;(https?://[^&]+?\\.(?:jpg|jpeg|png))&quot;");
                    if (s.isEmpty()) s = group(near, "\"(https?://m\\.media-amazon\\.com/images/I/[^\"]+)\"");
                    img = s.contains("play-button") ? "" : s;
                }
            }
            int cp = html.indexOf("corePrice");
            if (cp >= 0) {
                String near = html.substring(cp, Math.min(html.length(), cp + 8000));
                double p = num(group(near, "class=\"a-price-whole\">\\s*([0-9,]+)"));
                if (p > 0) price = p;
                double m = num(group(near, "M\\.R\\.P\\.?:?\\s*(?:<[^>]+>\\s*)*(?:₹|&#8377;|Rs\\.?)\\s*([0-9,]+(?:\\.[0-9]+)?)"));
                if (m <= 0) m = num(group(near, "a-text-price[^>]*>\\s*<span class=\"a-offscreen\">\\s*(?:₹|&#8377;)\\s*([0-9,]+(?:\\.[0-9]+)?)"));
                if (m > 0) mrp = m;
            }
            if (price <= 0) price = num(group(html, "class=\"a-price-whole\">\\s*([0-9,]+)"));
            if (mrp <= 0) mrp = num(group(html, "M\\.R\\.P\\.?:?\\s*(?:<[^>]+>\\s*)*(?:₹|&#8377;|Rs\\.?)\\s*([0-9,]+(?:\\.[0-9]+)?)"));
        }

        // 4. Flipkart: "₹<!-- -->4,490" — first is the selling price, a larger one after it is the MRP
        if ("Flipkart".equals(r.store) || h.contains("flipkart") || html.contains("₹<!-- -->")) {
            Matcher fm = Pattern.compile("₹(?:<!-- -->)\\s*([0-9][0-9,]*)").matcher(html);
            double first = 0, second = 0;
            int found = 0;
            while (fm.find() && found < 6) {
                double v = num(fm.group(1));
                if (v <= 0) continue;
                found++;
                if (first == 0) first = v;
                else if (v > first) { second = v; break; }
            }
            if (price <= 0 && first > 0) price = first;
            if (mrp <= 0 && second > price) mrp = second;
        }

        // 5. generic MRP text, and <title> as a last resort
        if (mrp <= 0) {
            double m = num(group(html, "(?:MRP|M\\.R\\.P\\.)\\s*:?\\s*(?:<[^>]+>\\s*)*(?:₹|&#8377;|Rs\\.?)\\s*(?:<!-- -->)?\\s*([0-9][0-9,]*(?:\\.[0-9]+)?)"));
            if (m > price) mrp = m;
        }
        if (t.isEmpty()) t = group(html, "<title[^>]*>([^<]+)</title>");

        r.title = cleanTitle(decode(t));
        r.image = decode(img).trim();
        if (r.image.startsWith("//")) r.image = "https:" + r.image;
        r.price = price;
        r.mrp = mrp > price ? mrp : 0;
    }

    /** Content of &lt;meta property|name="key" content="…"&gt; in either attribute order. */
    static String meta(String html, String key) {
        String k = Pattern.quote(key);
        String v = group(html, "<meta[^>]+(?:property|name|itemprop)=[\"']" + k + "[\"'][^>]*?content=[\"']([^\"']*)[\"']");
        if (v.isEmpty()) v = group(html, "<meta[^>]+content=[\"']([^\"']*)[\"'][^>]*?(?:property|name|itemprop)=[\"']" + k + "[\"']");
        return v.trim();
    }

    static String jsonStr(String json, String key) {
        String v = group(json, "\"" + Pattern.quote(key) + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
        if (v.isEmpty()) v = group(json, "\"" + Pattern.quote(key) + "\"\\s*:\\s*([0-9]+(?:\\.[0-9]+)?)");
        return unescapeJson(v);
    }

    static String jsonImage(String json) {
        String v = group(json, "\"image\"\\s*:\\s*\\[\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
        if (v.isEmpty()) v = group(json, "\"image\"\\s*:\\s*\\{[^}]*?\"url\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
        if (v.isEmpty()) v = group(json, "\"image\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
        return unescapeJson(v);
    }

    static String unescapeJson(String s) {
        if (s.indexOf('\\') < 0) return s;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                if (n == 'u' && i + 4 < s.length()) {
                    try { sb.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16)); i += 4; }
                    catch (NumberFormatException e) { sb.append(n); }
                } else if (n == 'n') sb.append(' ');
                else sb.append(n);
            } else sb.append(c);
        }
        return sb.toString();
    }

    static String group(String s, String regex) {
        Matcher m = Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(s);
        return m.find() ? m.group(1) : "";
    }

    /** "₹1,299.00" / "1299" → 1299. */
    static double num(String s) {
        if (s == null) return 0;
        String d = s.replaceAll("[^0-9.]", "");
        if (d.isEmpty()) return 0;
        int dot = d.indexOf('.');
        if (dot >= 0 && d.indexOf('.', dot + 1) >= 0) d = d.substring(0, d.indexOf('.', dot + 1));
        try { return Double.parseDouble(d); } catch (NumberFormatException e) { return 0; }
    }

    static String decode(String s) {
        if (s == null) return "";
        String o = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&#x27;", "'")
                .replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
                .replace("&#8377;", "₹");
        Matcher m = Pattern.compile("&#(\\d+);").matcher(o);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String rep;
            try { rep = String.valueOf((char) Integer.parseInt(m.group(1))); } catch (Exception e) { rep = m.group(); }
            m.appendReplacement(sb, Matcher.quoteReplacement(rep));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /** Drops store suffixes like " : Amazon.in: Electronics" or "| Buy … Online at Best Price". */
    static String cleanTitle(String t) {
        String s = t.replaceAll("\\s+", " ").trim();
        s = s.replaceFirst("(?i)^Amazon\\.in\\s*:\\s*", "");
        s = s.replaceFirst("(?i)^Buy\\s+", "");
        s = s.replaceFirst("(?i)\\s*[:|\\-]\\s*Amazon\\.in.*$", "");
        s = s.replaceFirst("(?i)\\s*\\|\\s*(Flipkart|Myntra|AJIO|Meesho).*$", "");
        s = s.replaceFirst("(?i)\\s+(Online at|at Best Price|Online in India).*$", "");
        s = s.replaceFirst("(?i)\\s*-\\s*Buy .*$", "");
        return s.trim();
    }

    /** Rough category from the product name (owner can change it in the form). */
    public static String guessCategory(String title) {
        String t = title == null ? "" : title.toLowerCase(Locale.ROOT);
        if (t.matches(".*\\b(phone|mobile|earbud|earphone|neckband|headphone|smartwatch|watch|charger|speaker|airdopes|bluetooth|laptop|tablet|tv|power bank|5g)\\b.*")) return "electronics";
        if (t.matches(".*\\b(lipstick|foundation|kajal|cream|serum|shampoo|face wash|perfume|makeup|nail|lip)\\b.*")) return "beauty";
        if (t.matches(".*\\b(cooker|pan|kitchen|container|chopper|bottle|bedsheet|curtain|storage|mixer|kadai|tawa|lamp|mop)\\b.*")) return "home";
        if (t.matches(".*\\b(book|paperback|toy|toys|kids game|puzzle|blocks|novel)\\b.*")) return "books_toys";
        return "fashion";
    }

    private Extractor() { }
}
