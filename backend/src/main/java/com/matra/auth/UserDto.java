package com.matra.auth;

import java.util.UUID;

public record UserDto(UUID id, String email) {
}
