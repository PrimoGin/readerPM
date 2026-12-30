"""ci/models.json before it goes to the release: the same rules as ModelNews.edition, and every file must be on the
release already ($2: the release's file names, one a row). See docs/MO-HINH.md."""
import json, re, sys
d = json.load(open(sys.argv[1], encoding='utf8'))
have = set(sys.argv[2].split()) if len(sys.argv) > 2 else None
bad = []
name = re.compile(r'[A-Za-z0-9][A-Za-z0-9._-]*')
for pid, o in d['packs'].items():
    if not isinstance(o.get('n'), int) or not name.fullmatch(o.get('name', '')) or not o.get('parts') or not isinstance(o.get('app'), int):
        bad.append(f'{pid}: n, name, app, parts')
        continue
    for p in o['parts']:
        if not name.fullmatch(p['asset']) or not re.fullmatch(name.pattern + '(/' + name.pattern + ')?', p.get('local', p['asset'])) \
                or not re.fullmatch('[0-9a-f]{64}', p['sha256']) or p['size'] <= 0:
            bad.append(f"{pid}: {p['asset']}")
        if have is not None and p['asset'] not in have:
            bad.append(f"{pid}: {p['asset']} chưa có trên release")
print('models.json:', 'SAI ' + '; '.join(bad) if bad else f"đúng, {len(d['packs'])} bản mới")
sys.exit(1 if bad else 0)
