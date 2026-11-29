package org.codeit.sb06.team03.mopl.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.codeit.sb06.team03.mopl.config.KafkaConfig;
import org.codeit.sb06.team03.mopl.entity.ImageReplica;
import org.codeit.sb06.team03.mopl.repository.ImageReplicaRepository;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Component
@RequiredArgsConstructor
public class ImageReplicaEventListener {

    private final ImageReplicaRepository imageReplicaRepository;
    private final ObjectMapper objectMapper;

    @KafkaListener(topics = KafkaConfig.TOPIC_IMAGE_PRESIGNED_URL_EVENTS, groupId = "dm-image-group")
    @Transactional(value = "dmTransactionManager")
    public void handleImagePresignedUrlCreated(String payload) {
        log.info("Received ImagePresignedUrlKafkaEvent via Kafka in mopl-dm: {}", payload);
        try {
            ImagePresignedUrlKafkaEvent event = objectMapper.readValue(payload, ImagePresignedUrlKafkaEvent.class);
            ImageReplica imageView = imageReplicaRepository.findByImageKey(event.key())
                    .orElseGet(() -> ImageReplica.create(event.key(), event.presignedUrl(), event.exp()));

            imageView.update(event.presignedUrl(), event.exp());
            imageReplicaRepository.save(imageView);
            log.info("Successfully updated ImageReplica for key: {} in mopl-dm", event.key());
        } catch (Exception e) {
            log.error("Failed to handle ImagePresignedUrlKafkaEvent in mopl-dm for payload: {}", payload, e);
            throw new RuntimeException("Failed to update ImageReplica in mopl-dm", e);
        }
    }
}
