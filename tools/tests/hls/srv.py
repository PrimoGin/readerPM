#!/usr/bin/env python3
"""Fake film server for the HLS download tests (readerPM). Run: srv.py PORT. Every path is one case:
  /A.m3u8?exp=S   the playlist link itself runs out S seconds after the server started (and its pieces with it)
  /B.m3u8?life=S  the playlist stays; every read of it signs the pieces for S seconds only
  /C.m3u8         pieces 7 and 40 are gone for good (404)
  /D.m3u8         pieces are refused (403) when the request names a page (Referer)
  /E.m3u8         every piece is a redirect to its real address
  /F.m3u8         every piece has a picture's header (PNG) in front of the video
Pieces are 20 TS packets; each answer takes DELAY seconds."""
import http.server, sys, time, urllib.parse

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


class H(http.server.BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def send(self, code, body=b"", ct="application/octet-stream", loc=None):
        self.send_response(code)
        self.send_header("Content-Type", ct)
        if loc:
            self.send_header("Location", loc)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def playlist(self, piece_query):
        body = "#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXT-X-PLAYLIST-TYPE:VOD\n"
        body += "".join("#EXTINF:6,\n/s%d.ts?%s\n" % (i, piece_query) for i in range(N))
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
            return self.send(200, self.playlist("c=" + case), "application/vnd.apple.mpegurl")
        if u.path.startswith("/s"):
            i = int(u.path[2:].split(".")[0])
            if case == "E" and "real" not in q:
                return self.send(302, loc="/s%d.ts?c=E&real=1" % i)
            time.sleep(DELAY)
            COUNT["pieces"] = COUNT.get("pieces", 0) + 1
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
