#!/usr/bin/env python3
"""Stdlib-only QA download server for Etched download-manager testing.

Run: python3 scripts/qa/downloads-server.py  (binds 127.0.0.1:8080)
Phone access: adb reverse tcp:8080 tcp:8080, then http://localhost:8080/...
Endpoints are documented in scripts/qa/README.md and docs/downloads-bugs.md.
"""
import hashlib
import http.server
import socketserver
import time
import urllib.parse

ETAG = '"v1-strong"'
LASTMOD = "Wed, 01 Jan 2025 00:00:00 GMT"
state = {"hits": {}, "etag_counter": 0}


def payload(mb):
    block = (b"etched-qa-" + bytes(range(256))) * 64
    size = mb * 1024 * 1024
    out = bytearray()
    seed = 0
    while len(out) < size:
        out += hashlib.sha256(f"seed-{seed}".encode()).digest() * 1024
        seed += 1
    return bytes(out[:size])


def parse_range(header, total):
    # returns (start, end_inclusive) or None for unsatisfiable
    if not header or not header.startswith("bytes="):
        return None
    spec = header[6:].split(",")[0].strip()
    if spec.startswith("*"):
        return "unsat"
    a, _, b = spec.partition("-")
    try:
        start = int(a) if a else 0
        end = int(b) if b else total - 1
    except ValueError:
        return None
    if a == "" and b:
        start = max(0, total - int(b))
        end = total - 1
    if start >= total or start > end:
        return "unsat"
    return start, min(end, total - 1)


class Handler(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        print(fmt % args, flush=True)

    def log_req(self):
        print(f"{time.strftime('%H:%M:%S')} REQ {self.command} {self.path} Range={self.headers.get('Range')} IfRange={self.headers.get('If-Range')}", flush=True)

    def hit(self, key):
        state["hits"][key] = state["hits"].get(key, 0) + 1
        return state["hits"][key]

    def send_bytes(self, code, body, ctype="application/octet-stream", extra=None):
        try:
            self.send_response(code)
            self.send_header("Content-Type", ctype)
            self.send_header("Content-Length", str(len(body)))
            for k, v in (extra or {}).items():
                self.send_header(k, v)
            self.end_headers()
            if self.command != "HEAD":
                self.wfile.write(body)
        except (BrokenPipeError, ConnectionResetError):
            pass

    def stream_range(self, data, extra_headers=None, throttle_bps=None, drop_after=None,
                     lie_length=False, chunked=False):
        total = len(data)
        rng = self.headers.get("Range")
        if_range = self.headers.get("If-Range")
        etag = (extra_headers or {}).get("ETag", ETAG)
        inm = if_range and if_range != etag and extra_headers is not None and "ETag" in extra_headers
        use_range = rng and self.command == "GET" and not inm
        try:
            if use_range:
                r = parse_range(rng, total)
                if r == "unsat":
                    self.send_response(416)
                    self.send_header("Content-Range", f"bytes */{total}")
                    self.send_header("Content-Length", "0")
                    self.end_headers()
                    return
                if r:
                    start, end = r
                    chunk = data[start:end + 1]
                    self.send_response(206)
                    self.send_header("Content-Range", f"bytes {start}-{end}/{total}")
                    self.send_header("Accept-Ranges", "bytes")
                    self.send_header("ETag", etag)
                    self.send_header("Last-Modified", LASTMOD)
                    if not lie_length:
                        self.send_header("Content-Length", str(len(chunk)))
                    for k, v in (extra_headers or {}).items():
                        if k.lower() in ("etag", "last-modified", "content-length", "accept-ranges", "content-range"):
                            continue
                        self.send_header(k, v)
                    self.end_headers()
                    self.write_throttled(chunk, throttle_bps, drop_after)
                    return
            self.send_response(200)
            self.send_header("ETag", etag)
            self.send_header("Last-Modified", LASTMOD)
            if not chunked and not lie_length:
                self.send_header("Content-Length", str(total))
            if chunked or lie_length:
                self.send_header("Transfer-Encoding", "chunked" if chunked else "identity")
            for k, v in (extra_headers or {}).items():
                if k.lower() in ("etag", "last-modified", "content-length", "transfer-encoding"):
                    continue
                self.send_header(k, v)
            self.end_headers()
            self.write_throttled(data, throttle_bps, drop_after, chunked=chunked)
        except (BrokenPipeError, ConnectionResetError):
            pass

    def write_throttled(self, data, bps, drop_after, chunked=False):
        sent = 0
        limit = drop_after if drop_after is not None else len(data)
        view = data[:limit]
        step = 64 * 1024
        for off in range(0, len(view), step):
            part = view[off:off + step]
            try:
                if chunked:
                    self.wfile.write(f"{len(part):x}\r\n".encode() + part + b"\r\n")
                else:
                    self.wfile.write(part)
                self.wfile.flush()
            except (BrokenPipeError, ConnectionResetError):
                return
            sent += len(part)
            if bps:
                time.sleep(len(part) / float(bps))
        if chunked:
            try:
                self.wfile.write(b"0\r\n\r\n")
            except (BrokenPipeError, ConnectionResetError):
                pass
        if drop_after is not None:
            try:
                self.connection.close()
            except OSError:
                pass

    def do_GET(self):
        self.log_req()
        self.route()

    def do_POST(self):
        self.log_req()
        length = int(self.headers.get("Content-Length") or 0)
        body = self.rfile.read(length) if length else b""
        parsed = urllib.parse.urlparse(self.path)
        if parsed.path == "/post-download":
            self.stream_range(payload(1), {
                "Content-Disposition": 'attachment; filename="post-result.bin"'})
            return
        self.route(body)

    def route(self, post_body=b""):
        parsed = urllib.parse.urlparse(self.path)
        path = parsed.path
        qs = urllib.parse.parse_qs(parsed.query)

        def mb_of(seg, default=1):
            try:
                return max(0, int(seg))
            except ValueError:
                return default

        if path == "/" or path == "/index":
            self.send_bytes(200, INDEX.encode(), "text/html; charset=utf-8")
            return
        parts = [p for p in path.split("/") if p]
        if not parts:
            self.send_bytes(200, INDEX.encode(), "text/html; charset=utf-8")
            return
        kind = parts[0]

        if kind == "file":
            mb = mb_of(parts[1] if len(parts) > 1 else "1")
            self.stream_range(payload(mb), {
                "Content-Disposition": f'attachment; filename="file-{mb}mb.bin"'})
        elif kind == "noranges":
            mb = mb_of(parts[1] if len(parts) > 1 else "1")
            data = payload(mb)
            try:
                self.send_response(200)
                self.send_header("Content-Length", str(len(data)))
                self.send_header("ETag", ETAG)
                self.send_header("Content-Disposition", f'attachment; filename="noranges-{mb}mb.bin"')
                self.end_headers()
                self.wfile.write(data)
            except (BrokenPipeError, ConnectionResetError):
                pass
        elif kind == "unknown":
            mb = mb_of(parts[1] if len(parts) > 1 else "1")
            self.stream_range(payload(mb), {
                "Content-Disposition": f'attachment; filename="unknown-{mb}mb.bin"'}, chunked=True)
        elif kind == "weak":
            mb = mb_of(parts[1] if len(parts) > 1 else "1")
            self.stream_range(payload(mb), {
                "Content-Disposition": f'attachment; filename="weak-{mb}mb.bin"',
                "ETag": 'W/"x"'})
        elif kind == "gzip":
            import gzip as gz
            mb = mb_of(parts[1] if len(parts) > 1 else "1")
            body = gz.compress(payload(mb))
            try:
                self.send_response(200)
                self.send_header("Content-Encoding", "gzip")
                self.send_header("Content-Length", str(len(body)))
                self.send_header("Content-Disposition", f'attachment; filename="gzip-{mb}mb.bin.gz"')
                self.end_headers()
                self.wfile.write(body)
            except (BrokenPipeError, ConnectionResetError):
                pass
        elif kind == "slow":
            mb = mb_of(parts[1] if len(parts) > 1 else "1")
            bps = int(qs.get("bps", ["65536"])[0])
            self.stream_range(payload(mb), {
                "Content-Disposition": f'attachment; filename="slow-{mb}mb.bin"'}, throttle_bps=bps)
        elif kind == "drop":
            mb = mb_of(parts[1] if len(parts) > 1 else "1")
            after = int(qs.get("after", ["100000"])[0])
            lie = qs.get("lie", ["0"])[0] == "1"
            self.stream_range(payload(mb), {
                "Content-Disposition": f'attachment; filename="drop-{mb}mb.bin"'},
                drop_after=after, lie_length=lie)
        elif kind == "changing":
            mb = mb_of(parts[1] if len(parts) > 1 else "1")
            state["etag_counter"] += 1
            etag = f'"changing-{state["etag_counter"]}"'
            bps = qs.get("bps", [None])[0]
            self.stream_range(payload(mb), {
                "Content-Disposition": f'attachment; filename="changing-{mb}mb.bin"',
                "ETag": etag}, throttle_bps=int(bps) if bps else None)
        elif kind == "redirect":
            n = int(parts[1]) if len(parts) > 1 else 1
            if n <= 0:
                self.stream_range(payload(1), {
                    "Content-Disposition": 'attachment; filename="redirected.bin"'})
            else:
                try:
                    self.send_response(302)
                    self.send_header("Location", f"/redirect/{n - 1}")
                    self.send_header("Content-Length", "0")
                    self.end_headers()
                except (BrokenPipeError, ConnectionResetError):
                    pass
        elif kind == "redirect-loop":
            try:
                self.send_response(302)
                self.send_header("Location", "/redirect-loop")
                self.send_header("Content-Length", "0")
                self.end_headers()
            except (BrokenPipeError, ConnectionResetError):
                pass
        elif kind == "cd":
            case = parts[1] if len(parts) > 1 else "star"
            cds = {
                "star": "attachment; filename*=UTF-8''%E2%82%AC%20rates.pdf",
                "quoted": 'attachment; filename="quoted name.txt"',
                "traversal": 'attachment; filename="../../evil.bin"',
                "long": 'attachment; filename="' + "a" * 300 + '.bin"',
                "unicode": "attachment; filename=café-%E6%96%87%E4%BB%B6.txt",
                "unicode2": "attachment; filename*=UTF-8''%E6%96%87%E4%BB%B6-%E2%82%AC.txt",
                "empty": 'attachment; filename=""',
                "noext": 'attachment; filename="noextfile"',
                "wrongmime": 'attachment; filename="photo.jpg"',
            }
            cd = cds.get(case, cds["quoted"])
            ctype = "application/pdf" if case == "wrongmime" else "application/octet-stream"
            self.stream_range(payload(1), {"Content-Disposition": cd, "Content-Type": ctype})
        elif kind == "login":
            try:
                self.send_response(302)
                self.send_header("Location", "/auth")
                self.send_header("Set-Cookie", "session=qa123; Path=/")
                self.send_header("Content-Length", "0")
                self.end_headers()
            except (BrokenPipeError, ConnectionResetError):
                pass
        elif kind == "auth":
            if "session=qa123" in (self.headers.get("Cookie") or ""):
                self.stream_range(payload(1), {
                    "Content-Disposition": 'attachment; filename="auth-ok.bin"'})
            else:
                self.send_bytes(403, b"login required", "text/plain")
        elif kind == "post-form":
            self.send_bytes(200, POST_FORM.encode(), "text/html; charset=utf-8")
        elif kind == "post-download":
            self.stream_range(payload(1), {
                "Content-Disposition": 'attachment; filename="post-result.bin"'})
        elif kind == "blob":
            self.send_bytes(200, BLOB_PAGE.encode(), "text/html; charset=utf-8")
        elif kind == "data":
            self.send_bytes(200, DATA_PAGE.encode(), "text/html; charset=utf-8")
        elif kind == "pdf":
            body = b"%PDF-1.4\n1 0 obj<</Type/Catalog>>endobj\ntrailer<</Root 1 0 R>>\n%%EOF\n" * 64
            extra = {}
            if qs.get("attach", ["1"])[0] == "1":
                extra["Content-Disposition"] = 'attachment; filename="doc.pdf"'
            self.stream_range(body, extra)
        elif kind == "ratelimit":
            if self.hit("ratelimit") <= 2:
                try:
                    self.send_response(429)
                    self.send_header("Retry-After", "2")
                    self.send_header("Content-Length", "0")
                    self.end_headers()
                except (BrokenPipeError, ConnectionResetError):
                    pass
            else:
                self.stream_range(payload(1), {
                    "Content-Disposition": 'attachment; filename="ratelimit-ok.bin"'})
        elif kind == "500":
            if self.hit("flaky500") <= 2:
                self.send_bytes(503, b"busy", "text/plain")
            else:
                self.stream_range(payload(1), {
                    "Content-Disposition": 'attachment; filename="flaky-ok.bin"'})
        elif kind == "apk":
            self.stream_range(payload(1), {
                "Content-Disposition": 'attachment; filename="tiny.apk"',
                "Content-Type": "application/vnd.android.package-archive"})
        elif kind == "xpi":
            self.stream_range(b"PK\x03\x04qa-xpi-placeholder", {
                "Content-Disposition": 'attachment; filename="qa.xpi"',
                "Content-Type": "application/x-xpinstall"})
        elif kind == "state":
            import json
            self.send_bytes(200, json.dumps(state["hits"]).encode(), "application/json")
        else:
            self.send_bytes(404, b"not found", "text/plain")


INDEX = """<!doctype html><title>Etched QA</title><h1>Etched QA server</h1><ul>
<li><a href="/file/4">file 4MB</a></li><li><a href="/noranges/2">noranges 2MB</a></li>
<li><a href="/unknown/2">unknown 2MB</a></li><li><a href="/weak/2">weak 2MB</a></li>
<li><a href="/gzip/1">gzip 1MB</a></li><li><a href="/slow/8?bps=131072">slow 8MB</a></li>
<li><a href="/drop/2?after=100000">drop 2MB</a></li><li><a href="/changing/2">changing 2MB</a></li>
<li><a href="/redirect/3">redirect x3</a></li><li><a href="/redirect-loop">redirect loop</a></li>
<li><a href="/login">login (auth)</a></li><li><a href="/post-form">POST form</a></li>
<li><a href="/blob">blob page</a></li><li><a href="/data">data page</a></li>
<li><a href="/pdf?attach=1">pdf attachment</a></li><li><a href="/pdf?attach=0">pdf inline</a></li>
<li><a href="/ratelimit">429 then ok</a></li><li><a href="/500">503 then ok</a></li>
<li><a href="/apk">apk</a></li><li><a href="/xpi">xpi</a></li></ul>"""

POST_FORM = """<!doctype html><title>POST</title><form method="POST" action="/post-download">
<button type="submit">POST download</button></form>"""

BLOB_PAGE = """<!doctype html><title>Blob</title>
<button onclick="dl(new Blob(['hello blob'],{type:'text/plain'}),'blob.txt')">blob.txt</button>
<button onclick="big()">big 200MB blob</button>
<button onclick="rev()">revoked blob</button>
<script>
function dl(b,name){var u=URL.createObjectURL(b);var a=document.createElement('a');a.href=u;a.download=name;document.body.appendChild(a);a.click();a.remove();}
function big(){var b=new Blob([new Uint8Array(200*1024*1024)],{type:'application/octet-stream'});dl(b,'big-blob.bin');}
function rev(){var b=new Blob(['gone'],{type:'text/plain'});var u=URL.createObjectURL(b);var a=document.createElement('a');a.href=u;a.download='revoked.txt';document.body.appendChild(a);a.click();a.remove();URL.revokeObjectURL(u);}
</script>"""

DATA_PAGE = """<!doctype html><title>Data</title>
<a download="data.txt" href="data:text/plain,hello%20data">data.txt</a>
<a download="data.html" href="data:text/html,<h1>hi</h1>">data.html</a>
<img src="data:image/gif;base64,R0lGODlhAQABAAAAACw=" alt="tiny">
<button onclick="var a=document.createElement('a');a.href='data:application/octet-stream;base64,aGVsbG8=';a.download='b64.bin';a.click();">b64.bin</button>"""


class Server(socketserver.ThreadingTCPServer):
    daemon_threads = True
    allow_reuse_address = True


if __name__ == "__main__":
    with Server(("127.0.0.1", 8080), Handler) as srv:
        print("downloads QA server on http://127.0.0.1:8080", flush=True)
        srv.serve_forever()
