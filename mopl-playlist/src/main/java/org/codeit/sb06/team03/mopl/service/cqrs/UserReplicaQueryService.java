package org.codeit.sb06.team03.mopl.service.cqrs;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.codeit.sb06.team03.mopl.client.UserGrpcClient;
import org.codeit.sb06.team03.mopl.entity.cqrs.UserReplica;
import org.codeit.sb06.team03.mopl.repository.cqrs.UserReplicaRepository;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@RequiredArgsConstructor
@Service
public class UserReplicaQueryService {

    private final UserReplicaRepository userReplicaRepository;
    private final UserGrpcClient userGrpcClient;
    private final UserReplicaWriter userReplicaWriter;

    public Map<UUID, UserReplica> getProfiles(Collection<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<UUID> distinctIds = userIds.stream().filter(Objects::nonNull).distinct().toList();
        if (distinctIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<UUID, UserReplica> result = new HashMap<>(
                userReplicaRepository.findAllById(distinctIds).stream()
                        .collect(Collectors.toMap(UserReplica::getId, Function.identity(), (a, b) -> a))
        );

        List<UUID> missingIds = distinctIds.stream()
                .filter(id -> !result.containsKey(id))
                .toList();

        if (!missingIds.isEmpty()) {
            for (UserReplica fetched : fetchAndSaveProfiles(missingIds)) {
                result.put(fetched.getId(), fetched);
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

    private List<UserReplica> fetchAndSaveProfiles(Collection<UUID> userIds) {
        List<UserGrpcClient.UserDto> userDtos = userGrpcClient.getUsersByIds(userIds);
        if (userDtos.isEmpty()) {
            return Collections.emptyList();
        }
        try {
            return userReplicaWriter.saveAllFromDtos(userDtos);
        } catch (Exception e) {
            log.error("Failed to batch save replicated UserReplicas for {} userIds", userIds.size(), e);
            return userDtos.stream()
                    .map(dto -> UserReplica.create(dto.id(), dto.name(), dto.profileImageKey()))
                    .toList();
        }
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
