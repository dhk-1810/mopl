package org.codeit.sb06.team03.mopl.grpc;

import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.devh.boot.grpc.server.service.GrpcService;
import org.codeit.sb06.team03.mopl.entity.User;
import org.codeit.sb06.team03.mopl.grpc.user.GetUserRequest;
import org.codeit.sb06.team03.mopl.grpc.user.UserResponse;
import org.codeit.sb06.team03.mopl.grpc.user.UserServiceGrpc;
import org.codeit.sb06.team03.mopl.service.UserService;

import java.util.UUID;

@Slf4j
@GrpcService
@RequiredArgsConstructor
public class UserGrpcService extends UserServiceGrpc.UserServiceImplBase {

    private final UserService userService;

    @Override
    public void getUser(GetUserRequest request, StreamObserver<UserResponse> responseObserver) {
        try {
            UUID userId = UUID.fromString(request.getUserId());
            User user = userService.getById(userId);

            UserResponse response = UserResponse.newBuilder()
                    .setId(user.getId().toString())
                    .setEmail(user.getEmail() != null ? user.getEmail() : "")
                    .setName(user.getName() != null ? user.getName() : "")
                    .setProfileImageKey(user.getImageKey() != null ? user.getImageKey() : "")
                    .setRole(user.getRole() != null ? user.getRole().name() : "")
                    .setLocked(user.isLocked())
                    .setCreatedAt(user.getCreatedAt() != null ? user.getCreatedAt().toString() : "")
                    .build();

            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (IllegalArgumentException e) {
            log.warn("Invalid userId format: {}", request.getUserId());
            responseObserver.onError(Status.INVALID_ARGUMENT.withDescription("Invalid userId format").asRuntimeException());
        } catch (Exception e) {
            log.warn("Failed to get user for id: {}, error: {}", request.getUserId(), e.getMessage());
            responseObserver.onError(Status.NOT_FOUND.withDescription(e.getMessage()).asRuntimeException());
        }
    }
}
