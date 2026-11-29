package org.codeit.sb06.team03.mopl.repository.cqrs;

import org.codeit.sb06.team03.mopl.entity.cqrs.ContentReplica;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.UUID;

public interface ContentReplicaRepository extends JpaRepository<ContentReplica, UUID> {

    @Modifying
    @Query("UPDATE ContentReplica v SET v.deletedAt = NULL WHERE v.id = :id")
    void restoreById(@Param("id") UUID id);

    @Modifying
    @Query("DELETE FROM ContentReplica v WHERE v.deletedAt IS NOT NULL AND v.deletedAt < :threshold")
    int purgeDeletedBefore(@Param("threshold") Instant threshold);
}
