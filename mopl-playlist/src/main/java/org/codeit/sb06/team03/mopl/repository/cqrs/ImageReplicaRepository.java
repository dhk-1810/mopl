package org.codeit.sb06.team03.mopl.repository.cqrs;

import org.codeit.sb06.team03.mopl.entity.cqrs.ImageReplica;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ImageReplicaRepository extends JpaRepository<ImageReplica, UUID> {
    Optional<ImageReplica> findByImageKey(String imageKey);
    List<ImageReplica> findByImageKeyIn(List<String> imageKeys);
}

