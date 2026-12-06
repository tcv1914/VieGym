"""Chia các bài của exercises-dataset chưa có trong app thành lô 40 bài để dịch sang tiếng Việt.
Chạy: python -I tools/exercise-import/prepare_batches.py  (từ thư mục gốc repo)."""
import json, pathlib, collections
ROOT = pathlib.Path(__file__).resolve().parents[2]
ds = json.load(open(ROOT / 'exercises-dataset-main/data/exercises.json', encoding='utf-8'))
amap = json.load(open(ROOT / 'knowledge/exercise-graph/app_exercise_map.json', encoding='utf-8'))['items']
# Chỉ tính bài của V5; bài 'ds-*' (V16) cũng nằm trong map sau khi sinh lại.
existing = {i['dataset_id'] for i in amap if i.get('dataset_id') and not i['app_code'].startswith('ds-')}
todo = [e for e in ds if e['id'] not in existing]
out = ROOT / 'data/exercises-vi/in'
for n, s in enumerate(range(0, len(todo), 40), 1):
    items = [{'id': e['id'], 'name_en': e['name'], 'equipment': e['equipment'], 'target': e['target'],
              'secondary_muscles': e['secondary_muscles'], 'steps_en': e['instruction_steps']['en']}
             for e in todo[s:s + 40]]
    (out / f'batch_{n:02d}.json').write_text(json.dumps(items, ensure_ascii=False, indent=1), encoding='utf-8')
print('existing', len(existing), 'todo', len(todo), 'batches', n)
names = collections.Counter(e['name'].lower() for e in ds)
print('dup names', [k for k, v in names.items() if v > 1][:20])
print('max name len', max(len(e['name']) for e in ds))
