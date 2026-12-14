package com.viegym.backend.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import com.viegym.backend.ai.AiClient.AiCallException;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Ánh xạ phản hồi ai-service → mã lỗi ổn định (docs/27 §4), dùng HTTP server cục bộ giả. */
class HttpAiClientTest {
    private HttpServer server;
    private final AtomicReference<String> receivedKey = new AtomicReference<>();
    private final AtomicReference<String> receivedBody = new AtomicReference<>();
    private final AtomicReference<String> receivedUpgrade = new AtomicReference<>("not-called");
    private volatile int status = 200;
    private volatile String responseBody = "{}";
    private volatile long delayMs = 0;
    private final AtomicReference<String> embedBody = new AtomicReference<>();
    private volatile String embedResponse = "{}";
    private volatile int embedStatus = 200;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/chat", exchange -> {
            receivedKey.set(exchange.getRequestHeaders().getFirst("X-Internal-Key"));
            receivedUpgrade.set(exchange.getRequestHeaders().getFirst("Upgrade"));
            receivedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            try {
                Thread.sleep(delayMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.createContext("/internal/generate", exchange -> {
            receivedKey.set(exchange.getRequestHeaders().getFirst("X-Internal-Key"));
            receivedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.createContext("/internal/embed", exchange -> {
            receivedKey.set(exchange.getRequestHeaders().getFirst("X-Internal-Key"));
            embedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            try {
                Thread.sleep(delayMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            byte[] bytes = embedResponse.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(embedStatus, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        // Nhiều luồng: request embed bị cắt vẫn đang ngủ không chặn request kế tiếp.
        server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private HttpAiClient client(String key) {
        return client(key, Duration.ofSeconds(2));
    }

    private HttpAiClient client(String key, Duration embedTimeout) {
        return new HttpAiClient(new AiProperties(true,
            URI.create("http://127.0.0.1:" + server.getAddress().getPort()), key, Duration.ofSeconds(1),
            Duration.ofMillis(500), true, 5, 50, 10, new AiProperties.Rag(true, 5, 20, 0.6, true, embedTimeout)));
    }

    private static String embedReply(int dims) {
        StringBuilder sb = new StringBuilder("{\"model\":\"gemini-embedding-001\",\"dimensions\":" + dims
            + ",\"vectors\":[[");
        for (int i = 0; i < dims; i++) {
            sb.append(i == 0 ? "1.0" : ",0.0");
        }
        return sb.append("]]}").toString();
    }

    private static AiClient.Call call() {
        AiContext ctx = new AiContext(LocalDate.of(2026, 11, 9), "Asia/Ho_Chi_Minh", "Thứ Hai",
            AiContext.Profile.MISSING, null, new AiContext.MealPlan(0, List.of(), null, null), List.of(), List.of());
        return new AiClient.Call(UUID.randomUUID(), "system", ctx,
            List.of(new AiClient.HistoryMessage("USER", "trước")), "Xin chào");
    }

    // docs/45 §11.1: /internal/generate gửi đúng hợp đồng, trả JSON object đã parse.
    @Test
    void generateSendsContractAndReturnsObject() {
        responseBody = "{\"content\":{\"summary\":\"Tốt\",\"points\":[]},\"model\":\"m\",\"promptTokens\":3,"
            + "\"completionTokens\":4}";
        AiClient.GenerateReply reply = client("secret").generate(new AiClient.GenerateCall(UUID.randomUUID(), "sys",
            java.util.Map.of("a", 1), "Làm gì đó", java.util.Map.of("type", "OBJECT")));
        assertThat(reply.content().get("summary").asString()).isEqualTo("Tốt");
        assertThat(reply.completionTokens()).isEqualTo(4);
        assertThat(receivedKey.get()).isEqualTo("secret");
        assertThat(receivedBody.get()).contains("\"systemPrompt\":\"sys\"").contains("\"task\":\"Làm gì đó\"")
            .contains("\"context\":{\"a\":1}").contains("\"responseSchema\":{\"type\":\"OBJECT\"}")
            .contains("\"requestId\"");
    }

    @Test
    void generateErrorsAreMapped() {
        AiClient.GenerateCall call = new AiClient.GenerateCall(UUID.randomUUID(), "s", java.util.Map.of(), "t",
            java.util.Map.of("type", "OBJECT"));
        status = 502;
        responseBody = "{\"code\":\"AI_INVALID_JSON\"}";
        assertThatThrownBy(() -> client("k").generate(call)).extracting("code")
            .isEqualTo(AiCallException.INVALID_JSON);
        status = 504;
        responseBody = "{\"code\":\"AI_TIMEOUT\"}";
        assertThatThrownBy(() -> client("k").generate(call)).extracting("code").isEqualTo(AiCallException.TIMEOUT);
        status = 200;
        responseBody = "{\"content\":[1,2],\"model\":\"m\"}";
        assertThatThrownBy(() -> client("k").generate(call)).extracting("code")
            .isEqualTo(AiCallException.INVALID_JSON);
        assertThatThrownBy(() -> client("").generate(call)).extracting("code").isEqualTo(AiCallException.UPSTREAM);
    }

    @Test
    void successSendsKeyAndContract() {
        responseBody = "{\"content\":\"  Chào bạn  \",\"model\":\"m\",\"promptTokens\":10,\"completionTokens\":2}";
        AiClient.Reply reply = client("secret").chat(call());
        assertThat(reply.content()).isEqualTo("Chào bạn");
        assertThat(reply.model()).isEqualTo("m");
        assertThat(receivedKey.get()).isEqualTo("secret");
        // uvicorn từ chối yêu cầu nâng cấp h2c → phải là HTTP/1.1 thuần.
        assertThat(receivedUpgrade.get()).isNull();
        assertThat(receivedBody.get()).contains("\"systemPrompt\":\"system\"").contains("\"message\":\"Xin chào\"")
            .contains("\"status\":\"MISSING\"").contains("\"history\":[{\"role\":\"USER\"")
            .doesNotContain("knowledge");
    }

    // docs/44 §3.2: có tài liệu → trường knowledge đúng hợp đồng.
    @Test
    void knowledgeIsSentOnlyWhenPresent() {
        responseBody = "{\"content\":\"ok\",\"model\":\"m\"}";
        AiClient.Call base = call();
        client("k").chat(new AiClient.Call(base.requestId(), base.systemPrompt(), base.context(), base.history(),
            base.message(), List.of(new AiClient.KnowledgeItem(1, "Tiêu đề", "WHO 2020", "Nội dung"))));
        assertThat(receivedBody.get()).contains(
            "\"knowledge\":[{\"ref\":1,\"title\":\"Tiêu đề\",\"source\":\"WHO 2020\",\"content\":\"Nội dung\"}]");
        client("k").chat(new AiClient.Call(base.requestId(), base.systemPrompt(), base.context(), base.history(),
            base.message(), List.of()));
        assertThat(receivedBody.get()).doesNotContain("knowledge");
    }

    @Test
    void embedQuerySendsContractAndReturnsVector() {
        embedResponse = embedReply(768);
        float[] v = client("secret").embedQuery("Tập cardio bao lâu?");
        assertThat(v).hasSize(768);
        assertThat(v[0]).isEqualTo(1.0f);
        assertThat(receivedKey.get()).isEqualTo("secret");
        assertThat(embedBody.get()).contains("\"texts\":[\"Tập cardio bao lâu?\"]")
            .contains("\"taskType\":\"RETRIEVAL_QUERY\"");
    }

    @Test
    void embedQueryWrongDimensionsIsUpstream() {
        embedResponse = embedReply(767);
        assertThatThrownBy(() -> client("k").embedQuery("x")).isInstanceOf(AiCallException.class)
            .extracting("code").isEqualTo(AiCallException.UPSTREAM);
        embedResponse = "{\"vectors\":[]}";
        assertThatThrownBy(() -> client("k").embedQuery("x")).extracting("code").isEqualTo(AiCallException.UPSTREAM);
        embedStatus = 502;
        embedResponse = "{\"code\":\"AI_UPSTREAM_ERROR\"}";
        assertThatThrownBy(() -> client("k").embedQuery("x")).extracting("code").isEqualTo(AiCallException.UPSTREAM);
    }

    // embed-timeout (200 ms) áp dụng riêng: trễ 350 ms vẫn dưới timeout chat (500 ms) nhưng embed bị cắt.
    @Test
    void embedQueryUsesItsOwnTimeout() {
        delayMs = 350;
        embedResponse = embedReply(768);
        assertThatThrownBy(() -> client("k", Duration.ofMillis(200)).embedQuery("x")).extracting("code")
            .isEqualTo(AiCallException.TIMEOUT);
        embedStatus = 504;
        delayMs = 0;
        embedResponse = "{\"code\":\"AI_TIMEOUT\"}";
        assertThatThrownBy(() -> client("k").embedQuery("x")).extracting("code").isEqualTo(AiCallException.TIMEOUT);
    }

    @Test
    void emptyContentIsEmptyResponse() {
        responseBody = "{\"content\":\"   \",\"model\":\"m\"}";
        assertThatThrownBy(() -> client("k").chat(call())).isInstanceOf(AiCallException.class)
            .extracting("code").isEqualTo(AiCallException.EMPTY);
    }

    @Test
    void gatewayTimeoutIsTimeout() {
        status = 504;
        responseBody = "{\"code\":\"AI_TIMEOUT\"}";
        assertThatThrownBy(() -> client("k").chat(call())).extracting("code").isEqualTo(AiCallException.TIMEOUT);
    }

    @Test
    void upstreamErrorsAreSanitized() {
        status = 502;
        responseBody = "{\"code\":\"AI_UPSTREAM_ERROR\",\"detail\":\"provider said: key=abc\"}";
        assertThatThrownBy(() -> client("k").chat(call())).isInstanceOf(AiCallException.class)
            .hasMessage(AiCallException.UPSTREAM);
        status = 401;
        assertThatThrownBy(() -> client("k").chat(call())).extracting("code").isEqualTo(AiCallException.UPSTREAM);
    }

    @Test
    void slowServiceTimesOut() {
        delayMs = 1500;
        responseBody = "{\"content\":\"muộn\"}";
        assertThatThrownBy(() -> client("k").chat(call())).extracting("code").isEqualTo(AiCallException.TIMEOUT);
    }

    @Test
    void unreachableServiceIsUpstream() {
        HttpAiClient c = client("k");
        server.stop(0);
        assertThatThrownBy(() -> c.chat(call())).extracting("code").isEqualTo(AiCallException.UPSTREAM);
    }

    @Test
    void missingKeyDoesNotCall() {
        assertThatThrownBy(() -> client(" ").chat(call())).extracting("code").isEqualTo(AiCallException.UPSTREAM);
        assertThat(receivedBody.get()).isNull();
    }
}
