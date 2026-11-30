package app.bachatmela.deals;

/** Plain-JVM check of Extractor against the local fixture server (ci/extractor/server.py). Exit 1 on failure. */
public class ExtractorCheck {
    static int fails = 0;
    static void eq(String what, Object got, Object want) {
        boolean ok = want instanceof Double ? Math.abs(((Number) got).doubleValue() - (Double) want) < 0.001 : String.valueOf(got).equals(String.valueOf(want));
        System.out.println((ok ? "PASS " : "FAIL ") + what + " -> " + got + (ok ? "" : "   (want " + want + ")"));
        if (!ok) fails++;
    }
    public static void main(String[] a) {
        String base = "http://127.0.0.1:" + (a.length > 0 ? a[0] : "8765");
        // shared text and store detection
        eq("firstUrl meesho", Extractor.firstUrl("Check out this product on Meesho! https://www.meesho.com/s/p/abc12?utm_source=s, wow"), "https://www.meesho.com/s/p/abc12?utm_source=s");
        eq("firstUrl none", Extractor.firstUrl("no link here"), null);
        eq("store amzn.in", Extractor.store("https://amzn.in/d/0abc"), "Amazon");
        eq("store fkrt", Extractor.store("https://fkrt.it/xyz"), "Flipkart");
        eq("store dl.flipkart", Extractor.store("https://dl.flipkart.com/s/abc"), "Flipkart");
        eq("store myntra", Extractor.store("https://www.myntra.com/34328394"), "Myntra");
        eq("store ajio", Extractor.store("https://www.ajio.com/p/703043732_black"), "Ajio");
        eq("store meesho", Extractor.store("https://meesho.com/s/p/x"), "Meesho");
        eq("store other", Extractor.store("https://example.com/x"), "");
        // Amazon via a two-hop short link
        Extractor.Result r = Extractor.fetch(base + "/s/amzn");
        System.out.println("  " + r);
        eq("amazon final url", r.finalUrl, base + "/amazon.html");
        eq("amazon title", r.title, "boAt Airdopes 219 Bluetooth Earbuds, 40H Battery");
        eq("amazon image", r.image, "https://m.media-amazon.com/images/I/71FOccCOQmL._SL1500_.jpg");
        eq("amazon price", r.price, 899.0);
        eq("amazon mrp", r.mrp, 3990.0);
        r = Extractor.fetch(base + "/amazon_m.html");
        System.out.println("  " + r);
        eq("amazon mobile title", r.title, "Prestige Nakshatra Duo 3 L Pressure Cooker");
        eq("amazon mobile image (not the video thumb)", r.image, "https://m.media-amazon.com/images/I/51r9ZGmYADL._AC_UF1000,1000_QL80_.jpg");
        eq("amazon mobile price", r.price, 1450.0);
        eq("amazon mobile mrp", r.mrp, 1945.0);
        r = Extractor.fetch(base + "/flipkart.html");
        System.out.println("  " + r);
        eq("flipkart title", r.title, "boAt Airdopes Alpha with 35H Battery, 13mm Drivers");
        eq("flipkart image", r.image, "https://rukminim2.flixcart.com/image/612/612/xif0q/headphone/z/r/n/-original-imahfczvrftznu58.jpeg?q=70");
        eq("flipkart price", r.price, 1199.0);
        eq("flipkart mrp", r.mrp, 3490.0);
        r = Extractor.fetch(base + "/myntra.html");
        System.out.println("  " + r);
        eq("myntra title", r.title, "NOBERO Men Graphic Printed Oversized Pure Cotton T-shirt");
        eq("myntra image (twitter)", r.image, "https://assets.myntassets.com/h_720,q_90,w_540/v1/assets/images/34328394/2025/7/22/4efb9f33.jpg");
        eq("myntra price (json-ld)", r.price, 559.0);
        eq("myntra mrp", r.mrp, 1799.0);
        r = Extractor.fetch(base + "/ajio.html");
        System.out.println("  " + r);
        eq("ajio title", r.title, "BUDA JEANS CO Men Ribbed Regular Fit Polo T-Shirt & More");
        eq("ajio image", r.image, "https://assets-jiocdn.ajio.com/medias/sys_master/root1/20260225/uCpo/699f2b4867bcd75393550308/-473Wx593H-703043732-black-MODEL.jpg");
        eq("ajio price", r.price, 270.0);
        eq("ajio mrp", r.mrp, 999.0);
        r = Extractor.fetch(base + "/meesho");
        System.out.println("  " + r);
        eq("meesho blocked", r.blocked, true);
        eq("meesho no data", r.hasAnything(), false);
        eq("category earbuds", Extractor.guessCategory("boAt Airdopes 219 Bluetooth Earbuds"), "electronics");
        eq("category kurti", Extractor.guessCategory("Women Rayon Kurti"), "fashion");
        System.out.println(fails == 0 ? "ALL PASSED" : fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}
