"use strict";
// Reports video streams (with the headers the site expects) and page info to the app.
const MEDIA = /\.(m3u8|mpd|mp4|webm|mkv|mov|m4v|flv)([?#]|$)/i;

function toApp(msg) {
  try { browser.runtime.sendNativeMessage("browser", msg).catch(() => {}); } catch (e) {}
}

browser.webRequest.onBeforeSendHeaders.addListener(
  (d) => {
    if (!(MEDIA.test(d.url) || /mime=video|\.m3u8\?/i.test(d.url))) return;
    let cookie = "", referer = "";
    for (const h of d.requestHeaders || []) {
      const n = h.name.toLowerCase();
      if (n === "cookie") cookie = h.value;
      else if (n === "referer") referer = h.value;
    }
    toApp({ type: "media", url: d.url, cookie: cookie, referer: referer || d.documentUrl || d.originUrl || "" });
  },
  { urls: ["<all_urls>"] },
  ["requestHeaders"]
);

// Like a download manager's "video found" button: also notice media by the server's answer
// (Content-Type), for links without a file extension. Segments of a stream are left out.
browser.webRequest.onHeadersReceived.addListener(
  (d) => {
    let ct = "", len = 0, total = 0;
    for (const h of d.responseHeaders || []) {
      const n = h.name.toLowerCase();
      if (n === "content-type") ct = (h.value || "").toLowerCase();
      else if (n === "content-length") len = parseInt(h.value, 10) || 0;
      else if (n === "content-range") { const m = /\/(\d+)/.exec(h.value || ""); if (m) total = parseInt(m[1], 10); }
    }
    const size = total || len;
    const stream = /mpegurl|dash\+xml/.test(ct);
    const video = /^video\/|^audio\/mp4/.test(ct) && !/mp2t/.test(ct);
    if (!stream && !video) return;
    if (/\.(ts|m4s|aac)([?#]|$)/i.test(d.url)) return;
    if (video && size > 0 && size < 1500000) return;     // small pieces, previews, ads
    toApp({ type: "media", url: d.url, referer: d.documentUrl || d.originUrl || "", size: size, ctype: ct, stream: stream });
  },
  { urls: ["<all_urls>"] },
  ["responseHeaders"]
);

browser.runtime.onMessage.addListener((m) => {
  if (m && typeof m === "object" && (m.type === "media" || m.type === "page")) toApp(m);
});
