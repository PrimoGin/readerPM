// Tests of app/src/main/assets/capture.js (the page script that finds video links) with Node 18+:
//   node tools/tests/capture/run.js
// A list with no .m3u8 in its address is known by its answer (#EXTM3U); a <video> src is reported; a blob: list is sent as text.
const fs = require('fs'), path = require('path');
const found = [], texts = [], subs = [], nosubs = [];
globalThis.window = globalThis;
globalThis.location = {href: 'https://page.example/watch'};
globalThis.__rpm = {found: (u, t, p) => found.push([u, t, p]), foundText: (x, p) => texts.push(x),
    sub: (u, x, n, l) => subs.push([u, x, n, l]), nosub: u => nosubs.push(u)};
globalThis.XMLHttpRequest = function () {};
XMLHttpRequest.prototype.open = function () {};
XMLHttpRequest.prototype.addEventListener = function () {};
globalThis.HTMLMediaElement = function () {};
Object.defineProperty(HTMLMediaElement.prototype, 'src', {configurable: true, get() { return this._s; }, set(v) { this._s = v; }});
const heard = {};
globalThis.document = {addEventListener(n, f) { heard[n] = f; }};
const list = '#EXTM3U\n#EXTINF:6,\nhttps://cdn.example/seg0.png\n#EXT-X-ENDLIST\n';
const vtt = 'WEBVTT\n\n00:01.000 --> 00:02.000\nxin chào', pics = 'WEBVTT\n\n00:01.000 --> 00:02.000\na.jpg#xywh=0,0,9,9';
const master = '#EXTM3U\n#EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="s",NAME="Tiếng Việt",LANGUAGE="vi",URI="sub/vi.m3u8"\n#EXT-X-STREAM-INF:BANDWIDTH=1\nv.m3u8\n';
globalThis.fetch = async (u) => {
    if (/lines|pics|master/.test(u)) {
        const q = new Response(/lines/.test(u) ? vtt : /pics/.test(u) ? pics : master, {headers: {'content-type': 'text/plain'}});
        Object.defineProperty(q, 'url', {value: String(u)});
        return q;
    }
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
    await fetch('https://cdn.example/api/lines?id=1'); await fetch('https://cdn.example/api/pics?id=1');
    await fetch('https://cdn.example/hls/master'); await fetch('https://cdn.example/x/en.srt');
    heard.play({target: {currentSrc: '', querySelectorAll: () => [{src: 'https://cdn.example/t/vi.vtt', kind: 'subtitles', label: 'Việt', srclang: 'vi'}, {src: 'https://cdn.example/t/ch.vtt', kind: 'chapters'}]}});
    await new Promise(r => setTimeout(r, 200));
    chk('danh sách không có đuôi .m3u8, nhận ra theo nội dung #EXTM3U', found.some(f => f[0] === 'https://cdn.example/stream/abc/playlist' && /mpegurl/.test(f[1])));
    chk('ảnh thường không bị báo', !found.some(f => f[0].includes('logo.png')));
    chk('thẻ video gán src', found.some(f => f[0] === 'https://cdn.example/v.mp4'));
    chk('danh sách chỉ nằm trong blob: gửi về dạng chữ', texts.length === 1 && texts[0] === list);
    chk('phụ đề nhận ra theo nội dung, kèm chữ', subs.some(x => x[0] === 'https://cdn.example/api/lines?id=1' && x[1] === vtt));
    chk('ảnh xem trước của thanh tua: báo bỏ', nosubs.length === 1 && !subs.some(x => /pics/.test(x[0])));
    chk('luồng phụ đề trong danh sách HLS', subs.some(x => x[0] === 'https://cdn.example/hls/sub/vi.m3u8' && x[2] === 'Tiếng Việt' && x[3] === 'vi'));
    chk('file .srt trang tự tải', subs.some(x => x[0] === 'https://cdn.example/x/en.srt'));
    chk('thẻ track có nhãn và tiếng, bỏ track chương', subs.some(x => /t\/vi\.vtt/.test(x[0]) && x[2] === 'Việt') && !subs.some(x => /ch\.vtt/.test(x[0])));
    console.log('TỔNG: ' + (9 - bad) + ' đúng, ' + bad + ' sai');
    process.exit(bad);
})();
