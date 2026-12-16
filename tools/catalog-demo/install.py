"""Install only the five bundled VieGym assets into the local dev catalog."""
from pathlib import Path
import os
import subprocess
from uuid import uuid4

HERE = Path(__file__).resolve().parent
BACKEND = HERE.parents[1] / 'backend'
ROOT = BACKEND / os.environ.get('VIEGYM_MEDIA_DIRECTORY', '.viegym-media')


def query(sql):
    return subprocess.run(
        ['docker', 'exec', '-i', 'infra-postgres-1', 'psql', '-XAtq',
         '-v', 'ON_ERROR_STOP=1', '-U', 'viegym', '-d', 'viegym'],
        input=sql.encode(), capture_output=False, stdout=subprocess.PIPE,
        check=True,
    ).stdout.decode().splitlines()


def main():
    targets = query("""
        SELECT 'FOOD',id,'pho-bo' FROM foods
        WHERE name ILIKE 'Phở bò%' AND is_active AND visibility='PUBLIC' AND deleted_at IS NULL
        AND image_url IS NULL
        UNION ALL
        SELECT 'EXERCISE',id,code FROM exercises
        WHERE code IN ('push-up','plank') AND is_active AND visibility='PUBLIC'
        AND deleted_at IS NULL AND thumbnail_url IS NULL AND media_url IS NULL;
    """)
    if not targets:
        raise SystemExit('No matching public items')
    admins = query("SELECT id FROM users WHERE role='ADMIN';")
    if len(admins) != 1:
        raise SystemExit('Expected one local dev admin')
    ROOT.mkdir(parents=True, exist_ok=True)
    inserts = []
    files = {}
    for line in targets:
        kind, owner, name = line.split('|')
        for ext in (['png', 'mp4'] if kind == 'EXERCISE' else ['png']):
            filename = f'{name}.{ext}'
            data = (HERE / filename).read_bytes()
            role, media, mime = ('THUMBNAIL', 'IMAGE', 'image/png') if ext == 'png' else (
                'PRIMARY_VIDEO', 'VIDEO', 'video/mp4')
            if query(f"""SELECT 1 FROM media_objects WHERE owner_id='{owner}'
                AND owner_type='{kind}' AND role='{role}'
                AND status IN ('READY','PENDING_UPLOAD');"""):
                continue
            key = str(uuid4())
            with (ROOT / key).open('xb') as f:
                f.write(data)
            files[key] = data
            inserts.append(f"""
                INSERT INTO media_objects (owner_type,owner_id,media_type,role,sort_order,
                    original_file_name,object_key,mime_type,file_size_bytes,visibility,
                    status,upload_expires_at,uploaded_by)
                VALUES ('{kind}','{owner}','{media}','{role}',1,'{filename}','{key}',
                    '{mime}',{len(data)},'PUBLIC','READY',now(),'{admins[0]}')
                RETURNING object_key;
            """)
    keys = query('BEGIN;\n' + '\n'.join(inserts) + '\nCOMMIT;')
    if set(keys) != set(files) or any((ROOT / key).read_bytes() != files[key] for key in keys):
        raise RuntimeError('Media verification failed')
    print(f'{len(targets)} catalog items, {len(keys)} new files verified in {ROOT}')


if __name__ == '__main__':
    main()
