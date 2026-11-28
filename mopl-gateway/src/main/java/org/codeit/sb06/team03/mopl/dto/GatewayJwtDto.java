package org.codeit.sb06.team03.mopl.dto;

public record GatewayJwtDto(
        GatewayUserDto userDto,
        String accessToken
) {
}
