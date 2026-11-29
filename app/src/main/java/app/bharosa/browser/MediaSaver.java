package app.bharosa.browser;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.Icon;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Base64;
import android.util.Log;
import android.webkit.CookieManager;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Saves videos that DownloadManager can't: blob: videos streamed from the page through the JavaScript bridge,
 * and HLS (.m3u8) streams downloaded segment by segment (optionally AES-128 decrypted). Files go to the public
 * Downloads folder (MediaStore on Android 10+, the Downloads directory on Android 7-9) and are listed in Db.downloads
 * with dm_id = -1.
 */
public final class MediaSaver {
    private MediaSaver() { }

    static final String TAG = "RangSaver";
    public static final int RUNNING = 0, DONE = 1, FAILED = 2, CANCELLED = 3;
    static final String CHANNEL = "rang_downloads";
    static final String EXTRA_ID = "job_id";

    /** One running blob / HLS save. */
    public static final class Job {
        public final long id;
        public final String title;
        public final String url;
        public volatile boolean cancel;
        public volatile long bytes, total;
        public volatile int seg, segs;
        volatile String mime;
        File tmp;
        OutputStream out;
        long lastNote, lastDb;

        Job(long id, String title, String url) { this.id = id; this.title = title; this.url = url; }

        /** 0..100, or -1 when unknown. */
        public int percent() {
            if (segs > 0) return (int) Math.min(100, seg * 100L / segs);
            if (total > 0) return (int) Math.min(100, bytes * 100L / total);
            return -1;
        }
    }

    /** Thrown with a message that is shown to the user as is. */
    static final class UserError extends IOException {
        UserError(String m) { super(m); }
    }

    private static final ConcurrentHashMap<Long, Job> JOBS = new ConcurrentHashMap<>();

    public static Job job(long id) { return JOBS.get(id); }

    public static void cancel(long id) {
        Job j = JOBS.get(id);
        if (j != null) j.cancel = true;
    }

    // ------------------------------------------------------------------ job lifecycle

    static Job begin(Context c, String title, String url) throws IOException {
        Context app = c.getApplicationContext();
        long id = Db.get(app).addOwnDownload(title, url);
        Job j = new Job(id, title, url);
        File dir = new File(app.getExternalCacheDir() != null ? app.getExternalCacheDir() : app.getCacheDir(), "dl");
        if (!dir.exists()) dir.mkdirs();
        j.tmp = new File(dir, "job_" + id + ".part");
        j.out = new FileOutputStream(j.tmp);
        JOBS.put(id, j);
        notifyProgress(app, j, true);
        toast(app, L.t("download_started"));
        return j;
    }

    static void progress(Context c, Job j) {
        if (c == null) return;
        long now = System.currentTimeMillis();
        if (now - j.lastNote > 700) { j.lastNote = now; notifyProgress(c, j, false); }
        if (now - j.lastDb > 2000) { j.lastDb = now; Db.get(c).updateOwnDownload(j.id, RUNNING, j.bytes, j.total, null, null, null); }
    }

    /** Moves the finished temp file into Downloads under base name + extension. */
    static void finish(Context c, Job j, String baseName, String ext, String mime) {
        Context app = c.getApplicationContext();
        try {
            closeQuietly(j.out);
            if (j.tmp.length() == 0) throw new UserError(L.t("dl_empty"));
            String name = safeName(baseName) + ext;
            String where = publish(app, j.tmp, name, mime, j.id);
            long size = j.tmp.length();
            j.tmp.delete();
            Db.get(app).updateOwnDownload(j.id, DONE, size, size, where, mime, name);
            JOBS.remove(j.id);
            notifyDone(app, j, name, where, mime);
            toast(app, L.t("dl_saved") + ": " + name);
            Log.i(TAG, "saved " + name + " " + size + " bytes -> " + where);
        } catch (Exception e) {
            fail(app, j, e);
        }
    }

    static void fail(Context c, Job j, Exception e) {
        Context app = c.getApplicationContext();
        closeQuietly(j.out);
        if (j.tmp != null) j.tmp.delete();
        JOBS.remove(j.id);
        if (j.cancel) {
            Db.get(app).updateOwnDownload(j.id, CANCELLED, j.bytes, j.total, null, null, null);
            nm(app).cancel(noteId(j));
            toast(app, L.t("dl_cancelled"));
            return;
        }
        String msg = e instanceof UserError ? e.getMessage() : L.t("dl_failed_net");
        Log.w(TAG, "job " + j.id + " failed", e);
        Db.get(app).updateOwnDownload(j.id, FAILED, j.bytes, j.total, null, null, null);
        notifyFailed(app, j, msg);
        toast(app, msg);
    }

    // ------------------------------------------------------------------ blob: from the page

    /** Bridge: the page has fetched the blob and starts sending it. Returns the job, or null on error. */
    static Job blobStart(Context c, String title, String blobUrl, String type, long size) {
        try {
            Job j = begin(c, title, blobUrl);
            j.mime = type;
            j.total = size;
            return j;
        } catch (Exception e) {
            Log.w(TAG, "blobStart", e);
            return null;
        }
    }

    /** Bridge: one base64 chunk. Returns false to make the page stop sending. */
    static boolean blobChunk(Context c, Job j, String b64) {
        if (j.cancel) { fail(c, j, new IOException("cancelled")); return false; }
        try {
            byte[] b = Base64.decode(b64, Base64.DEFAULT);
            j.out.write(b);
            j.bytes += b.length;
            progress(c, j);
            return true;
        } catch (Exception e) {
            fail(c, j, e instanceof IOException ? (IOException) e : new IOException(e));
            return false;
        }
    }

    static void blobEnd(final Context c, final Job j, final String pageTitle) {
        if (j.cancel) { fail(c, j, new IOException("cancelled")); return; }
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    closeQuietly(j.out);
                    byte[] head = readHead(j.tmp, 16);
                    String[] em = extMime(head, j.mime);
                    finish(c, j, pageTitle, em[0], em[1]);
                } catch (Exception e) {
                    fail(c, j, e);
                }
            }
        }, "rang-blob-save").start();
    }

    // ------------------------------------------------------------------ HLS

    /** HTTP headers to send for requests made on behalf of a page. */
    static Map<String, String> headers(String ua, String referer) {
        HashMap<String, String> h = new HashMap<>();
        if (ua != null && !ua.isEmpty()) h.put("User-Agent", ua);
        if (referer != null && referer.startsWith("http")) {
            h.put("Referer", referer);
            try {
                URI r = new URI(referer);
                h.put("Origin", r.getScheme() + "://" + r.getRawAuthority());
            } catch (Exception ignored) { }
        }
        return h;
    }

    /** Starts saving an HLS stream in a background thread. */
    static void startHls(Context c, final String url, final String title, final Map<String, String> headers, final boolean cookies) {
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                Job j;
                try {
                    j = begin(app, title, url);
                } catch (Exception e) {
                    toast(app, L.t("download_failed"));
                    return;
                }
                try {
                    Hls.Result r = new Hls(headers, cookies, j).download(app, url);
                    finish(app, j, title, r.ext, r.mime);
                } catch (Exception e) {
                    fail(app, j, e);
                }
            }
        }, "rang-hls").start();
    }

    /** Minimal HLS client: master -> best variant -> media playlist -> segments (+ AES-128). */
    static final class Hls {
        static final class Seg {
            String uri;
            long seq;
            Key key;
            long rangeLen = -1, rangeOff = -1;
        }

        static final class Key {
            String uri;
            byte[] iv;
        }

        static final class Result {
            String ext, mime;
        }

        private static final Pattern ATTR = Pattern.compile("([A-Z0-9-]+)=(\"[^\"]*\"|[^,]*)");

        final Map<String, String> headers;
        final boolean cookies;
        final Job job;
        final HashMap<String, byte[]> keys = new HashMap<>();

        Hls(Map<String, String> headers, boolean cookies, Job job) { this.headers = headers; this.cookies = cookies; this.job = job; }

        static Map<String, String> attrs(String s) {
            HashMap<String, String> m = new HashMap<>();
            Matcher x = ATTR.matcher(s);
            while (x.find()) {
                String v = x.group(2);
                if (v.length() >= 2 && v.startsWith("\"") && v.endsWith("\"")) v = v.substring(1, v.length() - 1);
                m.put(x.group(1), v);
            }
            return m;
        }

        static String resolve(String base, String rel) {
            try { return new URL(new URL(base), rel.trim()).toString(); } catch (Exception e) { return rel.trim(); }
        }

        static byte[] ivFromHex(String hex) {
            String h = hex.trim();
            if (h.startsWith("0x") || h.startsWith("0X")) h = h.substring(2);
            while (h.length() < 32) h = "0" + h;
            if (h.length() > 32) h = h.substring(h.length() - 32);
            byte[] b = new byte[16];
            for (int i = 0; i < 16; i++) b[i] = (byte) Integer.parseInt(h.substring(i * 2, i * 2 + 2), 16);
            return b;
        }

        static byte[] ivFromSeq(long seq) {
            byte[] b = new byte[16];
            for (int i = 15; i >= 8; i--) { b[i] = (byte) (seq & 0xff); seq >>= 8; }
            return b;
        }

        /** Picks the highest-BANDWIDTH variant of a master playlist, or null if this is a media playlist. */
        static String bestVariant(String base, String text) {
            String[] lines = text.split("\\r?\\n");
            long best = -1;
            String bestUri = null;
            for (int i = 0; i < lines.length; i++) {
                String l = lines[i].trim();
                if (!l.startsWith("#EXT-X-STREAM-INF:")) continue;
                Map<String, String> a = attrs(l.substring(18));
                long bw = 0;
                try { bw = Long.parseLong(a.containsKey("BANDWIDTH") ? a.get("BANDWIDTH") : "0"); } catch (Exception ignored) { }
                for (int k = i + 1; k < lines.length; k++) {
                    String u = lines[k].trim();
                    if (u.isEmpty() || u.startsWith("#")) continue;
                    if (bw > best) { best = bw; bestUri = resolve(base, u); }
                    break;
                }
            }
            return bestUri;
        }

        /** Parses a media playlist. init[0] receives the EXT-X-MAP segment, if any. */
        static List<Seg> parse(String base, String text, Seg[] init) throws UserError {
            ArrayList<Seg> out = new ArrayList<>();
            String[] lines = text.split("\\r?\\n");
            long seq = 0;
            Key key = null;
            long pendLen = -1, pendOff = -1;
            HashMap<String, Long> lastEnd = new HashMap<>();
            for (String raw : lines) {
                String l = raw.trim();
                if (l.isEmpty()) continue;
                if (l.startsWith("#EXT-X-MEDIA-SEQUENCE:")) {
                    try { seq = Long.parseLong(l.substring(22).trim()); } catch (Exception ignored) { }
                } else if (l.startsWith("#EXT-X-KEY:")) {
                    Map<String, String> a = attrs(l.substring(11));
                    String m = a.get("METHOD");
                    String fmt = a.get("KEYFORMAT");
                    if (m == null || "NONE".equals(m)) key = null;
                    else if ("AES-128".equals(m) && (fmt == null || "identity".equals(fmt)) && a.get("URI") != null) {
                        key = new Key();
                        key.uri = resolve(base, a.get("URI"));
                        key.iv = a.get("IV") != null ? ivFromHex(a.get("IV")) : null;
                    } else {
                        throw new UserError(L.t("dl_encrypted"));
                    }
                } else if (l.startsWith("#EXT-X-SESSION-KEY:")) {
                    Map<String, String> a = attrs(l.substring(19));
                    if (a.get("METHOD") != null && !"NONE".equals(a.get("METHOD")) && !"AES-128".equals(a.get("METHOD")))
                        throw new UserError(L.t("dl_encrypted"));
                } else if (l.startsWith("#EXT-X-MAP:")) {
                    Map<String, String> a = attrs(l.substring(11));
                    if (a.get("URI") != null && init != null && init[0] == null) {
                        Seg s = new Seg();
                        s.uri = resolve(base, a.get("URI"));
                        s.key = key;
                        s.seq = seq;
                        String br = a.get("BYTERANGE");
                        if (br != null) {
                            String[] p = br.split("@");
                            s.rangeLen = Long.parseLong(p[0].trim());
                            s.rangeOff = p.length > 1 ? Long.parseLong(p[1].trim()) : 0;
                        }
                        init[0] = s;
                    }
                } else if (l.startsWith("#EXT-X-BYTERANGE:")) {
                    String[] p = l.substring(17).split("@");
                    pendLen = Long.parseLong(p[0].trim());
                    pendOff = p.length > 1 ? Long.parseLong(p[1].trim()) : -1;
                } else if (l.startsWith("#")) {
                    // other tags: EXTINF, DISCONTINUITY, ENDLIST, PROGRAM-DATE-TIME ... nothing to do
                } else {
                    Seg s = new Seg();
                    s.uri = resolve(base, l);
                    s.seq = seq++;
                    s.key = key;
                    if (pendLen >= 0) {
                        Long prev = lastEnd.get(s.uri);
                        s.rangeLen = pendLen;
                        s.rangeOff = pendOff >= 0 ? pendOff : (prev == null ? 0 : prev);
                        lastEnd.put(s.uri, s.rangeOff + s.rangeLen);
                        pendLen = -1;
                        pendOff = -1;
                    }
                    out.add(s);
                }
            }
            return out;
        }

        Result download(Context c, String url) throws IOException {
            String text = new String(get(url, -1, -1), "UTF-8");
            if (!text.trim().startsWith("#EXTM3U")) throw new UserError(L.t("dl_not_playlist"));
            String mediaUrl = url;
            String variant = bestVariant(url, text);
            if (variant != null) {
                mediaUrl = variant;
                text = new String(get(mediaUrl, -1, -1), "UTF-8");
                if (!text.trim().startsWith("#EXTM3U")) throw new UserError(L.t("dl_not_playlist"));
            }
            Seg[] init = new Seg[1];
            List<Seg> segs = parse(mediaUrl, text, init);
            if (segs.isEmpty()) throw new UserError(L.t("dl_not_playlist"));
            job.segs = segs.size() + (init[0] != null ? 1 : 0);
            job.seg = 0;
            byte[] head = null;
            if (init[0] != null) {
                byte[] b = fetchSeg(init[0], init[0].seq);
                job.out.write(b);
                job.bytes += b.length;
                job.seg++;
                head = b;
            }
            for (Seg s : segs) {
                if (job.cancel) throw new IOException("cancelled");
                byte[] b = fetchSeg(s, s.seq);
                if (head == null) head = b;
                job.out.write(b);
                job.bytes += b.length;
                job.seg++;
                progress(c, job);
            }
            job.out.flush();
            Result r = new Result();
            if (init[0] != null) { r.ext = ".mp4"; r.mime = "video/mp4"; }
            else {
                String[] em = extMime(head, null);
                if (".bin".equals(em[0])) { em[0] = ".ts"; em[1] = "video/mp2t"; }
                r.ext = em[0];
                r.mime = em[1];
            }
            return r;
        }

        byte[] fetchSeg(Seg s, long seq) throws IOException {
            IOException last = null;
            for (int attempt = 0; attempt < 3; attempt++) {
                if (job.cancel) throw new IOException("cancelled");
                try {
                    byte[] b = get(s.uri, s.rangeOff, s.rangeLen);
                    if (s.key != null) b = decrypt(b, s.key, seq);
                    return b;
                } catch (UserError e) {
                    throw e;
                } catch (IOException e) {
                    last = e;
                    try { Thread.sleep(800L * (attempt + 1)); } catch (InterruptedException ignored) { }
                }
            }
            throw last;
        }

        byte[] decrypt(byte[] data, Key k, long seq) throws IOException {
            byte[] key = keys.get(k.uri);
            if (key == null) {
                key = get(k.uri, -1, -1);
                if (key.length != 16) throw new UserError(L.t("dl_encrypted"));
                keys.put(k.uri, key);
            }
            try {
                Cipher ci = Cipher.getInstance("AES/CBC/PKCS5Padding");
                ci.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(k.iv != null ? k.iv : ivFromSeq(seq)));
                return ci.doFinal(data);
            } catch (Exception e) {
                throw new UserError(L.t("dl_decrypt_failed"));
            }
        }

        byte[] get(String url, long off, long len) throws IOException {
            String u = url;
            for (int redirects = 0; redirects < 6; redirects++) {
                HttpURLConnection con = (HttpURLConnection) new URL(u).openConnection();
                con.setInstanceFollowRedirects(false);
                con.setConnectTimeout(20000);
                con.setReadTimeout(30000);
                for (Map.Entry<String, String> e : headers.entrySet()) con.setRequestProperty(e.getKey(), e.getValue());
                if (cookies) {
                    try {
                        String ck = CookieManager.getInstance().getCookie(u);
                        if (ck != null && !ck.isEmpty()) con.setRequestProperty("Cookie", ck);
                    } catch (Exception ignored) { }
                }
                if (off >= 0 && len > 0) con.setRequestProperty("Range", "bytes=" + off + "-" + (off + len - 1));
                int code = con.getResponseCode();
                if (code >= 300 && code < 400 && con.getHeaderField("Location") != null) {
                    u = resolve(u, con.getHeaderField("Location"));
                    con.disconnect();
                    continue;
                }
                if (code == 401 || code == 403) { con.disconnect(); throw new UserError(L.t("dl_forbidden")); }
                if (code < 200 || code >= 300) { con.disconnect(); throw new IOException("HTTP " + code); }
                InputStream in = con.getInputStream();
                try {
                    ByteArrayOutputStream bo = new ByteArrayOutputStream(code == 206 && len > 0 ? (int) Math.min(len, 1 << 24) : 65536);
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        if (job.cancel) throw new IOException("cancelled");
                        bo.write(buf, 0, n);
                    }
                    byte[] b = bo.toByteArray();
                    // server ignored the Range header: cut the piece out ourselves
                    if (off >= 0 && len > 0 && code == 200 && b.length >= off + len) {
                        byte[] p = new byte[(int) len];
                        System.arraycopy(b, (int) off, p, 0, (int) len);
                        b = p;
                    }
                    return b;
                } finally {
                    closeQuietly(in);
                    con.disconnect();
                }
            }
            throw new IOException("too many redirects");
        }
    }

    // ------------------------------------------------------------------ files

    /** {extension, mime} from the first bytes, falling back to the given mime type. */
    static String[] extMime(byte[] h, String mime) {
        if (h != null && h.length >= 12) {
            if ((h[4] == 'f' && h[5] == 't' && h[6] == 'y' && h[7] == 'p') || (h[4] == 's' && h[5] == 't' && h[6] == 'y' && h[7] == 'p')
                    || (h[4] == 'm' && h[5] == 'o' && h[6] == 'o' && h[7] == 'f')) {
                if (h[8] == 'M' && h[9] == '4' && h[10] == 'A') return new String[]{".m4a", "audio/mp4"};
                if (h[8] == 'q' && h[9] == 't') return new String[]{".mov", "video/quicktime"};
                return new String[]{".mp4", "video/mp4"};
            }
            if ((h[0] & 0xff) == 0x1A && (h[1] & 0xff) == 0x45 && (h[2] & 0xff) == 0xDF && (h[3] & 0xff) == 0xA3)
                return mime != null && mime.startsWith("audio") ? new String[]{".weba", "audio/webm"} : new String[]{".webm", "video/webm"};
            if (h[0] == 'O' && h[1] == 'g' && h[2] == 'g' && h[3] == 'S') return new String[]{".ogg", "audio/ogg"};
            if (h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F') return new String[]{".wav", "audio/wav"};
            if (h[0] == 'I' && h[1] == 'D' && h[2] == '3') return new String[]{".mp3", "audio/mpeg"};
            if ((h[0] & 0xff) == 0x47 && (h.length < 189 || (h[188] & 0xff) == 0x47)) return new String[]{".ts", "video/mp2t"};
            if ((h[0] & 0xff) == 0xFF && ((h[1] & 0xf6) == 0xf0)) return new String[]{".aac", "audio/aac"};
            if ((h[0] & 0xff) == 0xFF && ((h[1] & 0xe0) == 0xe0)) return new String[]{".mp3", "audio/mpeg"};
        }
        if (mime != null) {
            String m = mime.toLowerCase(Locale.ROOT);
            int semi = m.indexOf(';');
            if (semi > 0) m = m.substring(0, semi).trim();
            if (m.equals("video/mp4")) return new String[]{".mp4", m};
            if (m.equals("video/webm")) return new String[]{".webm", m};
            if (m.equals("video/quicktime")) return new String[]{".mov", m};
            if (m.equals("audio/mpeg")) return new String[]{".mp3", m};
            if (m.equals("audio/mp4")) return new String[]{".m4a", m};
            if (m.equals("video/mp2t")) return new String[]{".ts", m};
            if (m.startsWith("video/")) return new String[]{".mp4", "video/mp4"};
            if (m.startsWith("audio/")) return new String[]{".m4a", m};
        }
        return new String[]{".bin", "application/octet-stream"};
    }

    static byte[] readHead(File f, int n) {
        // 189 bytes so the MPEG-TS check can see the second sync byte
        int want = Math.max(n, 189);
        byte[] b = new byte[want];
        FileInputStream in = null;
        try {
            in = new FileInputStream(f);
            int got = 0, r;
            while (got < want && (r = in.read(b, got, want - got)) > 0) got += r;
            if (got < want) { byte[] c = new byte[got]; System.arraycopy(b, 0, c, 0, got); return c; }
            return b;
        } catch (IOException e) {
            return new byte[0];
        } finally {
            closeQuietly(in);
        }
    }

    static String safeName(String base) {
        String s = base == null ? "" : base.replaceAll("[\\\\/:*?\"<>|\\n\\r\\t]+", " ").replaceAll("\\s+", " ").trim();
        if (s.length() > 60) s = s.substring(0, 60).trim();
        if (s.isEmpty()) s = "video_" + new java.text.SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(new java.util.Date());
        return s;
    }

    /** Copies the file into public Downloads. Returns a content:// uri (Android 10+) or the file path. */
    static String publish(Context c, File tmp, String name, String mime, final long jobId) throws IOException {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentResolver cr = c.getContentResolver();
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/");
            v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri u = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (u == null) throw new IOException("MediaStore insert failed");
            OutputStream o = null;
            InputStream in = null;
            try {
                o = cr.openOutputStream(u);
                if (o == null) throw new IOException("no output stream");
                in = new FileInputStream(tmp);
                copy(in, o);
            } catch (IOException e) {
                closeQuietly(o);
                o = null;
                try { cr.delete(u, null, null); } catch (Exception ignored) { }
                throw e;
            } finally {
                closeQuietly(in);
                closeQuietly(o);
            }
            v.clear();
            v.put(MediaStore.MediaColumns.IS_PENDING, 0);
            cr.update(u, v, null, null);
            return u.toString();
        }
        File dir;
        if (c.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED)
            dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        else dir = c.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (dir == null) throw new IOException("no storage");
        if (!dir.exists()) dir.mkdirs();
        File f = new File(dir, name);
        int dot = name.lastIndexOf('.');
        String b = dot > 0 ? name.substring(0, dot) : name, e = dot > 0 ? name.substring(dot) : "";
        for (int i = 1; f.exists(); i++) f = new File(dir, b + " (" + i + ")" + e);
        if (!tmp.renameTo(f)) {
            InputStream in = new FileInputStream(tmp);
            OutputStream o = new FileOutputStream(f);
            try { copy(in, o); } finally { closeQuietly(in); closeQuietly(o); }
        }
        final Context app = c.getApplicationContext();
        MediaScannerConnection.scanFile(app, new String[]{f.getAbsolutePath()}, new String[]{mime}, new MediaScannerConnection.OnScanCompletedListener() {
            @Override public void onScanCompleted(String path, Uri uri) {
                if (uri != null) Db.get(app).updateOwnDownload(jobId, DONE, -1, -1, uri.toString(), null, null);
            }
        });
        return f.getAbsolutePath();
    }

    static void copy(InputStream in, OutputStream o) throws IOException {
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
        o.flush();
    }

    static void closeQuietly(java.io.Closeable c) {
        if (c == null) return;
        try { c.close(); } catch (Exception ignored) { }
    }

    /** A uri that other apps can open for a saved file, or null. */
    public static Uri openUri(String where) {
        if (where == null || where.isEmpty()) return null;
        if (where.startsWith("content://")) return Uri.parse(where);
        return null; // plain file path on Android 7-9 before the media scan finished
    }

    // ------------------------------------------------------------------ notifications

    static NotificationManager nm(Context c) { return (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE); }

    static int noteId(Job j) { return 5000 + (int) (j.id % 100000); }

    @SuppressWarnings("deprecation")
    static Notification.Builder builder(Context c) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager m = nm(c);
            if (m.getNotificationChannel(CHANNEL) == null) {
                NotificationChannel ch = new NotificationChannel(CHANNEL, L.t("downloads"), NotificationManager.IMPORTANCE_LOW);
                m.createNotificationChannel(ch);
            }
            return new Notification.Builder(c, CHANNEL);
        }
        return new Notification.Builder(c);
    }

    static PendingIntent openLibrary(Context c) {
        Intent i = new Intent(c, LibraryActivity.class).putExtra(LibraryActivity.EXTRA_MODE, LibraryActivity.MODE_DOWNLOADS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(c, 7, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void notifyProgress(Context c, Job j, boolean first) {
        try {
            int p = j.percent();
            String sub = j.segs > 0 ? String.format(Locale.ROOT, L.t("dl_parts"), j.seg, j.segs) : android.text.format.Formatter.formatShortFileSize(c, j.bytes);
            Intent ci = new Intent(c, DlCancelReceiver.class).putExtra(EXTRA_ID, j.id);
            PendingIntent cp = PendingIntent.getBroadcast(c, (int) j.id, ci, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification.Builder b = builder(c)
                    .setSmallIcon(android.R.drawable.stat_sys_download)
                    .setContentTitle(j.title == null || j.title.isEmpty() ? L.t("dl_video") : j.title)
                    .setContentText(L.t("running") + " · " + sub + (p >= 0 ? " · " + p + "%" : ""))
                    .setProgress(100, Math.max(p, 0), p < 0)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setContentIntent(openLibrary(c))
                    .addAction(new Notification.Action.Builder(Icon.createWithResource(c, R.drawable.ic_close), L.t("cancel"), cp).build());
            nm(c).notify(noteId(j), b.build());
        } catch (Exception e) {
            Log.w(TAG, "notify", e);
        }
    }

    static void notifyDone(Context c, Job j, String name, String where, String mime) {
        try {
            PendingIntent pi = openLibrary(c);
            Uri u = openUri(where);
            if (u != null) {
                Intent v = new Intent(Intent.ACTION_VIEW).setDataAndType(u, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                pi = PendingIntent.getActivity(c, (int) j.id, v, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            }
            nm(c).notify(noteId(j), builder(c).setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle(name).setContentText(L.t("dl_saved_downloads")).setAutoCancel(true).setContentIntent(pi).build());
        } catch (Exception e) {
            Log.w(TAG, "notify", e);
        }
    }

    static void notifyFailed(Context c, Job j, String msg) {
        try {
            nm(c).notify(noteId(j), builder(c).setSmallIcon(android.R.drawable.stat_notify_error)
                    .setContentTitle(j.title == null || j.title.isEmpty() ? L.t("dl_video") : j.title)
                    .setContentText(msg).setStyle(new Notification.BigTextStyle().bigText(msg))
                    .setAutoCancel(true).setContentIntent(openLibrary(c)).build());
        } catch (Exception e) {
            Log.w(TAG, "notify", e);
        }
    }

    static void toast(final Context c, final String s) {
        new Handler(Looper.getMainLooper()).post(new Runnable() { @Override public void run() { Toast.makeText(c, s, Toast.LENGTH_LONG).show(); } });
    }
}
