package org.codeit.sb06.team03.mopl.profile.repository;

import org.codeit.sb06.team03.mopl.profile.domain.entity.UserReplica;
import org.springframework.stereotype.Repository;

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class UserReplicaRepository {
    public Optional<UserReplica> findById(UUID id) {
        return Optional.empty();
    }

    public List<UserReplica> findByAccountIdIn(List<UUID> accountIds) {
        return Collections.emptyList();
    }

    public List<UserReplica> findByNameContaining(String name) {
        return Collections.emptyList();
    }
}
