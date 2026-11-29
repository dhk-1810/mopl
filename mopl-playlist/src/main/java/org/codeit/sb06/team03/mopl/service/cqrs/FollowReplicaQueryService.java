package org.codeit.sb06.team03.mopl.service.cqrs;

import lombok.RequiredArgsConstructor;
import org.codeit.sb06.team03.mopl.repository.cqrs.FollowReplicaRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.UUID;

@RequiredArgsConstructor
@Service
public class FollowReplicaQueryService {

    private final FollowReplicaRepository followReplicaRepository;

    public Set<UUID> getFollowerIds(UUID userId) {
        return followReplicaRepository.findFollowerIdsByFolloweeId(userId);
    }
}
