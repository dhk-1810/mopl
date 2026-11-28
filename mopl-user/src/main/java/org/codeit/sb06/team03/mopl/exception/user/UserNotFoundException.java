package org.codeit.sb06.team03.mopl.exception.user;

import java.util.UUID;

public class UserNotFoundException extends UserException {

    private static final String MESSAGE_FORMAT = "User with id '%s' not found";

    public UserNotFoundException(UUID userId) {
        super(MESSAGE_FORMAT.formatted(userId));
    }

    public UserNotFoundException(String userId) {
        super(MESSAGE_FORMAT.formatted(userId));
    }
}
