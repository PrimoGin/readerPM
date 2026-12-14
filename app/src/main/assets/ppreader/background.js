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

browser.runtime.onMessage.addListener((m) => {
  if (m && typeof m === "object" && (m.type === "media" || m.type === "page")) toApp(m);
});
