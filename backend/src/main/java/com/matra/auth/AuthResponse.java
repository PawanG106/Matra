package com.matra.auth;

public record AuthResponse(String token, UserDto user) {
}
