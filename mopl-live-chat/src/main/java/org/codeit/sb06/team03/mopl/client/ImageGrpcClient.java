package org.codeit.sb06.team03.mopl.client;

import lombok.extern.slf4j.Slf4j;
import net.devh.boot.grpc.client.inject.GrpcClient;
import org.codeit.sb06.team03.mopl.grpc.image.GetPresignedUrlRequest;
import org.codeit.sb06.team03.mopl.grpc.image.GetPresignedUrlResponse;
import org.codeit.sb06.team03.mopl.grpc.image.GetPresignedUrlsRequest;
import org.codeit.sb06.team03.mopl.grpc.image.GetPresignedUrlsResponse;
import org.codeit.sb06.team03.mopl.grpc.image.ImageServiceGrpc;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
public class ImageGrpcClient {

    @GrpcClient("image-service")
    private ImageServiceGrpc.ImageServiceBlockingStub imageServiceStub;

    public record ImageDto(
            String key,
            String presignedUrl,
            Instant exp
    ) {}

    public ImageDto getPresignedUrl(String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        try {
            GetPresignedUrlRequest request = GetPresignedUrlRequest.newBuilder()
                    .setKey(key)
                    .build();

            GetPresignedUrlResponse response = imageServiceStub
                    .withDeadlineAfter(2, TimeUnit.SECONDS)
                    .getPresignedUrl(request);

            return toImageDto(response);
        } catch (Exception e) {
            log.warn("Failed to fetch presigned URL via gRPC for key: {}, error: {}", key, e.getMessage());
            return null;
        }
    }

    public List<ImageDto> getPresignedUrls(Collection<String> keys) {
        if (keys == null || keys.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> validKeys = keys.stream()
                .filter(k -> k != null && !k.isBlank())
                .distinct()
                .toList();
        if (validKeys.isEmpty()) {
            return Collections.emptyList();
        }

        try {
            GetPresignedUrlsRequest request = GetPresignedUrlsRequest.newBuilder()
                    .addAllKeys(validKeys)
                    .build();

            GetPresignedUrlsResponse response = imageServiceStub
                    .withDeadlineAfter(3, TimeUnit.SECONDS)
                    .getPresignedUrls(request);

            return response.getImagesList().stream()
                    .map(this::toImageDto)
                    .toList();
        } catch (Exception e) {
            log.warn("Failed to batch fetch presigned URLs via gRPC for {} keys, error: {}", validKeys.size(), e.getMessage());
            return Collections.emptyList();
        }
    }

    private ImageDto toImageDto(GetPresignedUrlResponse response) {
        Instant exp = null;
        if (response.getExp() != null && !response.getExp().isBlank()) {
            try {
                exp = Instant.parse(response.getExp());
            } catch (Exception ignored) {}
        }

        return new ImageDto(
                response.getKey(),
                response.getPresignedUrl(),
                exp
        );
    }
}
