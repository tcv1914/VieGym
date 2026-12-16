"""Install reviewed pairs of Free Exercise DB images into local VieGym dev."""
import argparse
from hashlib import sha256
from io import BytesIO
import json
from pathlib import Path
import re
from uuid import UUID, uuid4
from zipfile import ZipFile

from PIL import Image
from install import BACKEND, ROOT, query

REV = '1970b4a8326c2e2f65d289aca7f9b7420fddf48e'
PREFIX = f'free-exercise-db-{REV}/'
INDEX_SHA = '11a126919fd0778c7fc9b696ecee9f003876bd854f830d9def5fe02727884755'


def catalog():
    return [json.loads(row) for row in query("""
        SELECT row_to_json(e) FROM (
            SELECT id,code,name,equipment,muscle_group FROM exercises x
            WHERE is_active AND visibility='PUBLIC' AND deleted_at IS NULL
            AND thumbnail_url IS NULL AND media_url IS NULL
            AND NOT EXISTS (SELECT 1 FROM media_objects m WHERE m.owner_type='EXERCISE'
                AND m.owner_id=x.id AND m.status IN ('READY','PENDING_UPLOAD'))
            ORDER BY code
        ) e;
    """)]


def prepare(archive):
    index = archive.read(PREFIX + 'dist/exercises.json')
    if sha256(index).hexdigest() != INDEX_SHA:
        raise ValueError('Unexpected Free Exercise DB index')
    source = {s['id']: s for s in json.loads(index)}
    mappings = json.loads(Path(__file__).with_suffix('.json').read_text(encoding='utf8'))
    for row in catalog():
        match = mappings.get(row['code'])
        if not match or match[:3] != [row['name'], row['equipment'], row['muscle_group']]:
            continue
        source_id = match[3]
        paths = source[source_id]['images'][:2]
        if len(paths) != 2 or match[4] == match[5]:
            raise ValueError(f'Invalid pair: {source_id}')
        for n, path in enumerate(paths):
            data = archive.read(PREFIX + 'exercises/' + path)
            if sha256(data).hexdigest() != match[n + 4] or len(data) > 5 * 1024**2:
                raise ValueError(path)
            with Image.open(BytesIO(data)) as image:
                if image.format != 'JPEG' or image.width * image.height > 25000000:
                    raise ValueError(path)
                image.load()
            safe = re.sub('[^a-zA-Z0-9_-]', '_', source_id)
            yield UUID(row['id']), ('THUMBNAIL', 'GALLERY')[n], f'free-db-{safe}-{n}.jpg', data


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--apply', action='store_true')
    args = parser.parse_args()
    with ZipFile(BACKEND / 'target/free-db.zip') as archive:
        pairs = list(prepare(archive))
    print(f'{len(pairs)//2} exercises, {len(pairs)} verified JPEGs')
    if not args.apply or not pairs:
        return
    admin, = query("SELECT id FROM users WHERE role='ADMIN';")
    admin = UUID(admin)
    ROOT.mkdir(parents=True, exist_ok=True)
    values = []
    keys = set()
    for owner, role, filename, data in pairs:
        key = str(uuid4())
        with (ROOT / key).open('xb') as f:
            f.write(data)
        if (ROOT / key).read_bytes() != data:
            raise IOError(key)
        keys.add(key)
        values.append(f"('EXERCISE','{owner}','IMAGE','{role}',1,'{filename}','{key}',"
                      f"'image/jpeg',{len(data)},'PUBLIC','READY',now(),'{admin}')")
    inserted = query(f"""
        BEGIN;
        INSERT INTO media_objects (owner_type,owner_id,media_type,role,sort_order,
            original_file_name,object_key,mime_type,file_size_bytes,visibility,
            status,upload_expires_at,uploaded_by)
        VALUES {','.join(values)} RETURNING object_key;
        COMMIT;
    """)
    if set(inserted) != keys:
        raise RuntimeError('Check inserted media IDs')
    print(f'Installed {len(keys)} photos into {ROOT}')


if __name__ == '__main__':
    main()

