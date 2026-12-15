CREATE TABLE media_objects (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_type varchar(10) NOT NULL CHECK (owner_type IN ('FOOD','EXERCISE')),
    owner_id uuid NOT NULL,
    media_type varchar(8) NOT NULL CHECK (media_type IN ('IMAGE','VIDEO')),
    role varchar(20) NOT NULL CHECK (role IN ('THUMBNAIL','PRIMARY_VIDEO','GALLERY')),
    sort_order integer NOT NULL CHECK (sort_order > 0),
    original_file_name varchar(200) NOT NULL,
    object_key uuid NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    mime_type varchar(40) NOT NULL,
    file_size_bytes bigint NOT NULL CHECK (file_size_bytes > 0),
    visibility varchar(10) NOT NULL CHECK (visibility IN ('PUBLIC','PRIVATE')),
    status varchar(20) NOT NULL DEFAULT 'PENDING_UPLOAD'
        CHECK (status IN ('PENDING_UPLOAD','READY','FAILED','ORPHANED','DELETED')),
    upload_expires_at timestamptz NOT NULL,
    uploaded_by uuid NOT NULL REFERENCES users(id),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX media_active_slot ON media_objects(owner_type,owner_id,role,sort_order)
    WHERE status IN ('PENDING_UPLOAD','READY');
CREATE INDEX media_lookup ON media_objects(owner_type,owner_id,status);
CREATE UNIQUE INDEX media_singleton_role ON media_objects(owner_type, owner_id, role)
    WHERE role IN ('THUMBNAIL','PRIMARY_VIDEO') AND status IN ('PENDING_UPLOAD','READY');
