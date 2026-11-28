package org.codeit.sb06.team03.mopl.repository;

import org.codeit.sb06.team03.mopl.entity.Follow;
import org.codeit.sb06.team03.mopl.entity.FollowId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface FollowRepository extends JpaRepository<Follow, FollowId> {

    long countByIdFolloweeId(UUID followeeId);

    long deleteByIdFolloweeIdAndIdFollowerId(UUID followeeId, UUID followerId);
}
