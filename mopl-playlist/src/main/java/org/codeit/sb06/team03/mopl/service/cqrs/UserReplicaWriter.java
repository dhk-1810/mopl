package org.codeit.sb06.team03.mopl.service.cqrs;

import lombok.RequiredArgsConstructor;
import org.codeit.sb06.team03.mopl.client.UserGrpcClient;
import org.codeit.sb06.team03.mopl.entity.cqrs.UserReplica;
import org.codeit.sb06.team03.mopl.repository.cqrs.UserReplicaRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

@RequiredArgsConstructor
@Component
public class UserReplicaWriter {

    private final UserReplicaRepository userReplicaRepository;

    @Transactional(value = "playlistTransactionManager", propagation = Propagation.REQUIRES_NEW)
    public UserReplica saveFromDto(UserGrpcClient.UserDto userDto) {
        if (userDto == null) {
            return null;
        }
        return userReplicaRepository.save(toUserReplica(userDto));
    }

    @Transactional(value = "playlistTransactionManager", propagation = Propagation.REQUIRES_NEW)
    public List<UserReplica> saveAllFromDtos(Collection<UserGrpcClient.UserDto> userDtos) {
        if (userDtos == null || userDtos.isEmpty()) {
            return Collections.emptyList();
        }
        List<UserReplica> replicas = userDtos.stream()
                .filter(Objects::nonNull)
                .map(this::toUserReplica)
                .toList();
        if (replicas.isEmpty()) {
            return Collections.emptyList();
        }
        return userReplicaRepository.saveAll(replicas);
    }

    private UserReplica toUserReplica(UserGrpcClient.UserDto userDto) {
        return UserReplica.create(userDto.id(), userDto.name(), userDto.profileImageKey());
    }
}
