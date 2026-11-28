package org.codeit.sb06.team03.mopl.exception.user;

public class InvalidEmailAddressException extends UserException {

    public InvalidEmailAddressException(String emailAddress) {
        super("Invalid emailAddress format: '%s'".formatted(emailAddress));
    }
}
