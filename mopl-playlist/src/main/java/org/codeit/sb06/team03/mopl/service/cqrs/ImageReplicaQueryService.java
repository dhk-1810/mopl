package org.codeit.sb06.team03.mopl.service.cqrs;

import lombok.extern.slf4j.Slf4j;
import org.codeit.sb06.team03.mopl.client.ImageGrpcClient;
import org.codeit.sb06.team03.mopl.entity.cqrs.ImageReplica;
import org.codeit.sb06.team03.mopl.repository.cqrs.ImageReplicaRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
public class ImageReplicaQueryService {

    private final ImageReplicaRepository imageReplicaRepository;
    private final ImageGrpcClient imageGrpcClient;
    private final TransactionTemplate writeNewTx;

    public ImageReplicaQueryService(
            ImageReplicaRepository imageReplicaRepository,
            ImageGrpcClient imageGrpcClient,
            @Qualifier("playlistTransactionManager") PlatformTransactionManager transactionManager
    ) {
        this.imageReplicaRepository = imageReplicaRepository;
        this.imageGrpcClient = imageGrpcClient;
        this.writeNewTx = new TransactionTemplate(transactionManager);
        this.writeNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public String getPresignedUrl(String imageKey) {
        if (imageKey == null || imageKey.isBlank()) {
            return null;
        }
        if (imageKey.startsWith("http://") || imageKey.startsWith("https://")) {
            return imageKey;
        }

        Optional<ImageReplica> optionalReplica = imageReplicaRepository.findByImageKey(imageKey);
        if (optionalReplica.isPresent()) {
            ImageReplica replica = optionalReplica.get();
            if (!replica.isExpired() && replica.getPresignedUrl() != null && !replica.getPresignedUrl().isBlank()) {
                return replica.getPresignedUrl();
            }
        }

        return fetchAndSavePresignedUrl(imageKey, optionalReplica.orElse(null));
    }

    private String fetchAndSavePresignedUrl(String imageKey, ImageReplica existing) {
        ImageGrpcClient.ImageDto imageDto = imageGrpcClient.getPresignedUrl(imageKey);
        if (imageDto == null || imageDto.presignedUrl() == null || imageDto.presignedUrl().isBlank()) {
            return existing != null ? existing.getPresignedUrl() : imageKey;
        }

        try {
            writeNewTx.executeWithoutResult(status -> {
                if (existing != null) {
                    existing.update(imageDto.presignedUrl(), imageDto.exp());
                    imageReplicaRepository.save(existing);
                } else {
                    ImageReplica newReplica = ImageReplica.create(imageKey, imageDto.presignedUrl(), imageDto.exp());
                    imageReplicaRepository.save(newReplica);
                }
            });
        } catch (Exception e) {
            log.warn("Failed to cache replicated ImageReplica for key: {}, error: {}", imageKey, e.getMessage());
        }

        return imageDto.presignedUrl();
    }

    public Map<String, String> getPresignedUrls(List<String> imageKeys) {
        if (imageKeys == null || imageKeys.isEmpty()) {
            return Map.of();
        }
        Set<String> distinctKeys = imageKeys.stream()
                .filter(key -> key != null && !key.isBlank())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (distinctKeys.isEmpty()) {
            return Map.of();
        }

        Map<String, String> result = new HashMap<>();
        List<String> lookupKeys = new ArrayList<>();
        for (String key : distinctKeys) {
            if (key.startsWith("http://") || key.startsWith("https://")) {
                result.put(key, key);
            } else {
                lookupKeys.add(key);
            }
        }

        if (lookupKeys.isEmpty()) {
            return result;
        }

        Map<String, ImageReplica> replicaMap = imageReplicaRepository.findByImageKeyIn(lookupKeys).stream()
                .collect(Collectors.toMap(
                        ImageReplica::getImageKey,
                        v -> v,
                        (existing, replacement) -> existing
                ));

        List<String> missingKeys = new ArrayList<>();
        for (String key : lookupKeys) {
            ImageReplica replica = replicaMap.get(key);
            if (replica != null && !replica.isExpired() && replica.getPresignedUrl() != null && !replica.getPresignedUrl().isBlank()) {
                result.put(key, replica.getPresignedUrl());
            } else {
                missingKeys.add(key);
            }
        }

        if (!missingKeys.isEmpty()) {
            List<ImageGrpcClient.ImageDto> fetchedDtos = imageGrpcClient.getPresignedUrls(missingKeys);
            List<ImageReplica> toSave = new ArrayList<>();

            for (ImageGrpcClient.ImageDto dto : fetchedDtos) {
                if (dto.key() == null || dto.presignedUrl() == null || dto.presignedUrl().isBlank()) {
                    continue;
                }
                result.put(dto.key(), dto.presignedUrl());
                ImageReplica existing = replicaMap.get(dto.key());
                if (existing != null) {
                    existing.update(dto.presignedUrl(), dto.exp());
                    toSave.add(existing);
                } else {
                    toSave.add(ImageReplica.create(dto.key(), dto.presignedUrl(), dto.exp()));
                }
            }

            if (!toSave.isEmpty()) {
                try {
                    writeNewTx.executeWithoutResult(status -> imageReplicaRepository.saveAll(toSave));
                } catch (Exception e) {
                    log.warn("Failed to batch cache {} replicated ImageReplicas, error: {}", toSave.size(), e.getMessage());
                }
            }

            for (String key : missingKeys) {
                if (!result.containsKey(key)) {
                    ImageReplica existing = replicaMap.get(key);
                    result.put(key, existing != null && existing.getPresignedUrl() != null ? existing.getPresignedUrl() : key);
                }
            }
        }

        return result;
    }
}
