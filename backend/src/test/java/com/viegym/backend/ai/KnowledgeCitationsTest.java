package com.viegym.backend.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.viegym.backend.ai.KnowledgeRetriever.Chunk;
import java.util.List;
import org.junit.jupiter.api.Test;

class KnowledgeCitationsTest {

    @Test
    void stripsMarkersWithoutSourceFooter() {
        List<Chunk> sent = List.of(
            new Chunk("a", "t", "h", "c", "WHO guidelines on physical activity (2020)", null, 0.9),
            new Chunk("b", "t", "h", "c", "WHO guidelines on physical activity (2020)", null, 0.8),
            new Chunk("c", "t", "h", "c", "Schoenfeld BJ, Ogborn D (2017) J Sports Sci", null, 0.7));
        KnowledgeCitations.Result r = KnowledgeCitations.apply("Tập 3 buổi [1, 2].\n- Mỗi hiệp 8–12 lần [3]", sent);
        assertThat(r.content()).isEqualTo("Tập 3 buổi.\n- Mỗi hiệp 8–12 lần");
        assertThat(r.cited()).containsExactlyInAnyOrder(1, 2, 3);
    }
}
