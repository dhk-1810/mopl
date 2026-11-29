package org.codeit.sb06.team03.mopl.service.cqrs;

import lombok.RequiredArgsConstructor;
import org.codeit.sb06.team03.mopl.client.UserGrpcClient;
import org.codeit.sb06.team03.mopl.entity.cqrs.UserReplica;
import org.codeit.sb06.team03.mopl.repository.cqrs.UserReplicaRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@RequiredArgsConstructor
@Component
public class UserReplicaWriter {

    private final UserReplicaRepository userReplicaRepository;

    @Transactional(value = "playlistTransactionManager", propagation = Propagation.REQUIRES_NEW)
    public UserReplica saveFromDto(UserGrpcClient.UserDto userDto) {
        if (userDto == null) {
            return null;
        }
        UserReplica view = UserReplica.create(userDto.id(), userDto.name(), userDto.profileImageKey());
        return userReplicaRepository.save(view);
    }
}
