package org.codeit.sb06.team03.mopl.service.cqrs;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.codeit.sb06.team03.mopl.client.UserGrpcClient;
import org.codeit.sb06.team03.mopl.entity.cqrs.UserReplica;
import org.codeit.sb06.team03.mopl.repository.UserReplicaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Slf4j
@RequiredArgsConstructor
@Service
@Transactional(value = "notificationTransactionManager")
public class UserReplicaQueryService {

    private final UserReplicaRepository userReplicaRepository;
    private final UserGrpcClient userGrpcClient;

    public UserReplica getProfile(UUID userId) {
        if (userId == null) {
            return null;
        }
        return userReplicaRepository.findById(userId)
                .orElseGet(() -> fetchAndSaveProfile(userId));
    }

    private UserReplica fetchAndSaveProfile(UUID userId) {
        UserGrpcClient.UserDto userDto = userGrpcClient.getUserById(userId);
        if (userDto == null) {
            log.warn("Failed to fetch user info via gRPC for userId: {}", userId);
            return null;
        }
        UserReplica replica = UserReplica.create(userDto.id(), userDto.name(), userDto.profileImageKey());
        try {
            return userReplicaRepository.save(replica);
        } catch (Exception e) {
            log.error("Failed to save replicated UserReplica in notification for userId: {}", userId, e);
            return replica;
        }
    }
}
