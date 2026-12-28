"""Patterns Android's own matcher (ICU) refuses though desktop Java takes them: a bare { or }.
python3 tools/tests/regex/check.py   (from the repo root; exit 1 when one is found)"""
import glob, re, sys
LIT = r'"(?:[^"\\\n]|\\.)*"'
CALL = re.compile(r'(?:Pattern\s*\.compile|\.matches|\.split|\.replaceAll|\.replaceFirst)\s*\(\s*((?:' + LIT
                  + r')(?:\s*\+\s*(?:' + LIT + r'|[A-Za-z_][\w.]*))*)', re.S)
def loose(p):
    i = depth = 0
    while i < len(p):
        c = p[i]
        if c == '\\':
            i = p.index('}', i) if p[i + 1:i + 3] in ('p{', 'P{', 'x{') else i + 1
        elif c == '[': depth += 1
        elif c == ']' and depth: depth -= 1
        elif not depth:
            m = re.match(r'\{\d+(,\d*)?\}', p[i:])
            if m: i += m.end() - 1
            elif c in '{}': return True
        i += 1
    return False
bad = seen = 0
for f in sorted(glob.glob('app/src/main/java/**/*.java', recursive=True)):
    s = open(f, encoding='utf-8').read()
    for m in CALL.finditer(s):
        p = ''.join(re.sub(r'\\(.)', r'\1', x[1:-1]) if x[0] == '"' else 'X' for x in re.findall(LIT + r'|[A-Za-z_][\w.]*', m[1]))
        seen += 1
        if loose(p):
            bad += 1
            print(f'{f}:{s[:m.start()].count(chr(10)) + 1}: {p}')
print(f'{seen} mẫu, {bad} mẫu Android không nhận')
sys.exit(bad > 0)
