"use strict";
(function () {
  function send(m) {
    try { browser.runtime.sendMessage(m).catch(() => {}); } catch (e) {}
  }
  // PikPak share links and the title, top frame only
  function scan() {
    const links = [];
    document.querySelectorAll('a[href*="mypikpak.com/s/"]').forEach((a) => links.push(a.href));
    const t = document.body ? document.body.innerText : "";
    const m = t.match(/https?:\/\/mypikpak\.com\/s\/[A-Za-z0-9_-]+/g);
    if (m) links.push(...m);
    send({ type: "page", links: links.slice(0, 300), title: document.title || "", url: location.href });
  }
  if (window === window.top) {
    scan();
    setTimeout(scan, 3000);
  }
  // <video> elements that play a direct file (not a blob)
  document.addEventListener("play", (e) => {
    const v = e.target;
    if (v && v.currentSrc && v.currentSrc.indexOf("blob:") !== 0 && v.currentSrc.indexOf("http") === 0) {
      send({ type: "media", url: v.currentSrc, referer: location.href });
    }
  }, true);
})();
