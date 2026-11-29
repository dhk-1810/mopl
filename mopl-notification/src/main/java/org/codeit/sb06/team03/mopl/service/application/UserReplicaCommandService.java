package org.codeit.sb06.team03.mopl.service.application;

import lombok.RequiredArgsConstructor;
import org.codeit.sb06.team03.mopl.entity.cqrs.UserReplica;
import org.codeit.sb06.team03.mopl.repository.UserReplicaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@RequiredArgsConstructor
@Service
@Transactional(value = "notificationTransactionManager")
public class UserReplicaCommandService {

    private final UserReplicaRepository userReplicaRepository;

    public void createOrUpdateProfile(UUID userId, String name, String imageKey) {
        UserReplica userReplica = userReplicaRepository.findById(userId)
                .orElseGet(() -> UserReplica.create(userId, name, imageKey));
        userReplica.update(name, imageKey);
        userReplicaRepository.save(userReplica);
    }
}
