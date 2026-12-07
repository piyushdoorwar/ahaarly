"""Synthetic Open Food Facts and Google JWKS responses used by the deployment smoke test."""
import json
from collections import Counter
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlsplit

hits = Counter()
JWKS_FILE = Path("/jwks.json")


class Provider(BaseHTTPRequestHandler):
    def do_GET(self):
        path = urlsplit(self.path).path
        if path == "/oauth2/v3/certs" and JWKS_FILE.exists():
            payload = JWKS_FILE.read_bytes()
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(payload)))
            self.end_headers()
            self.wfile.write(payload)
            return

        barcode = path.split("/")[-1]
        hits[barcode] += 1
        if barcode != "1234567890128":
            self.send_error(404)
            return
        if hits[barcode] > 1:
            self.send_error(503)
            return

        payload = json.dumps({"product": {
            "product_name": "Test rice crackers",
            "brands": "Example",
            "ingredients_text": "Rice, salt",
            "nutrition_data_per": "100g",
            "nutriments": {"energy-kcal_100g": 301, "salt_100g": 0.5},
        }}).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(payload)))
        self.end_headers()
        self.wfile.write(payload)


ThreadingHTTPServer(("0.0.0.0", 8080), Provider).serve_forever()
