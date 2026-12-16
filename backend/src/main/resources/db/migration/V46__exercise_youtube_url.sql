ALTER TABLE exercises ADD COLUMN youtube_url varchar(64);
ALTER TABLE exercises ADD CONSTRAINT exercises_youtube_url_format
    CHECK (youtube_url ~ '^https://www[.]youtube[.]com/watch[?]v=[A-Za-z0-9_-]{11}$');
