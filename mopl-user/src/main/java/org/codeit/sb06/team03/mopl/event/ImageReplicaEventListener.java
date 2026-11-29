package org.codeit.sb06.team03.mopl.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.codeit.sb06.team03.mopl.config.KafkaConfig;
import org.codeit.sb06.team03.mopl.entity.cqrs.ImageReplica;
import org.codeit.sb06.team03.mopl.repository.cqrs.ImageReplicaRepository;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Component
@RequiredArgsConstructor
public class ImageReplicaEventListener {

    private final ImageReplicaRepository imageReplicaRepository;
    private final ObjectMapper objectMapper;

    @KafkaListener(topics = KafkaConfig.TOPIC_IMAGE_PRESIGNED_URL_EVENTS, groupId = "user-image-group")
    @Transactional(value = "userTransactionManager")
    public void handleImagePresignedUrlCreated(String payload) {
        log.info("Received ImagePresignedUrlKafkaEvent via Kafka in mopl-user: {}", payload);
        try {
            ImagePresignedUrlKafkaEvent event = objectMapper.readValue(payload, ImagePresignedUrlKafkaEvent.class);
            ImageReplica imageReplica = imageReplicaRepository.findByImageKey(event.key())
                    .orElseGet(() -> ImageReplica.create(event.key(), event.presignedUrl(), event.exp()));

            imageReplica.update(event.presignedUrl(), event.exp());
            imageReplicaRepository.save(imageReplica);
            log.info("Successfully updated ImageReplica for key: {}", event.key());
        } catch (Exception e) {
            log.error("Failed to handle ImagePresignedUrlKafkaEvent for payload: {}", payload, e);
            throw new RuntimeException("Failed to update ImageReplica", e);
        }
    }
}
