package org.codeit.sb06.team03.mopl.exception;

import lombok.extern.slf4j.Slf4j;
import org.codeit.sb06.team03.mopl.ErrorResponse;
import org.codeit.sb06.team03.mopl.exception.follow.FolloweeNotFoundException;
import org.codeit.sb06.team03.mopl.exception.user.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Collections;

@Slf4j
@RestControllerAdvice
public class UserControllerAdvice {

    @ExceptionHandler(EmailAddressAlreadyExistsException.class)
    public ResponseEntity<ErrorResponse> handleEmailAlreadyExistsException(EmailAddressAlreadyExistsException e) {
        log.error(e.getMessage(), e);
        var errorResponse = new ErrorResponse(
                e.getClass().getSimpleName(),
                "이미 사용 중인 이메일입니다",
                Collections.emptyList()
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(errorResponse);
    }

    @ExceptionHandler(InvalidEmailAddressException.class)
    public ResponseEntity<ErrorResponse> handleInvalidEmailException(InvalidEmailAddressException e) {
        log.error(e.getMessage(), e);
        var errorResponse = new ErrorResponse(
                e.getClass().getSimpleName(),
                "유효하지 않은 이메일 형식입니다",
                Collections.emptyList()
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse);
    }

    @ExceptionHandler(UserRegistrationFailedException.class)
    public ResponseEntity<ErrorResponse> handleUserRegistrationFailedException(UserRegistrationFailedException e) {
        log.error(e.getMessage(), e);
        var errorResponse = new ErrorResponse(
                e.getClass().getSimpleName(),
                "계정 등록에 실패했습니다",
                Collections.emptyList()
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse);
    }

    @ExceptionHandler(InvalidRoleException.class)
    public ResponseEntity<ErrorResponse> handleInvalidRoleException(InvalidRoleException e) {
        log.error(e.getMessage(), e);
        var errorResponse = new ErrorResponse(
                e.getClass().getSimpleName(),
                "존재하지 않는 Role 입니다.",
                Collections.emptyList()
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse);
    }

    @ExceptionHandler({UserNotFoundException.class, EmailAddressNotFoundException.class})
    public ResponseEntity<ErrorResponse> handleNotFoundException(UserException e) {
        log.error(e.getMessage(), e);
        var errorResponse = new ErrorResponse(
                e.getClass().getSimpleName(),
                "사용자를 찾을 수 없습니다.",
                Collections.emptyList()
        );
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(errorResponse);
    }

    @ExceptionHandler(FolloweeNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleFolloweeNotFoundException(FolloweeNotFoundException e) {
        log.error(e.getMessage(), e);
        var errorResponse = new ErrorResponse(
                e.getClass().getSimpleName(),
                "팔로우 대상을 찾을 수 없습니다.",
                Collections.emptyList()
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGeneralException(Exception e) {
        log.error("Unhandled exception occurred: {}", e.getMessage(), e);
        var errorResponse = new ErrorResponse(
                e.getClass().getSimpleName(),
                "서버 내부 오류가 발생했습니다: " + e.getMessage(),
                Collections.emptyList()
        );
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
    }
}
