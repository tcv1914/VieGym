package com.viegym.backend.dataset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class DatasetImportMappingTest {
    @Test
    void legacyEquipmentPrefersSpecificItem() {
        assertThat(ExerciseDatasetWriter.legacyEquipment(List.of("BENCH", "BARBELL"))).isEqualTo("BARBELL");
        assertThat(ExerciseDatasetWriter.legacyEquipment(List.of("ADJUSTABLE_BENCH", "DUMBBELL"))).isEqualTo("DUMBBELL");
        assertThat(ExerciseDatasetWriter.legacyEquipment(List.of("BODYWEIGHT", "PULL_UP_BAR"))).isEqualTo("NONE");
        assertThat(ExerciseDatasetWriter.legacyEquipment(List.of("BODYWEIGHT"))).isEqualTo("NONE");
        assertThat(ExerciseDatasetWriter.legacyEquipment(List.of("EZ_BAR"))).isEqualTo("BARBELL");
        assertThat(ExerciseDatasetWriter.legacyEquipment(List.of("CABLE_MACHINE"))).isEqualTo("CABLE");
        assertThat(ExerciseDatasetWriter.legacyEquipment(List.of("SMITH_MACHINE", "BENCH"))).isEqualTo("MACHINE");
        assertThat(ExerciseDatasetWriter.legacyEquipment(List.of("KETTLEBELL"))).isEqualTo("OTHER");
        assertThat(ExerciseDatasetWriter.legacyEquipment(List.of("BENCH"))).isEqualTo("OTHER");
    }

    @Test
    void datasetsPropertyAcceptsAllOrList() {
        assertThat(DatasetImportRunner.parseDatasets("all")).containsExactly(Dataset.values());
        assertThat(DatasetImportRunner.parseDatasets("exercises, FOOD"))
            .containsExactly(Dataset.EXERCISE, Dataset.FOOD);
        assertThatThrownBy(() -> DatasetImportRunner.parseDatasets("users")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void truncateKeepsSurrogatePairsWhole() {
        assertThat(Fields.truncate("ab😀c", 3)).isEqualTo("ab");
        assertThat(Fields.truncate("abc", 3)).isEqualTo("abc");
    }
}
