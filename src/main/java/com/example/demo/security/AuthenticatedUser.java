package com.example.demo.security;

/**
 * Usuario autenticado a partir del JWT. Se obtiene en los controladores con
 * {@code @AuthenticationPrincipal}.
 */
public record AuthenticatedUser(Long id, String email) {
}
