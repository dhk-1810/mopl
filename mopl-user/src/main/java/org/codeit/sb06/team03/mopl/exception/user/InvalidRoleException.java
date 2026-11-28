package org.codeit.sb06.team03.mopl.exception.user;

public class InvalidRoleException extends UserException {

    public InvalidRoleException(String role) {
        super(String.format("Invalid role: '{%s}'", role));
    }
}
