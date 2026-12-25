#!/usr/bin/env python3
"""Fake film server for the HLS download tests (readerPM). Run: srv.py PORT. Every path is one case:
  /A.m3u8?exp=S   the playlist link itself runs out S seconds after the server started (and its pieces with it)
  /B.m3u8?life=S  the playlist stays; every read of it signs the pieces for S seconds only
  /C.m3u8         pieces 7 and 40 are gone for good (404)
  /D.m3u8         pieces are refused (403) when the request names a page (Referer)
  /E.m3u8         every piece is a redirect to its real address
  /F.m3u8         every piece has a picture's header (PNG) in front of the video
  /I.m3u8         more than 2 pieces asked at once: 403 with a Cloudflare block page (refusal by rate)
  /J.m3u8         the first 5 pieces asked: 429 with Retry-After: 1
  /K.m3u8?n=200   200 pieces, 50..57 gone for good (404): a stretch in the middle
  /M.m3u8         pieces from 30 on: 403 for good, with or without Referer (the list stays the same)
  /P.m3u8         pieces 10..12: twice a "Just a moment" web page with 200, then the piece
  /R.m3u8         every piece answer: 404 (a JSON error) one time in three, at random
  /S.m3u8         404 with a JSON error whenever the request names a page (Referer)
  /T.m3u8         404 unless the request comes the second way (header X-Test-Route: two, as the test's other route)
  /U.m3u8         pieces 5 and 6: 404 until 1.2 s after they were first asked for, then the piece
Pieces are 20 TS packets; each answer takes DELAY seconds."""
import http.server, random, sys, threading, time, urllib.parse

T0 = time.time()
N = 60
DELAY = 0.25


def ts(i):
    b = bytearray(188 * 20)
    for k in range(20):
        b[k * 188] = 0x47
        b[k * 188 + 1] = i % 256          # tells the pieces apart
    return bytes(b)


PNG = b"\x89PNG\r\n\x1a\n" + bytes(300)
COUNT = {}
LOCK = threading.Lock()
ACTIVE = {"I": 0}
SEEN = {}
BLOCK = b"<!DOCTYPE html><html><head><title>Attention Required! | Cloudflare</title></head><body>Sorry, you have been blocked</body></html>"
RND = random.Random(7)
FIRST = {}
ERR = b'{"code":40400,"message":"object not found, request id 20261225195919AB12CD34EF56789012","data":null}'
WAIT = b"<!DOCTYPE html><html><head><title>Just a moment...</title></head><body>cf-chl</body></html>"


class H(http.server.BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def send(self, code, body=b"", ct="application/octet-stream", loc=None, extra=None):
        self.send_response(code)
        self.send_header("Content-Type", ct)
        if loc:
            self.send_header("Location", loc)
        for k, v in (extra or {}).items():
            self.send_header(k, v)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def playlist(self, piece_query, n=N):
        body = "#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXT-X-PLAYLIST-TYPE:VOD\n"
        body += "".join("#EXTINF:6,\n/s%d.ts?%s\n" % (i, piece_query) for i in range(n))
        return (body + "#EXT-X-ENDLIST\n").encode()

    def do_GET(self):
        u = urllib.parse.urlparse(self.path)
        q = urllib.parse.parse_qs(u.query)
        now = time.time() - T0
        case = q.get("c", [u.path[1:2]])[0]
        if u.path == "/count":
            return self.send(200, ("%d %d" % (COUNT.get("pieces", 0), COUNT.get("lists", 0))).encode())
        if u.path.endswith(".m3u8"):
            COUNT["lists"] = COUNT.get("lists", 0) + 1
            if case == "A":
                exp = float(q.get("exp", ["1e9"])[0])
                if now > exp:
                    return self.send(404)
                return self.send(200, self.playlist("c=A&exp=%s" % exp), "application/vnd.apple.mpegurl")
            if case == "B":
                life = float(q.get("life", ["3"])[0])
                return self.send(200, self.playlist("c=B&exp=%.3f" % (now + life)), "application/vnd.apple.mpegurl")
            n = int(q.get("n", [str(N)])[0])
            return self.send(200, self.playlist("c=" + case + ("&n=%d" % n if n != N else ""), n), "application/vnd.apple.mpegurl")
        if u.path.startswith("/s"):
            i = int(u.path[2:].split(".")[0])
            if case == "E" and "real" not in q:
                return self.send(302, loc="/s%d.ts?c=E&real=1" % i)
            if case == "I":
                with LOCK:
                    ACTIVE["I"] += 1
                    busy = ACTIVE["I"] > 2
                try:
                    time.sleep(DELAY)
                    if busy:
                        return self.send(403, BLOCK, "text/html; charset=UTF-8", extra={"Server": "cloudflare", "CF-RAY": "8f00-SIN"})
                    COUNT["pieces"] = COUNT.get("pieces", 0) + 1
                    return self.send(200, ts(i))
                finally:
                    with LOCK:
                        ACTIVE["I"] -= 1
            if case == "J":
                with LOCK:
                    SEEN["J"] = SEEN.get("J", 0) + 1
                    first = SEEN["J"] <= 5
                if first:
                    return self.send(429, b"Too Many Requests", "text/plain", extra={"Retry-After": "1"})
            if case == "P" and 10 <= i <= 12:
                with LOCK:
                    k = "P%d" % i
                    SEEN[k] = SEEN.get(k, 0) + 1
                    early = SEEN[k] <= 2
                if early:
                    return self.send(200, WAIT, "text/html")
            time.sleep(DELAY)
            COUNT["pieces"] = COUNT.get("pieces", 0) + 1
            if case == "R":
                with LOCK:
                    miss = RND.random() < 0.34
                if miss:
                    return self.send(404, ERR, "application/json", extra={"Server": "edge"})
            if case == "S" and self.headers.get("Referer"):
                return self.send(404, ERR, "application/json", extra={"Server": "edge"})
            if case == "T" and self.headers.get("X-Test-Route") != "two":
                return self.send(404, ERR, "application/json", extra={"Server": "edge"})
            if case == "U" and i in (5, 6):
                with LOCK:
                    t1 = FIRST.setdefault(i, time.time())
                if time.time() - t1 < 1.2:
                    return self.send(404, ERR, "application/json", extra={"Server": "edge"})
            if case == "K" and 50 <= i <= 57:
                return self.send(404)
            if case == "M" and i >= 30:
                return self.send(403, b"Forbidden", "text/plain")
            if case in ("A", "B") and now > float(q.get("exp", ["1e9"])[0]):
                return self.send(404)
            if case == "C" and i in (7, 40):
                return self.send(404)
            if case == "D" and self.headers.get("Referer"):
                return self.send(403)
            body = ts(i)
            if case == "F":
                body = PNG + body
            return self.send(200, body)
        self.send(404)


http.server.ThreadingHTTPServer(("127.0.0.1", int(sys.argv[1])), H).serve_forever()
