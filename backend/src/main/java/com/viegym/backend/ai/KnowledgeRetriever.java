package com.viegym.backend.ai;

import com.viegym.backend.ai.AiClient.AiCallException;
import com.viegym.backend.ai.AiClient.HistoryMessage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Truy xuất tài liệu tham khảo cho AI Coach (docs/44 §2, §3.3): nhúng câu truy vấn qua ai-service rồi chạy
 * SQL lai {@code ai/kb-hybrid-search.sql}. Gọi ngoài giao dịch. Không bao giờ ném lỗi: lỗi → danh sách rỗng
 * và một dòng cảnh báo chỉ có requestId + loại lỗi (không ghi câu hỏi).
 */
@Component
public class KnowledgeRetriever {
    private static final Logger log = LoggerFactory.getLogger(KnowledgeRetriever.class);
    /** Câu ngắn hơn ngưỡng này được ghép với câu USER trước đó (câu hỏi nối tiếp). */
    static final int SHORT_QUESTION = 60;
    /** Giới hạn số hạng tsquery: câu hỏi dài tới 2.000 ký tự không sinh truy vấn quá lớn. */
    private static final int MAX_TERMS = 64;
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");
    /** Từ dừng ngắn tiếng Việt: hư từ, đại từ nhân xưng, trợ từ hỏi — xuất hiện ở gần như mọi câu. */
    private static final Set<String> STOP_WORDS = Set.of(
        "là", "và", "của", "có", "cho", "các", "những", "được", "thì", "mà", "với", "này", "đó", "kia", "nào",
        "gì", "không", "chưa", "nên", "cần", "phải", "hay", "hoặc", "để", "khi", "nếu", "vì", "từ", "trong",
        "ra", "vào", "lên", "xuống", "rồi", "đã", "đang", "sẽ", "còn", "cũng", "vẫn", "rất", "quá", "lắm",
        "thế", "sao", "vậy", "nhé", "nhỉ", "ạ", "à", "ơi", "tôi", "mình", "em", "anh", "chị", "bạn", "ta",
        "họ", "nó", "một", "bao", "nhiêu", "mấy", "làm", "như", "ở", "về", "bị", "the", "of", "and",
        "to", "in", "is", "for");

    private final AiProperties properties;
    private final AiClient aiClient;
    private final NamedParameterJdbcTemplate jdbc;
    private final String sql;

    public KnowledgeRetriever(AiProperties properties, AiClient aiClient, NamedParameterJdbcTemplate jdbc) {
        this.properties = properties;
        this.aiClient = aiClient;
        this.jdbc = jdbc;
        try {
            this.sql = new ClassPathResource("ai/kb-hybrid-search.sql").getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Một chunk tìm được; danh sách trả về theo thứ tự liên quan, phần tử i có số tham chiếu [i + 1]. */
    public record Chunk(String id, String docTitle, String heading, String content, String sourceName,
                        String attributionNotice, double similarity) {
    }

    public List<Chunk> retrieve(UUID requestId, String queryText) {
        AiProperties.Rag rag = properties.rag();
        if (!rag.enabled() || queryText == null || queryText.isBlank()) {
            return List.of();
        }
        String stage = "embed";
        try {
            float[] embedding = aiClient.embedQuery(queryText);
            if (embedding == null || embedding.length != AiClient.EMBEDDING_DIMENSIONS) {
                throw new AiCallException(AiCallException.UPSTREAM);
            }
            stage = "search";
            MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("query_embedding", vectorLiteral(embedding))
                .addValue("query_tsquery", tsQuery(queryText))
                .addValue("allow_draft", rag.allowDraft())
                .addValue("candidate_k", rag.candidateK())
                .addValue("min_similarity", rag.minSimilarity())
                .addValue("top_k", rag.topK());
            return List.copyOf(jdbc.query(sql, params, (rs, i) -> new Chunk(rs.getString("id"),
                rs.getString("doc_title"), rs.getString("heading"), rs.getString("content"),
                rs.getString("source_name"), rs.getString("attribution_notice"), rs.getDouble("similarity"))));
        } catch (AiCallException e) {
            log.warn("RAG request {}: bỏ qua tài liệu tham khảo ({} {})", requestId, stage, e.getCode());
            return List.of();
        } catch (RuntimeException e) {
            log.warn("RAG request {}: bỏ qua tài liệu tham khảo ({} {})", requestId, stage,
                e.getClass().getSimpleName());
            return List.of();
        }
    }

    /**
     * Câu truy vấn (docs/44 §2): câu hỏi hiện tại; nếu ngắn (&lt; 60 code point) và có câu USER trước đó
     * trong lịch sử thì ghép "câu trước\ncâu hiện tại".
     */
    static String queryText(String message, List<HistoryMessage> history) {
        if (message.codePointCount(0, message.length()) >= SHORT_QUESTION) {
            return message;
        }
        for (int i = history.size() - 1; i >= 0; i--) {
            HistoryMessage m = history.get(i);
            if ("USER".equals(m.role())) {
                return m.content() + "\n" + message;
            }
        }
        return message;
    }

    /**
     * tsquery (docs/44 §3.3): từ chữ/số viết thường, bỏ từ &lt; 2 ký tự và từ dừng; OR của các cụm 2 âm tiết
     * liền nhau trong câu ({@code a <-> b}) và từng âm tiết. Không có từ nào → chuỗi rỗng (chỉ dùng vector).
     */
    static String tsQuery(String text) {
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
        List<String> words = new ArrayList<>();
        Matcher m = WORD.matcher(normalized);
        while (m.find()) {
            words.add(m.group());
        }
        Set<String> phrases = new LinkedHashSet<>();
        Set<String> singles = new LinkedHashSet<>();
        for (int i = 0; i < words.size(); i++) {
            String w = words.get(i);
            if (!keep(w)) {
                continue;
            }
            singles.add(w);
            if (i + 1 < words.size() && keep(words.get(i + 1))) {
                phrases.add(w + " <-> " + words.get(i + 1));
            }
        }
        List<String> terms = new ArrayList<>(phrases.stream().limit(MAX_TERMS / 2).toList());
        singles.stream().limit(MAX_TERMS - terms.size()).forEach(terms::add);
        return String.join(" | ", terms);
    }

    private static boolean keep(String word) {
        return word.codePointCount(0, word.length()) >= 2 && !STOP_WORDS.contains(word);
    }

    private static String vectorLiteral(float[] v) {
        StringBuilder sb = new StringBuilder(v.length * 10).append('[');
        for (int i = 0; i < v.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(v[i]);
        }
        return sb.append(']').toString();
    }
}
