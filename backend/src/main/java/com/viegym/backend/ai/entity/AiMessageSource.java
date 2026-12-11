package com.viegym.backend.ai.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.io.Serializable;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/** Chunk đã đưa vào prompt cho một câu trả lời (docs/44 §3.3); chỉ ghi, không sửa. */
@Entity
@Table(name = "ai_message_sources")
@IdClass(AiMessageSource.Key.class)
public class AiMessageSource implements Persistable<AiMessageSource.Key> {
    public record Key(UUID messageId, String chunkId) implements Serializable {
        public Key() {
            this(null, null);
        }
    }

    @Id
    @Column(name = "message_id", nullable = false, updatable = false)
    private UUID messageId;

    @Id
    @Column(name = "chunk_id", nullable = false, updatable = false, length = 200)
    private String chunkId;

    @Column(nullable = false, updatable = false)
    private short rank;

    @Column(updatable = false)
    private Float similarity;

    @Column(nullable = false, updatable = false)
    private boolean cited;

    @Transient
    private boolean persisted;

    protected AiMessageSource() {
    }

    public AiMessageSource(UUID messageId, String chunkId, int rank, double similarity, boolean cited) {
        this.messageId = messageId;
        this.chunkId = chunkId;
        this.rank = (short) rank;
        this.similarity = (float) similarity;
        this.cited = cited;
    }

    @Override
    public Key getId() {
        return new Key(messageId, chunkId);
    }

    /** Luôn là hàng mới khi lưu: save() gọi persist, không SELECT trước như merge. */
    @Override
    public boolean isNew() {
        return !persisted;
    }

    @jakarta.persistence.PostLoad
    @jakarta.persistence.PostPersist
    void markPersisted() {
        persisted = true;
    }

    public UUID getMessageId() {
        return messageId;
    }

    public String getChunkId() {
        return chunkId;
    }

    public int getRank() {
        return rank;
    }

    public Float getSimilarity() {
        return similarity;
    }

    public boolean isCited() {
        return cited;
    }
}
