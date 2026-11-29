package org.codeit.sb06.team03.mopl.service.cqrs;

import lombok.extern.slf4j.Slf4j;
import org.codeit.sb06.team03.mopl.client.UserGrpcClient;
import org.codeit.sb06.team03.mopl.entity.cqrs.UserReplica;
import org.codeit.sb06.team03.mopl.repository.UserReplicaRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;

@Slf4j
@Service
public class UserReplicaQueryService {

    private final UserReplicaRepository userReplicaRepository;
    private final UserGrpcClient userGrpcClient;
    private final TransactionTemplate writeNewTx;

    public UserReplicaQueryService(
            UserReplicaRepository userReplicaRepository,
            UserGrpcClient userGrpcClient,
            @Qualifier("contentTransactionManager") PlatformTransactionManager transactionManager
    ) {
        this.userReplicaRepository = userReplicaRepository;
        this.userGrpcClient = userGrpcClient;
        this.writeNewTx = new TransactionTemplate(transactionManager);
        this.writeNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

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
        if (distinctIds.isEmpty()) {
            return Map.of();
        }
        List<UserReplica> found = userReplicaRepository.findAllById(distinctIds);
        Map<UUID, UserReplica> resultMap = new HashMap<>();
        for (UserReplica replica : found) {
            resultMap.put(replica.getId(), replica);
        }

        List<UUID> missingIds = distinctIds.stream()
                .filter(id -> !resultMap.containsKey(id))
                .toList();

        if (!missingIds.isEmpty()) {
            for (UserReplica fetched : fetchAndSaveProfiles(missingIds)) {
                resultMap.put(fetched.getId(), fetched);
            }
        }
        return resultMap;
    }

    private List<UserReplica> fetchAndSaveProfiles(Collection<UUID> userIds) {
        List<UserGrpcClient.UserDto> userDtos = userGrpcClient.getUsersByIds(userIds);
        if (userDtos.isEmpty()) {
            return Collections.emptyList();
        }
        List<UserReplica> replicas = userDtos.stream()
                .map(this::toUserReplica)
                .toList();
        try {
            List<UserReplica> saved = writeNewTx.execute(status -> userReplicaRepository.saveAll(replicas));
            return saved != null ? saved : replicas;
        } catch (Exception e) {
            log.error("Failed to batch save replicated UserReplicas for {} userIds", userIds.size(), e);
            return replicas;
        }
    }

    private UserReplica fetchAndSaveProfile(UUID userId) {
        UserGrpcClient.UserDto userDto = userGrpcClient.getUserById(userId);
        if (userDto == null) {
            log.warn("Failed to fetch user info via gRPC for userId: {}", userId);
            return null;
        }
        UserReplica replica = toUserReplica(userDto);
        try {
            UserReplica saved = writeNewTx.execute(status -> userReplicaRepository.save(replica));
            return saved != null ? saved : replica;
        } catch (Exception e) {
            log.error("Failed to save replicated UserReplica for userId: {}", userId, e);
            return replica;
        }
    }

    private UserReplica toUserReplica(UserGrpcClient.UserDto userDto) {
        String imageKey = userDto.profileImageKey();
        if (imageKey != null && (imageKey.isBlank() || imageKey.startsWith("http://") || imageKey.startsWith("https://"))) {
            imageKey = null;
        }
        return UserReplica.create(userDto.id(), userDto.name(), imageKey);
    }
}
