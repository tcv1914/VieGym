package com.viegym.backend.media;

import com.viegym.backend.TestAccounts;
import com.viegym.backend.TestcontainersConfiguration;
import com.viegym.backend.auth.SessionService;
import com.viegym.backend.auth.repository.UserRepository;
import com.sun.net.httpserver.HttpServer;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT,
    properties = {"server.address=127.0.0.1", "server.port=${media.test.port:0}"})
@Import(TestcontainersConfiguration.class)
class CatalogMediaIntegrationTests {
    @TempDir static Path directory;
    @DynamicPropertySource static void configure(DynamicPropertyRegistry registry) {
        registry.add("viegym.media.directory", directory::toString);
    }
    @Autowired JdbcTemplate db;
    @Autowired UserRepository users;
    @Autowired SessionService sessions;
    @LocalServerPort int port;
    final JsonMapper json = JsonMapper.builder().build();
    final HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    String admin, user, owner;
    static final String BASE = "/api/v1/admin/media/";

    HttpResponse<byte[]> send(String method,String path,String token,String mime,byte[] data,int expected) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port).resolve(path));
        if (token != null) builder.header("Authorization","Bearer " + token);
        if (mime != null) builder.header("Content-Type",mime);
        var result = client.send(builder.method(method, data == null ? HttpRequest.BodyPublishers.noBody()
            : HttpRequest.BodyPublishers.ofByteArray(data)).build(), HttpResponse.BodyHandlers.ofByteArray());
        assertThat(result.statusCode()).as("%s %s",method,path.split("[?]")[0]).isEqualTo(expected);
        return result;
    }

    JsonNode post(String path,String token,Object data,int expected) throws Exception {
        return json.readTree(send("POST",path,token,"application/json",json.writeValueAsBytes(data),expected).body()).path("data");
    }

    @Test void rejectsContainerSignaturesWithUnexpectedBrandsOrSizes(@TempDir Path temp) throws Exception {
        Path mp4 = temp.resolve("mp4");
        byte[] mp4Bytes = new byte[] {0,0,0,12,'f','t','y','p','m','p','4','2'};
        Files.write(mp4,mp4Bytes);
        assertThat(CatalogMedia.detect(mp4)).isEqualTo("video/mp4");

        Path fakeMp4 = temp.resolve("fake-mp4");
        Files.write(fakeMp4,new byte[] {0,0,0,12,'f','t','y','p','n','o','p','e'});
        assertThat(CatalogMedia.detect(fakeMp4)).isEmpty();

        Path webm = temp.resolve("webm");
        byte[] webmBytes = new byte[] {0x1a,0x45,(byte)0xdf,(byte)0xa3,'w','e','b','m'};
        Files.write(webm,webmBytes);
        assertThat(CatalogMedia.detect(webm)).isEqualTo("video/webm");

        Path fakeWebp = temp.resolve("fake-webp");
        Files.write(fakeWebp,new byte[] {'R','I','F','F',0,0,0,0,'W','E','B','P','V','P','8',' '});
        assertThat(CatalogMedia.detect(fakeWebp)).isEmpty();
    }

    String upload(byte[] bytes,boolean video,boolean valid) throws Exception {
        String mime = video ? "video/mp4" : "image/png";
        var init = Map.of("ownerType","EXERCISE","ownerId",owner,"role",video?"PRIMARY_VIDEO":"THUMBNAIL",
            "mediaType",video?"VIDEO":"IMAGE","originalFileName",video?"demo.mp4":"demo.png",
            "declaredMimeType",mime,"fileSizeBytes",bytes.length,"sortOrder",1,"visibility","PUBLIC");
        post(BASE+"upload-init",user,init,403);
        var ticket = post(BASE+"upload-init",admin,init,201);
        String id = ticket.get("mediaId").asString();
        String url = ticket.get("uploadUrl").asString();
        send("PUT",url+"x",null,mime,new byte[1],404);
        send("PUT",url,null,mime,bytes,204);
        var body = Map.of("fileSizeBytes",bytes.length);
        var item = post(BASE+id+"/upload-complete",admin,body,valid?200:415);
        if (valid) {
            assertThat(item.get("status").asString()).isEqualTo("READY");
            post(BASE+id+"/upload-complete",admin,body,200);
            assertThat(send("GET",item.get("accessUrl").asString(),null,null,null,200).body()).isEqualTo(bytes);
        }
        return id;
    }

    @Test void uploadViewAndRevoke() throws Exception {
        owner = db.queryForObject("select id::text from exercises where is_active and visibility='PUBLIC' limit 1",String.class);
        TestAccounts.createAdmin(db,"media-admin@example.com","Matkhau123","Admin");
        admin = TestAccounts.adminWebSession(sessions,users,"media-admin@example.com").accessToken();
        TestAccounts.signUp(db,"media-user@example.com","Matkhau123","User");
        user = post("/api/v1/auth/login",null,Map.of("email","media-user@example.com","password","Matkhau123"),200)
            .get("accessToken").asString();
        upload(new byte[128],false,false);
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(100,100,BufferedImage.TYPE_INT_RGB),"png",output);
        String image = upload(output.toByteArray(),false,true);
        String sample = System.getProperty("media.test.mp4");
        if (sample != null) upload(Files.readAllBytes(Path.of(sample)),true,true);
        var detail = json.readTree(send("GET","/api/v1/exercises/"+owner,user,null,null,200).body()).get("data");
        var files = detail.get("media");
        assertThat(files.size()).isEqualTo(sample == null ? 1 : 2);
        String url = detail.get("thumbnailUrl").asString();
        assertThat(send("GET",url,null,null,null,200).body()).isEqualTo(output.toByteArray());
        send("GET","/api/v1/media/"+image+"/access-url",user,null,null,200);
        if (sample != null) phone(files);
        db.update("update exercises set visibility='HIDDEN' where id=?::uuid",owner);
        send("GET",url,null,null,null,404);
        db.update("update exercises set visibility='PUBLIC' where id=?::uuid",owner);
        send("DELETE",BASE+image,admin,null,null,204);
        send("GET",url,null,null,null,404);
    }

    void phone(JsonNode files) throws Exception {
        var result = new CompletableFuture<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",49731),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                String path = exchange.getRequestURI().getPath();
                byte[] body = json.writeValueAsBytes(files);
                exchange.sendResponseHeaders(200,body.length);
                exchange.getResponseBody().write(body);
                if (!path.equals("/")) result.complete(path);
            }
        });
        server.start();
        System.out.println("MEDIA_DEVICE_READY");
        try {
            assertThat(result.get(180,TimeUnit.SECONDS)).isEqualTo("/pass");
        } finally {
            server.stop(0);
        }
    }
}
