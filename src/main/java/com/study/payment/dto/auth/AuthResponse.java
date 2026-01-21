package com.study.payment.dto.auth;

public record AuthResponse(
    String token,
    String username,
    String role
) {
}
