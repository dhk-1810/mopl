package org.codeit.sb06.team03.mopl.exception.user;

public class UserRegistrationFailedException extends UserException {

    public UserRegistrationFailedException(Throwable throwable) {
        super(throwable.getMessage());
    }
}
