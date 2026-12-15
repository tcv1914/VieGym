package com.viegym.backend.media;

import com.viegym.backend.auth.entity.UserRole;
import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.common.security.AuthenticatedUser;
import com.viegym.backend.media.CatalogMedia.Row;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
public class MediaController {
    private static final String API = "/api/v1/media";
    private static final String ADMIN = "/api/v1/admin/media";
    private static final Map<String,String> TYPES = Map.of("jpg","image/jpeg","jpeg","image/jpeg",
        "png","image/png","webp","image/webp","mp4","video/mp4","webm","video/webm");
    private final CatalogMedia media;

    public MediaController(CatalogMedia media) {
        this.media = media;
    }

    public record Init(String ownerType, UUID ownerId, String mediaType, String role, int sortOrder,
                       String originalFileName, String declaredMimeType, long fileSizeBytes, String visibility) {}
    public record Complete(long fileSizeBytes) {}

    private static ApiException sizeError() {
        return new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "MEDIA_SIZE_EXCEEDED", "Kích thước tệp không hợp lệ");
    }

    private static ApiException mimeError() {
        return new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "MEDIA_MIME_MISMATCH",
            "Nội dung tệp không khớp định dạng khai báo");
    }

    @GetMapping(ADMIN)
    public Map<String,?> list(@RequestParam String ownerType, @RequestParam UUID ownerId) {
        media.owner(ownerType, ownerId, true);
        return Map.of("items", media.page(ownerType, List.of(ownerId), true).getOrDefault(ownerId,List.of()));
    }

    @PostMapping({API+"/upload-init",ADMIN+"/upload-init"})
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String,?> init(@AuthenticationPrincipal AuthenticatedUser user, @RequestBody Init body) {
        if (body.ownerId == null || body.ownerType == null || body.sortOrder <= 0
                || !List.of("PUBLIC","PRIVATE").contains(Objects.toString(body.visibility,""))) {
            throw ApiException.validation("ownerId","Kiểm tra nội dung, thứ tự và quyền hiển thị");
        }
        media.owner(body.ownerType,body.ownerId,true);
        boolean video = "VIDEO".equals(body.mediaType);
        String name = Objects.toString(body.originalFileName,"").replaceAll("[\\p{Cntrl}/\\\\]","_").strip();
        String mime = TYPES.get(name.substring(name.lastIndexOf('.')+1).toLowerCase(Locale.ROOT));
        if (name.length()>200 || name.lastIndexOf('.')<1 || mime==null
                || !(video ? body.ownerType.equals("EXERCISE") && "PRIMARY_VIDEO".equals(body.role)
                    : "IMAGE".equals(body.mediaType) && ("THUMBNAIL".equals(body.role) || "GALLERY".equals(body.role)))
                || !mime.startsWith(video ? "video/" : "image/")) {
            throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "MEDIA_TYPE_NOT_SUPPORTED",
                "Định dạng hoặc vị trí hiển thị không được hỗ trợ");
        }
        if (!mime.equals(body.declaredMimeType)) throw mimeError();
        long max = (video ? 50 : 5) * 1024L * 1024;
        if (body.fileSizeBytes<=0 || body.fileSizeBytes>max) throw sizeError();
        Instant expiry = media.clock.instant().plusSeconds(300);
        media.db.update("""
            UPDATE media_objects SET status='ORPHANED',updated_at=now() WHERE status='PENDING_UPLOAD'
              AND owner_type=? AND owner_id=? AND upload_expires_at<=?
            """,body.ownerType,body.ownerId,java.sql.Timestamp.from(media.clock.instant()));
        UUID id = media.db.query("""
            INSERT INTO media_objects(owner_type,owner_id,media_type,role,sort_order,original_file_name,
                mime_type,file_size_bytes,visibility,upload_expires_at,uploaded_by)
            VALUES(?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT DO NOTHING RETURNING id
            """,(rs,i)->rs.getObject(1,UUID.class),body.ownerType,body.ownerId,body.mediaType,body.role,
            body.sortOrder,name,mime,body.fileSizeBytes,body.visibility,java.sql.Timestamp.from(expiry),user.userId())
            .stream().findFirst().orElseThrow(()->new ApiException(HttpStatus.CONFLICT,"MEDIA_SLOT_TAKEN",
                "Vị trí đã có tệp hoặc đang tải lên"));
        var allowed = TYPES.values().stream().filter(t->t.startsWith(video?"video/":"image/")).distinct().sorted().toList();
        return Map.of("mediaId",id,"status","PENDING_UPLOAD","method","PUT","expiresAt",expiry,
            "requiredHeaders",Map.of("Content-Type",mime),"uploadUrl",media.url(id,"upload",expiry),
            "constraints",Map.of("maxSizeBytes",max,"allowedMimeTypes",allowed));
    }

    private void pending(Row r) {
        if (!r.status().equals("PENDING_UPLOAD")) throw CatalogMedia.missing();
        if (!r.expires().isAfter(media.clock.instant())) {
            status(r,"ORPHANED");
            throw new ApiException(HttpStatus.GONE,"UPLOAD_EXPIRED","Đã hết hạn tải lên");
        }
        media.owner(r.type(),r.owner(),true);
    }

    private void status(Row r, String state) {
        media.db.update("UPDATE media_objects SET status=?, updated_at=now() WHERE id=?",state,r.id());
    }

    @PutMapping("/media/upload/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional(noRollbackFor=ApiException.class)
    public void upload(@PathVariable UUID id, @RequestParam long until, @RequestParam String sig,
                       HttpServletRequest request) throws IOException {
        media.verify(id,"upload",until,sig);
        Row r = media.row(id,true);
        pending(r);
        if (!r.mime().equals(request.getContentType())) throw mimeError();
        if (request.getContentLengthLong()!=r.size()) throw sizeError();
        Files.createDirectories(media.root);
        Path temp = Files.createTempFile(media.root,"put-", ".tmp");
        try {
            try (var out = Files.newOutputStream(temp)) {
                var input = request.getInputStream();
                byte[] buffer = new byte[65536];
                long count = 0;
                for (int n; (n=input.read(buffer))!=-1;) {
                    count += n;
                    if (count>r.size()) throw sizeError();
                    out.write(buffer,0,n);
                }
                if (count!=r.size()) throw sizeError();
            }
            Files.move(temp,media.root.resolve(r.key().toString()),StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    @PostMapping({API+"/{id}/upload-complete",ADMIN+"/{id}/upload-complete"})
    @Transactional(noRollbackFor=ApiException.class)
    public CatalogMedia.Item complete(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
                                      @RequestBody Complete body) throws IOException {
        Row r = media.row(id,true);
        if (!r.uploader().equals(user.userId())) throw CatalogMedia.missing();
        if (r.status().equals("READY")) return media.item(media.readable(id,true),true);
        pending(r);
        Path path = media.root.resolve(r.key().toString());
        if (!Files.isRegularFile(path)) throw new ApiException(HttpStatus.CONFLICT,"UPLOAD_NOT_COMPLETED",
            "Chưa nhận được tệp");
        if (body.fileSizeBytes!=r.size() || Files.size(path)!=r.size()) {
            status(r,"FAILED");
            throw sizeError();
        }
        if (!r.mime().equals(CatalogMedia.detect(path))) {
            status(r,"FAILED");
            throw mimeError();
        }
        status(r,"READY");
        return media.item(media.row(id,false),true);
    }

    @GetMapping({API+"/{id}/access-url",ADMIN+"/{id}/access-url"})
    public Map<String,?> access(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        boolean admin = user.role()==UserRole.ADMIN;
        var item = media.item(media.readable(id,admin),admin);
        return Map.of("url",item.accessUrl(),"mimeType",item.mimeType(),"expiresAt",item.expiresAt());
    }

    @GetMapping("/media/{purpose:view|preview}/{id}")
    public ResponseEntity<FileSystemResource> read(@PathVariable UUID id, @PathVariable String purpose,
                                                   @RequestParam long until, @RequestParam String sig) {
        media.verify(id,purpose,until,sig);
        Row r = media.readable(id,purpose.equals("preview"));
        var file = new FileSystemResource(media.root.resolve(r.key().toString()));
        if (!file.isReadable()) throw CatalogMedia.missing();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .contentType(MediaType.parseMediaType(r.mime())).body(file);
    }

    @DeleteMapping({API+"/{id}",ADMIN+"/{id}"})
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void remove(@PathVariable UUID id) {
        Row r = media.row(id,true);
        status(r,"ORPHANED");
    }
}
