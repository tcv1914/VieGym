package com.viegym.backend.exercise;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.Subselect;

/** Images eligible for the public catalog, including gallery fallback. */
@Entity
@Immutable
@Subselect("""
    select id, owner_id from media_objects
    where owner_type = 'EXERCISE' and media_type = 'IMAGE'
      and status = 'READY' and visibility = 'PUBLIC'
    """)
class ExerciseImage {
    @Id
    private UUID id;

    @Column(name = "owner_id")
    private UUID ownerId;

    protected ExerciseImage() {}
}
