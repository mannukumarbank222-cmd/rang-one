#!/usr/bin/env python3
"""Test web server for ci/dltest.sh: serves ci/www with HTTP Range support.
HLS segments are slowed down a little (SEG_DELAY seconds) so the progress notification can be photographed."""
import os, re, sys, time
from http.server import ThreadingHTTPServer, SimpleHTTPRequestHandler

SEG_DELAY = float(os.environ.get("SEG_DELAY", "0.35"))
TYPES = {".m3u8": "application/vnd.apple.mpegurl", ".ts": "video/mp2t", ".m4s": "video/iso.segment",
         ".mp4": "video/mp4", ".key": "application/octet-stream", ".bin": "application/octet-stream"}

class H(SimpleHTTPRequestHandler):
    def log_message(self, fmt, *a):
        sys.stderr.write("%s %s\n" % (self.headers.get("Range", "-"), fmt % a))

    def guess_type(self, path):
        ext = os.path.splitext(path)[1].lower()
        return TYPES.get(ext) or super().guess_type(path)

    def end_headers(self):
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("Cache-Control", "no-store")
        super().end_headers()

    def do_GET(self):
        # like a web app's API: an mp4 behind a URL with no file extension
        if self.path.startswith("/api/video"):
            self.path = "/media/clip.mp4"
        path = self.translate_path(self.path)
        if os.path.isfile(path) and re.search(r"\.(ts|m4s)$", path) and "/hls_" in path:
            time.sleep(SEG_DELAY)
        rng = self.headers.get("Range")
        m = re.match(r"bytes=(\d*)-(\d*)$", rng or "")
        if not m or not os.path.isfile(path):
            return super().do_GET()
        size = os.path.getsize(path)
        start = int(m.group(1)) if m.group(1) else max(0, size - int(m.group(2)))
        end = int(m.group(2)) if m.group(1) and m.group(2) else size - 1
        end = min(end, size - 1)
        if start > end:
            self.send_response(416); self.send_header("Content-Range", "bytes */%d" % size); self.end_headers(); return
        self.send_response(206)
        self.send_header("Content-Type", self.guess_type(path))
        self.send_header("Content-Range", "bytes %d-%d/%d" % (start, end, size))
        self.send_header("Content-Length", str(end - start + 1))
        self.end_headers()
        with open(path, "rb") as f:
            f.seek(start)
            left = end - start + 1
            while left > 0:
                b = f.read(min(65536, left))
                if not b: break
                self.wfile.write(b); left -= len(b)

if __name__ == "__main__":
    os.chdir(os.path.join(os.path.dirname(os.path.abspath(__file__)), "www"))
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 8000
    ThreadingHTTPServer(("0.0.0.0", port), H).serve_forever()
