"""Download verified-source food images and optionally install on local dev."""
from concurrent.futures import ThreadPoolExecutor
from hashlib import sha256
from io import BytesIO
import json
from pathlib import Path
import re
import sys
import threading
import unicodedata
from uuid import UUID, uuid4

from PIL import Image, ImageOps
import requests
from requests.adapters import HTTPAdapter
from urllib3.util.retry import Retry
from install import BACKEND, ROOT, query

CACHE = BACKEND / 'target/nin-food'
LOCAL = threading.local()
DEMO = Path(__file__).with_name('pho-bo.png').read_bytes()


def normal(text):
    return ' '.join(unicodedata.normalize('NFC', text).lower().split())


def eligible():
    data = json.loads((BACKEND.parent / 'data/viendinhduong_mon_an.json').read_text(encoding='utf-8-sig'))['data']
    by_code = {}
    for item in data:
        by_code.setdefault(item['code'].strip(), []).append(item)
    for line in query("""
        SELECT row_to_json(r) FROM (
          SELECT f.code,f.id,f.name,m.id old,m.original_file_name filename,m.object_key
          FROM foods f LEFT JOIN media_objects m ON m.owner_type='FOOD' AND m.owner_id=f.id
            AND m.role='THUMBNAIL' AND m.status IN ('READY','PENDING_UPLOAD')
          WHERE f.is_active AND f.visibility='PUBLIC' AND f.deleted_at IS NULL
            AND f.image_url IS NULL ORDER BY f.code
        ) r;
    """):
        row = json.loads(line)
        code = row['code']
        if row['old'] and (row['filename'] != 'pho-bo.png' or
                           (ROOT / row['object_key']).read_bytes() != DEMO):
            continue
        matches = [x for x in by_code.get(code, []) if normal(x['name_vi']) == normal(row['name'])]
        if len(matches) != 1 or not re.fullmatch('[A-Z]+-[0-9]+',code):
            print('unmatched', code, flush=True)
            continue
        path = matches[0]['image']
        # The feed repeats photo 55 (275 kcal) for both soups. Photo 56
        # shows snails and tofu and the matching 422 kcal label.
        if (code == 'VPF-000234' and matches[0]['total_energy'] == 422
                and path == '/storage/app/uploads/public/2025/12/21/screenshot_55.webp'):
            path = path.replace('55.webp', '56.webp')
        if not path.startswith('/storage/app/uploads/public/') or '..' in path:
            print('unexpected path',code)
            continue
        row['url'] = 'https://viendinhduong.vn' + path
        yield row


def download(row):
    code = row['code']
    path = CACHE / (code + '-' + sha256(row['url'].encode()).hexdigest()[:12] + '.jpg')
    try:
        if not path.exists():
            if not hasattr(LOCAL, 'session'):
                LOCAL.session = requests.Session()
                retry = Retry(total=2, backoff_factor=1, status_forcelist=[429,502,503,504])
                LOCAL.session.mount('https://', HTTPAdapter(max_retries=retry))
            response = LOCAL.session.get(row['url'],timeout=(8,20),allow_redirects=False)
            if response.status_code != 200:
                raise ValueError(response.status_code)
            with Image.open(BytesIO(response.content)) as im:
                if im.format not in ('PNG','WEBP','JPEG') or im.width * im.height > 25000000:
                    raise ValueError('format')
                im = ImageOps.exif_transpose(im)
                im.thumbnail((1280,1280),Image.Resampling.LANCZOS)
                rgba = im.convert('RGBA')
                rgb = Image.new('RGB', im.size, 'white')
                rgb.paste(rgba,mask=rgba.getchannel('A'))
                rgb.save(path.with_suffix('.part'), 'JPEG', quality=91)
                path.with_suffix('.part').replace(path)
        with Image.open(path) as image:
            image.load()
            if image.format != 'JPEG' or path.stat().st_size > 5242880:
                raise ValueError('invalid JPEG')
            row['size'] = image.size
        row['file'] = path.name
        row['hash'] = sha256(path.read_bytes()).hexdigest()
        return row
    except Exception as exc:
        print('failed',code,str(exc)[:100],flush=True)


def install(rows):
    admin, = query("SELECT id FROM users WHERE role='ADMIN';")
    admin = UUID(admin)
    ROOT.mkdir(exist_ok=True, parents=True)
    commands = ['BEGIN;']
    keys = set()
    for row in rows:
        data = (CACHE / row['file']).read_bytes()
        if sha256(data).hexdigest() != row['hash']:
            raise ValueError(row['code'])
        owner = UUID(row['id'])
        key = str(uuid4())
        with (ROOT / key).open('xb') as output:
            output.write(data)
        if (ROOT / key).read_bytes() != data:
            raise IOError(key)
        keys.add(key)
        if row['old']:
            commands.append(f"""
                UPDATE media_objects SET status='ORPHANED', updated_at=now()
                WHERE id='{UUID(row['old'])}' AND owner_id='{owner}'
                AND object_key='{UUID(row['object_key'])}' AND owner_type='FOOD'
                AND status='READY' AND original_file_name='pho-bo.png';
            """)
        commands.append(f"""
            INSERT INTO media_objects (owner_type,owner_id,media_type,role,sort_order,
              original_file_name,object_key,mime_type,file_size_bytes,visibility,
              status,upload_expires_at,uploaded_by)
            VALUES ('FOOD','{owner}','IMAGE','THUMBNAIL',1,'nin-{row['file']}',
              '{key}','image/jpeg',{len(data)},'PUBLIC','READY',now(),'{admin}')
            RETURNING object_key;
        """)
    commands.append('COMMIT;')
    if set(query('\n'.join(commands))) != keys:
        raise RuntimeError('Check installed photos')
    print('installed',len(keys))


def main():
    CACHE.mkdir(parents=True,exist_ok=True)
    rows = list(eligible())
    print('eligible',len(rows),flush=True)
    if not rows:
        return
    with ThreadPoolExecutor(max_workers=5) as pool:
        results = [row for row in pool.map(download, rows) if row]
    print('verified',len(results),flush=True)
    (CACHE / 'report.json').write_text(json.dumps(results,ensure_ascii=False),encoding='utf8')
    if sys.argv[1:] == ['--apply']:
        if len(rows) != len(results):
            raise RuntimeError('Incomplete download')
        install(results)


if __name__ == '__main__':
    main()
