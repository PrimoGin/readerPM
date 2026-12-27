// The app's page scripts in a real Chrome, frame by frame: node tools/tests/capture/frames.js (needs playwright + Chrome, JDK)
// They must run in ordinary pages and frames, and stay out of Cloudflare's check (15bq). All addresses are faked here.
const fs = require('fs'), path = require('path'), root = path.join(__dirname, '../../..');
const {chromium} = require('playwright');
const src = fs.readFileSync(path.join(root, 'app/src/main/java/com/sonhoang/pikpakreader/WebBrowserActivity.java'), 'utf8');
// the Java string expression, read as JavaScript (same escapes and +)
const grab = (from) => { const i = src.indexOf(from) + from.length; return src.slice(i, src.indexOf('";\n', i) + 1); };
const wrap = new Function('js', 'return ' + grab('static String notInCheck(String js) {\n        return ') + ';');
const helper = new Function('return ' + grab('static final String HELPER_JS = '))();
const asset = n => fs.readFileSync(path.join(root, 'app/src/main/assets', n), 'utf8');
const js = wrap(asset('rpm/adblock.js') + '\n' + helper + '\n' + asset('capture.js'));
const bridge = "window.__rpm={found(u){(window.__got=window.__got||[]).push(u)},foundText(){},page(){},media(){},cosmetic(){return '{}'}};";
const CF = 'https://challenges.cloudflare.com/turnstile/box';
const pages = {
    'https://site.example/': `<iframe name=cf src="${CF}"></iframe><iframe name=ad src="https://other.example/f"></iframe><iframe name=own src="/cdn-cgi/challenge-platform/h/x"></iframe><iframe name=fake src="https://challenges.cloudflare.com.evil.example/"></iframe><video src="https://cdn.example/v.mp4"></video>`,
    [CF]: '<iframe name=cfdoc srcdoc="<p>x"></iframe><iframe name=cfblank></iframe><iframe name=cfsand sandbox="allow-scripts" srcdoc="<p>x"></iframe>',
};
(async () => {
    const b = await chromium.launch({executablePath: process.env.CHROME || '/usr/bin/google-chrome', args: ['--no-sandbox']});
    const p = await (await b.newContext()).newPage();
    const errs = []; p.on('pageerror', e => errs.push(e.message));
    await p.route('**/*', r => r.fulfill({contentType: 'text/html', body: pages[r.request().url()] || '<p>x'}));
    await p.addInitScript(bridge + '\n' + (process.env.OLD ? js.replace(/return;\n/, ';\n') : js));
    await p.goto('https://site.example/'); await p.waitForTimeout(800);
    let bad = 0;
    for (const f of p.frames()) {
        const name = f.name() || (f === p.mainFrame() ? 'main' : 'cfsand'), want = /^(cf|cfdoc|cfblank|cfsand|own)$/.test(name);
        const clean = await f.evaluate(() => [fetch, Worker, URL.createObjectURL, XMLHttpRequest.prototype.open]
            .every(x => /\[native code\]/.test(Function.prototype.toString.call(x))) && !window.__rpmAb && !window.__rpmH && !window.__rpmC);
        const ok = clean === want; if (!ok) bad++;
        console.log((ok ? 'PASS ' : 'FAIL ') + name + ': ' + (clean ? 'nguyên bản' : 'có mã của app'));
    }
    if (p.frames().length !== 8) { bad++; console.log('FAIL số khung ' + p.frames().length); }
    await p.evaluate(() => fetch('https://cdn.example/a.m3u8').catch(() => {}));
    const got = await p.evaluate(() => window.__got || []);
    const ok = got.some(u => /a\.m3u8/.test(u)); if (!ok) bad++;
    console.log((ok ? 'PASS' : 'FAIL') + ' trang thường vẫn bắt được link video');
    if (errs.length) { bad++; console.log('FAIL lỗi script: ' + errs.join(' | ')); }
    await b.close(); process.exit(bad ? 1 : 0);
})();
