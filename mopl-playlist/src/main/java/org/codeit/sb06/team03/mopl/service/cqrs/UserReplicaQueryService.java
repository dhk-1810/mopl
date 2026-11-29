package org.codeit.sb06.team03.mopl.service.cqrs;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.codeit.sb06.team03.mopl.client.UserGrpcClient;
import org.codeit.sb06.team03.mopl.entity.cqrs.UserReplica;
import org.codeit.sb06.team03.mopl.repository.cqrs.UserReplicaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@RequiredArgsConstructor
@Service
@Transactional(value = "playlistTransactionManager")
public class UserReplicaQueryService {

    private final UserReplicaRepository userReplicaRepository;
    private final UserGrpcClient userGrpcClient;
    private final UserReplicaWriter userReplicaWriter;

    @Transactional(value = "playlistTransactionManager", readOnly = true)
    public Map<UUID, UserReplica> getProfiles(Collection<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<UUID, UserReplica> existing = userReplicaRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(UserReplica::getId, Function.identity()));

        Map<UUID, UserReplica> result = new HashMap<>(existing);
        for (UUID userId : userIds) {
            if (!result.containsKey(userId)) {
                UserReplica fetched = fetchAndSaveProfile(userId);
                if (fetched != null) {
                    result.put(userId, fetched);
                }
            }
        }
        return result;
    }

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
        try {
            return userReplicaWriter.saveFromDto(userDto);
        } catch (Exception e) {
            log.error("Failed to save replicated UserReplica for userId: {}", userId, e);
            return UserReplica.create(userDto.id(), userDto.name(), userDto.profileImageKey());
        }
    }
}
