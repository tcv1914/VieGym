package com.viegym.backend.ai;

import com.viegym.backend.ai.KnowledgeRetriever.Chunk;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hậu xử lý trích dẫn (docs/44 §3.3, sửa 2026-12-13): model vẫn đánh dấu [n] để hệ thống biết chunk nào được
 * dùng (cột cited), nhưng mọi [n] bị xóa khỏi câu trả lời và không thêm dòng nguồn nào, để người dùng đọc như
 * lời chuyên gia. Tổng ≤ 20.000 ký tự (CHECK của ai_messages). Không gửi chunk nào → giữ nguyên câu trả lời.
 */
final class KnowledgeCitations {
    static final int MAX_ANSWER_LENGTH = 20_000;
    /** [1], [1, 2] (1–2 chữ số, để không đụng tới số như [2024]); kèm khoảng trắng ngang ngay trước. */
    private static final Pattern CITATION = Pattern.compile("[ \\t]*\\[(\\d{1,2}(?:\\s*,\\s*\\d{1,2})*)\\]");

    record Result(String content, Set<Integer> cited) {
    }

    private KnowledgeCitations() {
    }

    static Result apply(String answer, List<Chunk> sent) {
        if (sent.isEmpty()) {
            return new Result(answer, Set.of());
        }
        Set<Integer> cited = new TreeSet<>();
        Matcher m = CITATION.matcher(answer);
        StringBuilder body = new StringBuilder();
        while (m.find()) {
            for (String part : m.group(1).split(",")) {
                int n = Integer.parseInt(part.strip());
                if (n >= 1 && n <= sent.size()) {
                    cited.add(n);
                }
            }
            m.appendReplacement(body, "");
        }
        m.appendTail(body);
        return new Result(truncate(body.toString().stripTrailing(), MAX_ANSWER_LENGTH), Set.copyOf(cited));
    }

    private static String truncate(String s, int maxCodePoints) {
        if (s.codePointCount(0, s.length()) <= maxCodePoints) {
            return s;
        }
        return s.substring(0, s.offsetByCodePoints(0, maxCodePoints));
    }
}
