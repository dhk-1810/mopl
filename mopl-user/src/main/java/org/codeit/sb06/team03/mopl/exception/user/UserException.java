package org.codeit.sb06.team03.mopl.exception.user;

public abstract class UserException extends RuntimeException {

    protected UserException(String message) {
        super(message);
    }
}
