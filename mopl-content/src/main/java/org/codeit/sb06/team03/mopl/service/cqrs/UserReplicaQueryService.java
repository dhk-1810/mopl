package org.codeit.sb06.team03.mopl.service.cqrs;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.codeit.sb06.team03.mopl.client.UserGrpcClient;
import org.codeit.sb06.team03.mopl.entity.cqrs.UserReplica;
import org.codeit.sb06.team03.mopl.repository.UserReplicaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@RequiredArgsConstructor
@Service
@Transactional(value = "contentTransactionManager")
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

    public Map<UUID, UserReplica> getProfiles(Collection<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        List<UUID> distinctIds = userIds.stream().filter(Objects::nonNull).distinct().toList();
        List<UserReplica> found = userReplicaRepository.findAllById(distinctIds);
        Map<UUID, UserReplica> resultMap = new HashMap<>();
        for (UserReplica view : found) {
            resultMap.put(view.getId(), view);
        }

        for (UUID userId : distinctIds) {
            if (!resultMap.containsKey(userId)) {
                UserReplica view = fetchAndSaveProfile(userId);
                if (view != null) {
                    resultMap.put(userId, view);
                }
            }
        }
        return resultMap;
    }

    private UserReplica fetchAndSaveProfile(UUID userId) {
        UserGrpcClient.UserDto userDto = userGrpcClient.getUserById(userId);
        if (userDto == null) {
            log.warn("Failed to fetch user info via gRPC for userId: {}", userId);
            return null;
        }
        String imageKey = userDto.profileImageKey();
        if (imageKey != null && (imageKey.isBlank() || imageKey.startsWith("http://") || imageKey.startsWith("https://"))) {
            imageKey = null;
        }
        UserReplica view = UserReplica.create(userDto.id(), userDto.name(), imageKey);
        try {
            return userReplicaRepository.save(view);
        } catch (Exception e) {
            log.error("Failed to save replicated UserReplica for userId: {}", userId, e);
            return view;
        }
    }
}
