// Tests of app/src/main/assets/capture.js (the page script that finds video links) with Node 18+:
//   node tools/tests/capture/run.js
// A list with no .m3u8 in its address is known by its answer (#EXTM3U); a <video> src is reported; a blob: list is sent as text.
const fs = require('fs'), path = require('path');
const found = [], texts = [];
globalThis.window = globalThis;
globalThis.location = {href: 'https://page.example/watch'};
globalThis.__rpm = {found: (u, t, p) => found.push([u, t, p]), foundText: (x, p) => texts.push(x)};
globalThis.XMLHttpRequest = function () {};
XMLHttpRequest.prototype.open = function () {};
XMLHttpRequest.prototype.addEventListener = function () {};
globalThis.HTMLMediaElement = function () {};
Object.defineProperty(HTMLMediaElement.prototype, 'src', {configurable: true, get() { return this._s; }, set(v) { this._s = v; }});
globalThis.document = {addEventListener() {}};
const list = '#EXTM3U\n#EXTINF:6,\nhttps://cdn.example/seg0.png\n#EXT-X-ENDLIST\n';
globalThis.fetch = async (u) => {
    const plain = String(u).includes('/playlist');
    const r = new Response(plain ? list : 'x', {headers: {'content-type': plain ? 'text/plain' : 'image/png'}});
    Object.defineProperty(r, 'url', {value: String(u)});
    return r;
};
eval(fs.readFileSync(path.join(__dirname, '../../../app/src/main/assets/capture.js'), 'utf8'));
let bad = 0;
function chk(name, ok) { console.log((ok ? 'PASS ' : 'FAIL ') + name); if (!ok) bad++; }
(async () => {
    await fetch('https://cdn.example/stream/abc/playlist');
    await fetch('https://cdn.example/img/logo.png');
    const m = new HTMLMediaElement(); m.src = 'https://cdn.example/v.mp4';
    URL.createObjectURL(new Blob([list]));
    await new Promise(r => setTimeout(r, 200));
    chk('danh sách không có đuôi .m3u8, nhận ra theo nội dung #EXTM3U', found.some(f => f[0] === 'https://cdn.example/stream/abc/playlist' && /mpegurl/.test(f[1])));
    chk('ảnh thường không bị báo', !found.some(f => f[0].includes('logo.png')));
    chk('thẻ video gán src', found.some(f => f[0] === 'https://cdn.example/v.mp4'));
    chk('danh sách chỉ nằm trong blob: gửi về dạng chữ', texts.length === 1 && texts[0] === list);
    console.log('TỔNG: ' + (4 - bad) + ' đúng, ' + bad + ' sai');
    process.exit(bad);
})();
