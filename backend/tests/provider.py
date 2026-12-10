"""Synthetic Google JWKS response used by the deployment smoke test."""

from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlsplit

JWKS_FILE = Path("/jwks.json")


class Provider(BaseHTTPRequestHandler):
    def do_GET(self):
        if urlsplit(self.path).path != "/oauth2/v3/certs" or not JWKS_FILE.exists():
            self.send_error(404)
            return
        payload = JWKS_FILE.read_bytes()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(payload)))
        self.end_headers()
        self.wfile.write(payload)


ThreadingHTTPServer(("0.0.0.0", 8080), Provider).serve_forever()
