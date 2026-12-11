package com.viegym.backend.ai;

import com.viegym.backend.ai.KnowledgeRetriever.Chunk;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hậu xử lý trích dẫn (docs/44 §3.3): giữ [n] với n là số của chunk đã gửi, xóa [n] khác; có ít nhất một
 * trích dẫn hợp lệ → thêm mục "Nguồn tham khảo" (kèm attribution_notice) cuối câu trả lời. Tổng ≤ 20.000
 * ký tự (CHECK của ai_messages). Không gửi chunk nào → giữ nguyên câu trả lời như trước RAG.
 */
final class KnowledgeCitations {
    static final int MAX_ANSWER_LENGTH = 20_000;
    /** [1], [1, 2] (1–2 chữ số, để không đụng tới số như [2024]); kèm khoảng trắng ngang ngay trước. */
    private static final Pattern CITATION = Pattern.compile("([ \\t]*)\\[(\\d{1,2}(?:\\s*,\\s*\\d{1,2})*)\\]");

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
            List<String> valid = new ArrayList<>();
            for (String part : m.group(2).split(",")) {
                int n = Integer.parseInt(part.strip());
                if (n >= 1 && n <= sent.size()) {
                    cited.add(n);
                    if (!valid.contains(String.valueOf(n))) {
                        valid.add(String.valueOf(n));
                    }
                }
            }
            String replacement = valid.isEmpty() ? "" : m.group(1) + "[" + String.join(", ", valid) + "]";
            m.appendReplacement(body, Matcher.quoteReplacement(replacement));
        }
        m.appendTail(body);
        if (cited.isEmpty()) {
            return new Result(body.toString(), Set.of());
        }

        StringBuilder footer = new StringBuilder("\n\nNguồn tham khảo:");
        for (int n : cited) {
            Chunk c = sent.get(n - 1);
            footer.append("\n- [").append(n).append("] ").append(c.sourceName()).append(" — ").append(c.heading());
            if (c.attributionNotice() != null && !c.attributionNotice().isBlank()) {
                footer.append("\n  ").append(c.attributionNotice().strip());
            }
        }
        return new Result(fit(body.toString().stripTrailing(), footer.toString()), Set.copyOf(cited));
    }

    /** Cắt bớt thân câu trả lời (không cắt mục nguồn) để tổng không quá giới hạn, đếm theo code point. */
    private static String fit(String body, String footer) {
        int footerLength = footer.codePointCount(0, footer.length());
        if (footerLength >= MAX_ANSWER_LENGTH / 2) {
            // Không xảy ra với ≤ 8 nguồn bình thường; phòng hờ: bỏ mục nguồn thay vì cắt mất câu trả lời.
            return truncate(body, MAX_ANSWER_LENGTH);
        }
        int bodyLength = body.codePointCount(0, body.length());
        if (bodyLength + footerLength <= MAX_ANSWER_LENGTH) {
            return body + footer;
        }
        return truncate(body, MAX_ANSWER_LENGTH - footerLength - 1) + "…" + footer;
    }

    private static String truncate(String s, int maxCodePoints) {
        if (s.codePointCount(0, s.length()) <= maxCodePoints) {
            return s;
        }
        return s.substring(0, s.offsetByCodePoints(0, maxCodePoints));
    }
}
