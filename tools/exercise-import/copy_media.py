"""Chép GIF (và JPG còn thiếu) của exercises-dataset vào backend/src/main/resources/static/media/exercises.
GIF không đưa lên git (DB chỉ lưu path); chạy script này sau khi clone, trước khi build/chạy backend.
Cần thư mục exercises-dataset-main/ ở gốc repo (github.com/hasaneyldrm/exercises-dataset).
Chạy: python -I tools/exercise-import/copy_media.py"""
import json, pathlib, shutil, sys
ROOT = pathlib.Path(__file__).resolve().parents[2]
DS = ROOT / 'exercises-dataset-main'
DST = ROOT / 'backend/src/main/resources/static/media/exercises'
if not (DS / 'data/exercises.json').exists():
    sys.exit(f'Không thấy {DS}; tải exercises-dataset về đúng chỗ này trước.')
copied = missing = 0
for e in json.load(open(DS / 'data/exercises.json', encoding='utf-8')):
    for rel in (e['image'], e['gif_url']):
        src, dst = DS / rel, DST / pathlib.Path(rel).name
        if dst.exists(): continue
        if not src.exists(): missing += 1; continue
        shutil.copy2(src, dst); copied += 1
print(f'copied {copied}, missing in dataset {missing}')
