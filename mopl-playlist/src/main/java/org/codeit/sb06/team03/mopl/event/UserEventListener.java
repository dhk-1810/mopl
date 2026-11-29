package org.codeit.sb06.team03.mopl.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.codeit.sb06.team03.mopl.config.KafkaConfig;
import org.codeit.sb06.team03.mopl.entity.cqrs.UserReplica;
import org.codeit.sb06.team03.mopl.repository.cqrs.UserReplicaRepository;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Component
@RequiredArgsConstructor
public class UserEventListener {

    private final UserReplicaRepository userReplicaRepository;
    private final ObjectMapper objectMapper;

    @KafkaListener(topics = KafkaConfig.TOPIC_USER_PROFILE_EVENTS, groupId = "playlist-profile-group")
    @Transactional(value = "playlistTransactionManager")
    public void handleProfileEventsFromKafka(String payload) {
        log.info("Received ProfileKafkaEvent from Kafka in mopl-playlist: {}", payload);
        try {
            ProfileKafkaEvent event = objectMapper.readValue(payload, ProfileKafkaEvent.class);
            if ("CREATED".equals(event.eventType())) {
                UserReplica userView = UserReplica.create(event.userId(), event.name(), event.imageKey());
                userReplicaRepository.save(userView);
            } else if ("UPDATED".equals(event.eventType())) {
                UserReplica userView = userReplicaRepository.findById(event.userId())
                        .orElseGet(() -> UserReplica.create(event.userId(), event.name(), event.imageKey()));
                userView.update(event.name(), event.imageKey());
                userReplicaRepository.save(userView);
            }
        } catch (Exception e) {
            log.error("Failed to process ProfileKafkaEvent in mopl-playlist: {}", e.getMessage(), e);
        }
    }
}
