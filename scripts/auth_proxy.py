#!/usr/bin/env python3
"""Tiny local reverse proxy that adds HTTP Basic credentials to every request.

Used only to take README screenshots of password-protected UIs (Jenkins, Grafana, SonarQube) with a
headless browser, which will not send credentials embedded in a URL.

    auth_proxy.py <listen-port> <target-base-url> <user> <password-env-var>

The password is read from an environment variable so it never appears in the process list.
It listens on 127.0.0.1 only.
"""
import base64
import http.server
import os
import sys
import urllib.error
import urllib.request

PORT = int(sys.argv[1])
TARGET = sys.argv[2].rstrip("/")
USER = sys.argv[3]
PASSWORD = os.environ[sys.argv[4]]
TOKEN = base64.b64encode(f"{USER}:{PASSWORD}".encode()).decode()

FORWARD = ("Accept", "Accept-Language", "Cookie", "X-Requested-With", "Content-Type")
DROP = {"transfer-encoding", "connection", "content-length", "content-security-policy", "x-frame-options"}


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):  # hand redirects to the browser so it stays on the proxy
        return None


OPENER = urllib.request.build_opener(NoRedirect)


class Handler(http.server.BaseHTTPRequestHandler):
    def _proxy(self):
        headers = {k: self.headers[k] for k in FORWARD if self.headers.get(k)}
        headers["Authorization"] = f"Basic {TOKEN}"
        # Grafana panels fetch their data with POST /api/ds/query, so request bodies must be forwarded.
        length = int(self.headers.get("Content-Length") or 0)
        data = self.rfile.read(length) if length else None
        request = urllib.request.Request(TARGET + self.path, data=data, headers=headers, method=self.command)
        try:
            response = OPENER.open(request, timeout=60)
            status, items, body = response.status, response.getheaders(), response.read()
        except urllib.error.HTTPError as error:
            status, items, body = error.code, list(error.headers.items()), error.read()
        except Exception as error:  # noqa: BLE001 - report any upstream failure to the browser
            status, items, body = 502, [], str(error).encode()

        self.send_response(status)
        for key, value in items:
            if key.lower() in DROP:
                continue
            if key.lower() == "location":
                value = value.replace(TARGET, "")
            self.send_header(key, value)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    do_GET = do_HEAD = do_POST = _proxy

    def log_message(self, *args):
        pass


http.server.ThreadingHTTPServer(("127.0.0.1", PORT), Handler).serve_forever()
