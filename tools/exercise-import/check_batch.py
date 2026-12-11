"""Kiểm một lô dịch: python -I tools/exercise-import/check_batch.py 07  (hoặc 'all')."""
import json, pathlib, re, sys
sys.stdout.reconfigure(encoding='utf-8')
ROOT = pathlib.Path(__file__).resolve().parents[2]
VI = re.compile(r'[àáạảãâầấậẩẫăằắặẳẵèéẹẻẽêềếệểễìíịỉĩòóọỏõôồốộổỗơờớợởỡùúụủũưừứựửữỳýỵỷỹđ]', re.I)
def check(n):
    src = json.loads((ROOT / f'data/exercises-vi/in/batch_{n}.json').read_text(encoding='utf-8'))
    p = ROOT / f'data/exercises-vi/out/batch_{n}.json'
    if not p.exists(): return [f'{n}: thiếu file out']
    out = json.loads(p.read_text(encoding='utf-8')); errs = []
    if [o.get('id') for o in out] != [s['id'] for s in src]: errs.append(f'{n}: id/thứ tự không khớp in')
    for s, o in zip(src, out):
        i = s['id']
        if set(o) != {'id', 'name_vi', 'steps_vi', 'mistakes_vi'}: errs.append(f'{i}: sai khóa {sorted(o)}')
        nm = o.get('name_vi', '')
        if not re.fullmatch(r'\S.* \(.+\)', nm) or len(nm) > 150:
            errs.append(f'{i}: name_vi sai dạng "{nm}"')
        st, mi = o.get('steps_vi', []), o.get('mistakes_vi', [])
        if len(st) != len(s['steps_en']): errs.append(f'{i}: steps {len(st)} != en {len(s["steps_en"])}')
        if not 2 <= len(mi) <= 3: errs.append(f'{i}: mistakes cần 2-3, có {len(mi)}')
        for t in st + mi:
            if not isinstance(t, str) or not t.strip() or '\n' in t: errs.append(f'{i}: dòng rỗng/xuống dòng')
            elif not VI.search(t): errs.append(f'{i}: dòng không giống tiếng Việt: {t[:50]}')
    return errs
ns = sorted(p.stem[6:] for p in (ROOT / 'data/exercises-vi/in').glob('batch_*.json')) if sys.argv[1] == 'all' else sys.argv[1:]
errs = [e for n in ns for e in check(n)]
print('\n'.join(errs[:40]) or f'OK {len(ns)} lô'); sys.exit(1 if errs else 0)
