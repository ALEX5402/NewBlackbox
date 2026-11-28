#!/usr/bin/env python3
"""Synthetic, credential-free HTTP/WebView fixture. Run then adb reverse tcp:8765 tcp:8765."""
import argparse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlsplit

PAGE = b"""<!doctype html><meta name="viewport" content="width=device-width"><title>AetherBox fixture</title>
<h1>AetherBox WebView fixture</h1><p id="state"></p><a href="/start">Repeat redirect</a>
<script>
const id = localStorage.getItem('instance') || (Date.now() + '-' + Math.random());
localStorage.setItem('instance', id);
const count = Number(localStorage.getItem('loads') || 0) + 1;
localStorage.setItem('loads', count);
if (!document.cookie.includes('aetherbox_fixture=')) {
 document.cookie = 'aetherbox_fixture=' + encodeURIComponent(id) + '; Max-Age=31536000; SameSite=Lax; Path=/';
}
document.getElementById('state').textContent = 'Storage ID: ' + id + '\\nLoad count: ' + count + '\\nCookie: ' + document.cookie;
document.title = 'AetherBox fixture: storage load ' + count;
</script>"""

class Handler(BaseHTTPRequestHandler):
    def log_message(self, fmt, *args):
        # Never print query parameters, request headers, cookies, or response bodies.
        pass

    def do_GET(self):
        path = urlsplit(self.path).path
        if path == '/start':
            self.send_response(302)
            self.send_header('Location', '/page')
            self.send_header('Cache-Control', 'no-store')
            self.end_headers()
            print('GET /start -> 302 /page', flush=True)
        elif path == '/page':
            self.send_response(200)
            self.send_header('Content-Type', 'text/html; charset=utf-8')
            self.send_header('Content-Length', str(len(PAGE)))
            self.send_header('Cache-Control', 'no-store')
            self.end_headers()
            self.wfile.write(PAGE)
            print('GET /page -> 200', flush=True)
        else:
            self.send_error(404)

if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--port', type=int, default=8765)
    args = parser.parse_args()
    print('AetherBox fixture listening on 127.0.0.1:' + str(args.port), flush=True)
    ThreadingHTTPServer(('127.0.0.1', args.port), Handler).serve_forever()
