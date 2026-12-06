"""Sinh V15__seed_dataset_exercises.sql từ exercises-dataset + bản dịch data/exercises-vi/out, và chép media.
Chạy (gốc repo): python -I tools/exercise-import/build_migration.py [--copy-media]
- code = 'ds-<id dataset>'; id = uuid5(NAMESPACE_URL, 'viegym:exercise:' + code) (cố định, không đổi).
- Bỏ qua bài dataset đã có trong app (knowledge/exercise-graph/app_exercise_map.json).
- name_search theo đúng SearchText.normalize của backend."""
import json, pathlib, re, shutil, sys, unicodedata, uuid, collections
sys.stdout.reconfigure(encoding='utf-8')
ROOT = pathlib.Path(__file__).resolve().parents[2]
DS = ROOT / 'exercises-dataset-main'
MIG = ROOT / 'backend/src/main/resources/db/migration'
MEDIA = ROOT / 'backend/src/main/resources/static/media/exercises'

MUSCLE = {'pectorals': 'CHEST', 'serratus anterior': 'CHEST',
          'lats': 'BACK', 'upper back': 'BACK', 'traps': 'BACK', 'spine': 'BACK', 'levator scapulae': 'BACK',
          'delts': 'SHOULDERS', 'biceps': 'ARMS', 'triceps': 'ARMS', 'forearms': 'ARMS',
          'quads': 'LEGS', 'hamstrings': 'LEGS', 'calves': 'LEGS', 'adductors': 'LEGS', 'abductors': 'LEGS',
          'glutes': 'GLUTES', 'abs': 'CORE', 'cardiovascular system': 'CARDIO'}
EQUIP = {'body weight': 'NONE', 'dumbbell': 'DUMBBELL',
         'barbell': 'BARBELL', 'ez barbell': 'BARBELL', 'olympic barbell': 'BARBELL', 'trap bar': 'BARBELL',
         'leverage machine': 'MACHINE', 'smith machine': 'MACHINE', 'sled machine': 'MACHINE', 'assisted': 'MACHINE',
         'upper body ergometer': 'MACHINE', 'skierg machine': 'MACHINE', 'stationary bike': 'MACHINE',
         'elliptical machine': 'MACHINE', 'stepmill machine': 'MACHINE',
         'cable': 'CABLE', 'band': 'BAND', 'resistance band': 'BAND'}  # còn lại (kettlebell, bóng, rope…) → OTHER
LEVEL = {'beginner': 'BEGINNER', 'intermediate': 'INTERMEDIATE', 'expert': 'ADVANCED'}
SOURCE = ('Hướng dẫn dịch máy sang tiếng Việt từ exercises-dataset (MIT, github.com/hasaneyldrm/exercises-dataset); '
          'lỗi thường gặp do AI soạn; chưa duyệt')
LICENSE = ('© Gym visual — https://gymvisual.com/. Ảnh/GIF 180×180 phân phối lại theo NOTICE.md của exercises-dataset; '
           'không thuộc giấy phép MIT')

def normalize(v):
    s = ''.join(c for c in unicodedata.normalize('NFD', v) if not unicodedata.category(c).startswith('M'))
    return re.sub(r'\s+', ' ', s.replace('đ', 'd').replace('Đ', 'D').lower()).strip()

def difficulty(level, equipment):
    if level in LEVEL: return LEVEL[level]
    return 'BEGINNER' if equipment in ('NONE', 'MACHINE', 'BAND', 'CABLE') else 'INTERMEDIATE'

def q(v): return 'NULL' if v is None else "'" + v.replace("'", "''") + "'"

ds = {e['id']: e for e in json.load(open(DS / 'data/exercises.json', encoding='utf-8'))}
amap = json.load(open(ROOT / 'knowledge/exercise-graph/app_exercise_map.json', encoding='utf-8'))['items']
enr = json.load(open(ROOT / 'knowledge/exercise-graph/exercise_enrichment.json', encoding='utf-8'))
enr = {x['id']: x for x in (enr['items'] if isinstance(enr, dict) else enr)}
# Chỉ tính bài của V5; bài 'ds-*' (V16) cũng nằm trong map sau khi sinh lại.
existing = {i['dataset_id'] for i in amap if i.get('dataset_id') and not i['app_code'].startswith('ds-')}
taken = {i['app_name'].lower() for i in amap if not i['app_code'].startswith('ds-')}
vi = {}
for p in sorted((ROOT / 'data/exercises-vi/out').glob('batch_*.json')):
    for o in json.loads(p.read_text(encoding='utf-8')): vi[o['id']] = o
missing = [i for i in ds if i not in existing and i not in vi]
if missing: sys.exit(f'Thiếu bản dịch cho {len(missing)} bài, vd {missing[:5]}')

rows, stats, renamed = [], collections.Counter(), []
for did in sorted(i for i in ds if i not in existing):
    e, t = ds[did], vi[did]
    name = t['name_vi'].strip()
    if name.lower() in taken:
        base, k = name, 2
        while f'{base} – biến thể {k}'.lower() in taken: k += 1
        name = f'{base} – biến thể {k}'; renamed.append((did, name))
    assert len(name) <= 150, name
    taken.add(name.lower())
    code = f'ds-{did}'
    eq = EQUIP.get(e['equipment'], 'OTHER')
    mg = MUSCLE[e['target']]
    dif = difficulty(enr.get(did, {}).get('level'), eq)
    stem = pathlib.Path(e['image']).stem
    assert pathlib.Path(e['gif_url']).stem == stem
    stats[mg] += 1; stats[eq] += 1; stats[dif] += 1
    rows.append('(' + ', '.join([q(str(uuid.uuid5(uuid.NAMESPACE_URL, 'viegym:exercise:' + code))), q(code), q(name),
        q(normalize(name)), q(mg), q(eq), q(dif), q('\n'.join(s.strip() for s in t['steps_vi'])),
        q('\n'.join(s.strip() for s in t['mistakes_vi'])), q(f'exercises/{stem}.jpg'), q('GIF'),
        q(f'exercises/{stem}.gif'), q(SOURCE), q(LICENSE)]) + ')')

head = """-- Nạp toàn bộ exercises-dataset còn thiếu ({n} bài) vào thư viện. Sinh bằng tools/exercise-import/build_migration.py.
-- Nội dung tiếng Việt là bản dịch máy chưa duyệt (content_source ghi rõ); admin sửa dần qua trang quản trị.
-- code = 'ds-<id dataset>', id = uuid5(NAMESPACE_URL, 'viegym:exercise:' || code). Không sửa file này; đổi nội dung bằng migration mới.
"""
cols = """INSERT INTO exercises (id, code, name, name_search, muscle_group, equipment, difficulty,
                       instructions, common_mistakes, thumbnail_url, media_type, media_url,
                       content_source, media_license)
VALUES
"""
parts = [cols + ',\n'.join(rows[i:i + 200]) + ';\n' for i in range(0, len(rows), 200)]
out = MIG / 'V15__seed_dataset_exercises.sql'
out.write_text(head.format(n=len(rows)) + '\n' + '\n'.join(parts), encoding='utf-8', newline='\n')
print('rows', len(rows), '->', out.relative_to(ROOT)); print(dict(stats)); print('renamed', renamed)

if '--copy-media' in sys.argv:
    n = 0
    for did in (i for i in ds if i not in existing):
        for rel in (ds[did]['image'], ds[did]['gif_url']):
            dst = MEDIA / pathlib.Path(rel).name
            if not dst.exists(): shutil.copy2(DS / rel, dst); n += 1
    print('copied', n)
