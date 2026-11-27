package com.example.demo.security;

import org.junit.jupiter.api.Test;

import java.net.http.HttpResponse;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RegistrationSecurityTest extends HttpSecurityTestBase {

    @Test
    void postUsuariosWithoutTokenIsUnauthorizedAndCreatesNothing() {
        Session victim = register();
        long before = usuarioRepository.count();

        HttpResponse<String> response = send("POST", "/api/usuarios", Map.of(
                "id", victim.id(), "nombre", "Mallory", "apellido", "X",
                "email", uniqueEmail(), "contrasenia", "hijacked"), null);

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(usuarioRepository.count()).isEqualTo(before);
        assertThat(stored(victim.id()).getEmail()).isEqualTo(victim.email());
    }

    @Test
    void postUsuariosNoLongerExistsForAuthenticatedUsers() {
        Session user = register();
        long before = usuarioRepository.count();

        HttpResponse<String> response = send("POST", "/api/usuarios", Map.of(
                "nombre", "A", "apellido", "B", "email", uniqueEmail(), "contrasenia", "x"), user.token());

        assertThat(response.statusCode()).isEqualTo(405);
        assertThat(usuarioRepository.count()).isEqualTo(before);
    }

    @Test
    void registerIgnoresIdAndRoleAndNeverOverwritesAnAccount() {
        Session victim = register();
        String attackerEmail = uniqueEmail();

        HttpResponse<String> response = send("POST", "/api/auth/register", Map.of(
                "id", victim.id(), "role", "ADMIN", "nombre", "Mallory", "apellido", "X",
                "email", attackerEmail, "contrasenia", "hijacked"), null);

        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(json(response).get("id").asLong()).isNotEqualTo(victim.id());
        assertThat(stored(victim.id()).getEmail()).isEqualTo(victim.email());
        assertThat(stored(victim.id()).getNombre()).isEqualTo("Test");
        assertThat(usuarioRepository.findByEmail(attackerEmail)).isPresent();
    }

    @Test
    void registerWithAnExistingEmailReturnsConflict() {
        Session existing = register();
        long before = usuarioRepository.count();

        HttpResponse<String> response = send("POST", "/api/auth/register", Map.of(
                "id", existing.id(), "nombre", "Mallory", "apellido", "X",
                "email", existing.email(), "contrasenia", "hijacked"), null);

        assertThat(response.statusCode()).isEqualTo(409);
        assertThat(usuarioRepository.count()).isEqualTo(before);
        assertThat(stored(existing.id()).getNombre()).isEqualTo("Test");
    }

    @Test
    void registerWithMissingFieldsReturnsBadRequest() {
        HttpResponse<String> response = send("POST", "/api/auth/register",
                Map.of("email", uniqueEmail()), null);

        assertThat(response.statusCode()).isEqualTo(400);
    }

    @Test
    void errorsKeepTheirStatusInsteadOfBecomingUnauthorized() {
        HttpResponse<String> response = send("POST", "/api/auth/register", null, null);

        assertThat(response.statusCode()).isNotIn(401, 403);
        assertThat(response.statusCode()).isBetween(400, 499);
    }
}
