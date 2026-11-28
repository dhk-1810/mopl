package org.codeit.sb06.team03.mopl.exception.user;

public class EmailAddressNotFoundException extends UserException {

    public EmailAddressNotFoundException(String emailAddress) {
        super(emailAddress + "에 해당하는 이메일 계정이 없습니다.");
    }
}
