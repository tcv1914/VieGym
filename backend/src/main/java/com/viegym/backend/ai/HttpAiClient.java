package com.viegym.backend.ai;

import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

/**
 * POST {serviceUrl}/internal/chat với header X-Internal-Key. Gọi ngoài giao dịch DB (BR-AI05).
 * Log chỉ có requestId, thời lượng, kết quả — không ghi câu hỏi, context hay câu trả lời.
 */
@Component
public class HttpAiClient implements AiClient {
    private static final Logger log = LoggerFactory.getLogger(HttpAiClient.class);
    static final String KEY_HEADER = "X-Internal-Key";

    private final AiProperties properties;
    private final RestClient restClient;
    private final RestClient embedClient;
    private final RestClient generateClient;

    /** docs/45 §11.1: ai-service cắt ở 40 giây; backend chờ thêm chút để nhận lỗi có mã. */
    static final Duration GENERATE_TIMEOUT = Duration.ofSeconds(45);

    public HttpAiClient(AiProperties properties) {
        this.properties = properties;
        // HTTP/1.1: mặc định JDK thử nâng cấp h2c, uvicorn từ chối ("Unsupported upgrade request").
        HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(properties.connectTimeout()).build();
        this.restClient = restClient(http, properties.timeout());
        this.embedClient = restClient(http, properties.rag().embedTimeout());
        this.generateClient = restClient(http,
            properties.timeout().compareTo(GENERATE_TIMEOUT) > 0 ? properties.timeout() : GENERATE_TIMEOUT);
    }

    private RestClient restClient(HttpClient http, Duration readTimeout) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(readTimeout);
        return RestClient.builder().requestFactory(factory).baseUrl(properties.serviceUrl().toString()).build();
    }

    private record ServiceReply(String content, String model, Integer promptTokens, Integer completionTokens) {
    }

    private record GenerateServiceReply(JsonNode content, String model, Integer promptTokens,
                                        Integer completionTokens) {
    }

    private record EmbedReply(String model, Integer dimensions, List<float[]> vectors) {
    }

    /**
     * POST /internal/embed (docs/44 §3.1), timeout riêng {@code rag.embed-timeout}. Log không ghi câu truy vấn.
     * Mọi lỗi (kể cả sai số chiều) → {@link AiCallException}; KnowledgeRetriever bắt và bỏ qua RAG.
     */
    @Override
    public float[] embedQuery(String text) {
        String key = properties.internalKey();
        if (key == null || key.isBlank()) {
            throw new AiCallException(AiCallException.UPSTREAM);
        }
        long started = System.nanoTime();
        String outcome = "OK";
        try {
            EmbedReply reply = embedClient.post().uri("/internal/embed")
                .contentType(MediaType.APPLICATION_JSON)
                .header(KEY_HEADER, key)
                .body(Map.of("texts", List.of(text), "taskType", "RETRIEVAL_QUERY"))
                .retrieve()
                .body(EmbedReply.class);
            if (reply == null || reply.vectors() == null || reply.vectors().size() != 1
                || reply.vectors().get(0) == null || reply.vectors().get(0).length != EMBEDDING_DIMENSIONS) {
                throw new AiCallException(AiCallException.UPSTREAM);
            }
            float[] vector = reply.vectors().get(0);
            for (float v : vector) {
                if (!Float.isFinite(v)) {
                    throw new AiCallException(AiCallException.UPSTREAM);
                }
            }
            return vector;
        } catch (AiCallException e) {
            outcome = e.getCode();
            throw e;
        } catch (RestClientResponseException e) {
            String code = e.getStatusCode().value() == 504
                || e.getResponseBodyAsString().contains(AiCallException.TIMEOUT)
                ? AiCallException.TIMEOUT : AiCallException.UPSTREAM;
            outcome = code + " (HTTP " + e.getStatusCode().value() + ")";
            throw new AiCallException(code);
        } catch (ResourceAccessException e) {
            String code = hasTimeoutCause(e) ? AiCallException.TIMEOUT : AiCallException.UPSTREAM;
            outcome = code + " (" + e.getClass().getSimpleName() + ")";
            throw new AiCallException(code);
        } catch (RestClientException e) {
            outcome = AiCallException.UPSTREAM + " (" + e.getClass().getSimpleName() + ")";
            throw new AiCallException(AiCallException.UPSTREAM);
        } finally {
            log.debug("AI embed → {} trong {} ms", outcome, (System.nanoTime() - started) / 1_000_000);
        }
    }

    @Override
    public Reply chat(Call call) {
        String key = properties.internalKey();
        if (key == null || key.isBlank()) {
            log.warn("AI request {}: thiếu AI_INTERNAL_KEY, không gọi ai-service", call.requestId());
            throw new AiCallException(AiCallException.UPSTREAM);
        }
        long started = System.nanoTime();
        String outcome = "OK";
        try {
            ServiceReply reply = restClient.post().uri("/internal/chat")
                .contentType(MediaType.APPLICATION_JSON)
                .header(KEY_HEADER, key)
                .body(chatBody(call))
                .retrieve()
                .body(ServiceReply.class);
            // BR-AI08: rỗng/không hợp lệ → không lưu tin ASSISTANT.
            if (reply == null || reply.content() == null || reply.content().isBlank()) {
                throw new AiCallException(AiCallException.EMPTY);
            }
            return new Reply(reply.content().strip(), reply.model(), reply.promptTokens(), reply.completionTokens());
        } catch (AiCallException e) {
            outcome = e.getCode();
            throw e;
        } catch (RestClientResponseException e) {
            String body = e.getResponseBodyAsString();
            String code = e.getStatusCode().value() == 504 || body.contains(AiCallException.TIMEOUT)
                ? AiCallException.TIMEOUT
                : body.contains(AiCallException.EMPTY) ? AiCallException.EMPTY : AiCallException.UPSTREAM;
            outcome = code + " (HTTP " + e.getStatusCode().value() + ")";
            throw new AiCallException(code);
        } catch (ResourceAccessException e) {
            String code = hasTimeoutCause(e) ? AiCallException.TIMEOUT : AiCallException.UPSTREAM;
            outcome = code + " (" + e.getClass().getSimpleName() + ")";
            throw new AiCallException(code);
        } catch (RestClientException e) {
            outcome = AiCallException.UPSTREAM + " (" + e.getClass().getSimpleName() + ")";
            throw new AiCallException(AiCallException.UPSTREAM);
        } finally {
            log.info("AI request {} → {} trong {} ms", call.requestId(), outcome,
                (System.nanoTime() - started) / 1_000_000);
        }
    }

    /**
     * POST /internal/generate (docs/45 §11.1). Lỗi theo mã trong body như /internal/chat; log không ghi
     * context, task hay nội dung trả về.
     */
    @Override
    public GenerateReply generate(GenerateCall call) {
        String key = properties.internalKey();
        if (key == null || key.isBlank()) {
            log.warn("AI generate {}: thiếu AI_INTERNAL_KEY, không gọi ai-service", call.requestId());
            throw new AiCallException(AiCallException.UPSTREAM);
        }
        long started = System.nanoTime();
        String outcome = "OK";
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("requestId", call.requestId());
            body.put("systemPrompt", call.systemPrompt());
            body.put("context", call.context());
            body.put("task", call.task());
            body.put("responseSchema", call.responseSchema());
            GenerateServiceReply reply = generateClient.post().uri("/internal/generate")
                .contentType(MediaType.APPLICATION_JSON)
                .header(KEY_HEADER, key)
                .body(body)
                .retrieve()
                .body(GenerateServiceReply.class);
            if (reply == null || reply.content() == null || reply.content().isNull()) {
                throw new AiCallException(AiCallException.EMPTY);
            }
            if (!reply.content().isObject()) {
                throw new AiCallException(AiCallException.INVALID_JSON);
            }
            return new GenerateReply(reply.content(), reply.model(), reply.promptTokens(), reply.completionTokens());
        } catch (AiCallException e) {
            outcome = e.getCode();
            throw e;
        } catch (RestClientResponseException e) {
            String code = errorCode(e);
            outcome = code + " (HTTP " + e.getStatusCode().value() + ")";
            throw new AiCallException(code);
        } catch (ResourceAccessException e) {
            String code = hasTimeoutCause(e) ? AiCallException.TIMEOUT : AiCallException.UPSTREAM;
            outcome = code + " (" + e.getClass().getSimpleName() + ")";
            throw new AiCallException(code);
        } catch (RestClientException e) {
            outcome = AiCallException.UPSTREAM + " (" + e.getClass().getSimpleName() + ")";
            throw new AiCallException(AiCallException.UPSTREAM);
        } finally {
            log.info("AI generate {} → {} trong {} ms", call.requestId(), outcome,
                (System.nanoTime() - started) / 1_000_000);
        }
    }

    private static String errorCode(RestClientResponseException e) {
        String body = e.getResponseBodyAsString();
        if (e.getStatusCode().value() == 504 || body.contains(AiCallException.TIMEOUT)) {
            return AiCallException.TIMEOUT;
        }
        if (body.contains(AiCallException.INVALID_JSON)) {
            return AiCallException.INVALID_JSON;
        }
        return body.contains(AiCallException.EMPTY) ? AiCallException.EMPTY : AiCallException.UPSTREAM;
    }

    /** Trường {@code knowledge} chỉ có khi có tài liệu (docs/44 §3.2): không có → body y như trước RAG. */
    private static Map<String, Object> chatBody(Call call) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("requestId", call.requestId());
        body.put("systemPrompt", call.systemPrompt());
        body.put("context", call.context());
        body.put("history", call.history());
        body.put("message", call.message());
        if (!call.knowledge().isEmpty()) {
            body.put("knowledge", call.knowledge());
        }
        return body;
    }

    private static boolean hasTimeoutCause(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof HttpTimeoutException || t instanceof java.net.SocketTimeoutException) {
                return true;
            }
        }
        return false;
    }
}
