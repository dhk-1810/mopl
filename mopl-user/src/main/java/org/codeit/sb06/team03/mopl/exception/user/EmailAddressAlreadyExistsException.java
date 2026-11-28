package org.codeit.sb06.team03.mopl.exception.user;

public class EmailAddressAlreadyExistsException extends UserException {

    public EmailAddressAlreadyExistsException(String emailAddress) {
        super("이미 존재하는 이메일입니다: " + emailAddress);
    }
}
