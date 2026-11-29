package org.codeit.sb06.team03.mopl.profile.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.codeit.sb06.team03.mopl.client.UserGrpcClient;
import org.codeit.sb06.team03.mopl.profile.domain.ProfileReadModel;
import org.codeit.sb06.team03.mopl.profile.domain.entity.UserReplica;
import org.codeit.sb06.team03.mopl.profile.repository.UserReplicaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@RequiredArgsConstructor
@Service
@Transactional(readOnly = true)
public class ProfileQueryService {

    private final UserReplicaRepository profileRepository;
    private final UserGrpcClient userGrpcClient;

    public ProfileReadModel getProfileReadModel(UUID id) {
        if (id == null) {
            return null;
        }
        return profileRepository.findById(id)
                .map(ProfileReadModel::from)
                .orElseGet(() -> fetchProfileViaGrpc(id));
    }

    public Map<UUID, ProfileReadModel> getProfileReadModels(List<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyMap();
        }
        List<UUID> distinctIds = ids.stream().filter(Objects::nonNull).distinct().toList();
        if (distinctIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<UserReplica> list = profileRepository.findByAccountIdIn(distinctIds);
        Map<UUID, ProfileReadModel> result = list.stream()
                .map(ProfileReadModel::from)
                .collect(Collectors.toMap(
                        ProfileReadModel::userId,
                        rm -> rm,
                        (a, b) -> a,
                        HashMap::new
                ));

        List<UUID> missingIds = distinctIds.stream()
                .filter(id -> !result.containsKey(id))
                .toList();

        if (!missingIds.isEmpty()) {
            for (ProfileReadModel fetched : fetchProfilesViaGrpc(missingIds)) {
                result.put(fetched.userId(), fetched);
            }
        }
        return result;
    }

    public List<UserReplica> loadByNameContaining(String name) {
        return profileRepository.findByNameContaining(name);
    }

    private List<ProfileReadModel> fetchProfilesViaGrpc(Collection<UUID> userIds) {
        try {
            return userGrpcClient.getUsersByIds(userIds).stream()
                    .map(userDto -> new ProfileReadModel(
                            userDto.id(),
                            userDto.name(),
                            userDto.profileImageKey()
                    ))
                    .toList();
        } catch (Exception e) {
            log.error("Failed to batch fetch user profiles via gRPC for {} userIds", userIds.size(), e);
            return Collections.emptyList();
        }
    }

    private ProfileReadModel fetchProfileViaGrpc(UUID userId) {
        try {
            UserGrpcClient.UserDto userDto = userGrpcClient.getUserById(userId);
            if (userDto != null) {
                return new ProfileReadModel(
                        userDto.id(),
                        userDto.name(),
                        userDto.profileImageKey()
                );
            }
        } catch (Exception e) {
            log.error("Failed to fetch user profile via gRPC for userId: {}", userId, e);
        }
        return null;
    }
}
