# Local fixture server for the Extractor JVM test: product pages, a short link that redirects twice, and an
# Akamai-style 403 page.
import http.server, os, sys
os.chdir(os.path.dirname(os.path.abspath(__file__)))
class H(http.server.SimpleHTTPRequestHandler):
    def do_GET(self):
        if self.path == '/s/amzn':
            self.send_response(301); self.send_header('Location', '/hop2'); self.end_headers(); return
        if self.path == '/hop2':
            self.send_response(302); self.send_header('Location', 'http://127.0.0.1:%d/amazon.html' % PORT); self.end_headers(); return
        if self.path == '/meesho':
            b = open('blocked.html', 'rb').read()
            self.send_response(403); self.send_header('Content-Type', 'text/html'); self.send_header('Content-Length', str(len(b))); self.end_headers(); self.wfile.write(b); return
        if not self.headers.get('User-Agent', '').startswith('Mozilla/5.0'):
            self.send_response(400); self.end_headers(); return
        return super().do_GET()
    def log_message(self, *a): pass
PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 8765
http.server.ThreadingHTTPServer(('127.0.0.1', PORT), H).serve_forever()
