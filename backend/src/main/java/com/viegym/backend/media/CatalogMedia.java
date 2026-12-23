package com.viegym.backend.media;

import com.viegym.backend.common.exception.ApiException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import com.viegym.backend.exercise.MediaUrlResolver;

@Service
public class CatalogMedia {
    final JdbcTemplate db;
    final Clock clock;
    final Path root;
    private final byte[] secret = new byte[32];

    private final MediaUrlResolver urls;

    public CatalogMedia(JdbcTemplate db, Clock clock, MediaUrlResolver urls,
                        @Value("${viegym.media.directory:.viegym-media}") String directory) {
        this.urls = urls;
        this.db = db;
        this.clock = clock;
        root = Path.of(directory).toAbsolutePath().normalize();
        new SecureRandom().nextBytes(secret);
    }

    record Row(UUID id, UUID owner, String type, String kind, String role, int position, UUID key,
               String mime, long size, String status, Instant expires, UUID uploader, String visibility) {}
    public record Item(UUID mediaId, String mediaType, String role, int sortOrder, String mimeType,
                       String status, String accessUrl, Instant expiresAt) {}

    static final RowMapper<Row> ROW = (r,i) -> new Row(r.getObject("id", UUID.class),
        r.getObject("owner_id", UUID.class), r.getString("owner_type"), r.getString("media_type"),
        r.getString("role"), r.getInt("sort_order"), r.getObject("object_key", UUID.class),
        r.getString("mime_type"), r.getLong("file_size_bytes"), r.getString("status"),
        r.getTimestamp("upload_expires_at").toInstant(), r.getObject("uploaded_by", UUID.class),
        r.getString("visibility"));

    static ApiException missing() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy tệp hoặc nội dung");
    }

    void owner(String type, UUID id, boolean admin) {
        String table = switch (type) {
            case "EXERCISE" -> "exercises";
            case "FOOD" -> "foods";
            default -> throw ApiException.validation("ownerType", "Loại nội dung không hợp lệ");
        };
        String sql = "SELECT id FROM " + table + " WHERE id=? AND deleted_at IS NULL"
            + (admin ? "" : " AND is_active AND visibility='PUBLIC'");
        if (db.queryForList(sql, UUID.class, id).isEmpty()) throw missing();
    }

    Row row(UUID id, boolean lock) {
        return db.query("SELECT * FROM media_objects WHERE id=?" + (lock ? " FOR UPDATE" : ""), ROW, id)
            .stream().findFirst().orElseThrow(CatalogMedia::missing);
    }

    Row readable(UUID id, boolean admin) {
        Row r = row(id, false);
        if (!r.status.equals("READY") || (!admin && !r.visibility.equals("PUBLIC"))) throw missing();
        owner(r.type, r.owner, admin);
        return r;
    }

    String signature(UUID id, String purpose, long until) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal((id + ":" + purpose + ":" + until)
                .getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    String url(UUID id, String purpose, Instant expiry) {
        long until = expiry.getEpochSecond();
        return "/media/" + purpose + "/" + id + "?until=" + until + "&sig=" + signature(id, purpose, until);
    }

    void verify(UUID id, String purpose, long until, String sig) {
        if (!MessageDigest.isEqual(signature(id, purpose, until).getBytes(StandardCharsets.US_ASCII),
                sig.getBytes(StandardCharsets.US_ASCII))) throw missing();
        if (until <= clock.instant().getEpochSecond()) {
            throw new ApiException(HttpStatus.GONE, purpose.equals("upload") ? "UPLOAD_EXPIRED" : "URL_EXPIRED",
                "Liên kết đã hết hạn");
        }
    }

    Item item(Row r, boolean admin) {
        Instant expiry = clock.instant().plusSeconds(600);
        String path = url(r.id, admin ? "preview" : "view", expiry);
        String access = admin ? path : urls.resolve(path.substring("/media/".length()));
        return new Item(r.id, r.kind, r.role, r.position, r.mime, r.status, access, expiry);
    }

    // Callers have already filtered catalog visibility. Fetch all media for a page in one query.
    public Map<UUID,List<Item>> page(String type, List<UUID> ids, boolean admin) {
        if (ids.isEmpty()) return Map.of();
        String sql = "SELECT * FROM media_objects WHERE status='READY' AND owner_type=? AND owner_id IN ("
            + String.join(",", Collections.nCopies(ids.size(), "?")) + ")"
            + (admin ? "" : " AND visibility='PUBLIC'")
            + " ORDER BY CASE role WHEN 'THUMBNAIL' THEN 0 WHEN 'PRIMARY_VIDEO' THEN 1 ELSE 2 END, sort_order";
        List<Object> args = new ArrayList<>();
        args.add(type);
        args.addAll(ids);
        return db.query(sql, ROW, args.toArray()).stream().collect(Collectors.groupingBy(Row::owner,
            Collectors.mapping(r -> item(r, admin), Collectors.toList())));
    }

    /**
     * exerciseId → URL ảnh: ảnh media READY trước, không có thì {@code thumbnail_url} cũ (đã resolve).
     * {@code legacyThumbs}: exerciseId → thumbnail_url thô (giá trị null được). Không có ảnh nào thì vắng khóa.
     */
    public Map<UUID, String> exerciseImages(Map<UUID, String> legacyThumbs) {
        Map<UUID, String> images = new HashMap<>();
        if (legacyThumbs.isEmpty()) return images;
        var byOwner = page("EXERCISE", new ArrayList<>(legacyThumbs.keySet()), false);
        legacyThumbs.forEach((id, raw) -> {
            String url = image(byOwner.getOrDefault(id, List.of()), urls.resolve(raw));
            if (url != null) images.put(id, url);
        });
        return images;
    }

    public Map<UUID, String> foodImages(List<UUID> ids) {
        Map<UUID, String> images = new HashMap<>();
        page("FOOD", ids, false).forEach((id, files) -> {
            String url = image(files, null);
            if (url != null) images.put(id, url);
        });
        return images;
    }

    public static String image(List<Item> items, String fallback) {
        return items.stream().filter(i -> i.mediaType.equals("IMAGE")).map(Item::accessUrl).findFirst().orElse(fallback);
    }

    // Inspect container bytes, never infer type from the client-provided name alone.
    static String detect(Path file) throws IOException {
        byte[] bytes;
        try (var stream = Files.newInputStream(file)) {
            bytes = stream.readNBytes(4096);
        }
        long fileSize = Files.size(file);
        if (bytes.length >= 12) {
            String header = new String(bytes, StandardCharsets.ISO_8859_1);
            if (header.startsWith("RIFF", 0) && header.startsWith("WEBP", 8)
                    && Set.of("VP8 ", "VP8L", "VP8X").contains(header.substring(12, Math.min(16, bytes.length)))) {
                int riffSize = Integer.reverseBytes(java.nio.ByteBuffer.wrap(bytes, 4, 4).getInt());
                if (riffSize + 8 == fileSize) return "image/webp";
            }
        }
        if (bytes.length >= 12) {
            String ftyp = new String(bytes, 4, 4, StandardCharsets.ISO_8859_1);
            int boxSize = java.nio.ByteBuffer.wrap(bytes, 0, 4).getInt();
            if ("ftyp".equals(ftyp) && boxSize >= 8 && boxSize <= fileSize) {
                String brand = new String(bytes, 8, 4, StandardCharsets.ISO_8859_1);
                if (Set.of("isom","iso2","iso3","iso4","iso5","iso6","mp41","mp42","avc1","M4V ","M4A ","dash")
                        .contains(brand)) return "video/mp4";
            }
        }
        if (bytes.length >= 4
                && HexFormat.of().formatHex(bytes, 0, 4).equals("1a45dfa3")
                && new String(bytes, 0, bytes.length, StandardCharsets.ISO_8859_1).contains("webm")) {
            return "video/webm";
        }
        try (var input = new javax.imageio.stream.FileImageInputStream(file.toFile())) {
            var readers = javax.imageio.ImageIO.getImageReaders(input);
            if (!readers.hasNext()) return "";
            var reader = readers.next();
            try {
                reader.setInput(input);
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!Set.of("jpeg","png").contains(format) || (long)reader.getWidth(0)*reader.getHeight(0)>25000000) return "";
                reader.read(0);
                return "image/" + format;
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException invalid) {
            return "";
        }
    }
}
