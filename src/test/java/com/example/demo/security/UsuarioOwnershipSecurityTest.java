package com.example.demo.security;

import com.example.demo.model.Usuario;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class UsuarioOwnershipSecurityTest extends HttpSecurityTestBase {

    @Value("${jwt.secret}")
    private String secret;

    @Test
    void usersCanUpdateTheirOwnAccountAndOmittedFieldsStay() {
        Session user = register();
        String hashBefore = stored(user.id()).getContrasenia();

        HttpResponse<String> response = send("PUT", "/api/usuarios/" + user.id(),
                Map.of("nombre", "Nuevo"), user.token());

        assertThat(response.statusCode()).isEqualTo(200);
        Usuario after = stored(user.id());
        assertThat(after.getNombre()).isEqualTo("Nuevo");
        assertThat(after.getApellido()).isEqualTo("User");
        assertThat(after.getEmail()).isEqualTo(user.email());
        assertThat(after.getContrasenia()).isEqualTo(hashBefore);
    }

    @Test
    void fieldsThatAreNotEditableAreIgnored() {
        Session user = register();
        Session other = register();

        HttpResponse<String> response = send("PUT", "/api/usuarios/" + user.id(), Map.of(
                "id", other.id(), "role", "ADMIN", "nombre", "Nuevo"), user.token());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(json(response).get("id").asLong()).isEqualTo(user.id());
        assertThat(stored(other.id()).getNombre()).isEqualTo("Test");
    }

    @Test
    void updatingAnotherUserIsForbidden() {
        Session attacker = register();
        Session victim = register();
        String hashBefore = stored(victim.id()).getContrasenia();

        HttpResponse<String> response = send("PUT", "/api/usuarios/" + victim.id(), Map.of(
                "nombre", "Hijacked", "email", uniqueEmail(), "contrasenia", "hijacked"), attacker.token());

        assertThat(response.statusCode()).isEqualTo(403);
        Usuario after = stored(victim.id());
        assertThat(after.getNombre()).isEqualTo("Test");
        assertThat(after.getEmail()).isEqualTo(victim.email());
        assertThat(after.getContrasenia()).isEqualTo(hashBefore);
    }

    @Test
    void deletingAnotherUserIsForbidden() {
        Session attacker = register();
        Session victim = register();

        HttpResponse<String> response = send("DELETE", "/api/usuarios/" + victim.id(), null, attacker.token());

        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(usuarioRepository.findById(victim.id())).isPresent();
    }

    @Test
    void usersCanDeleteTheirOwnAccountAndTheTokenStopsWorking() {
        Session user = register();

        assertThat(send("DELETE", "/api/usuarios/" + user.id(),
                Map.of("contraseniaActual", user.password()), user.token()).statusCode())
                .isEqualTo(204);

        assertThat(usuarioRepository.findById(user.id())).isEmpty();
        assertThat(send("GET", "/api/usuarios", null, user.token()).statusCode()).isEqualTo(401);
    }

    @Test
    void changingToAnotherUsersEmailIsAConflict() {
        Session user = register();
        Session other = register();

        HttpResponse<String> response = send("PUT", "/api/usuarios/" + user.id(),
                Map.of("email", other.email(), "contraseniaActual", user.password()), user.token());

        assertThat(response.statusCode()).isEqualTo(409);
        assertThat(stored(user.id()).getEmail()).isEqualTo(user.email());
    }

    @Test
    void blankFieldsAreRejected() {
        Session user = register();

        HttpResponse<String> response = send("PUT", "/api/usuarios/" + user.id(),
                Map.of("contrasenia", " "), user.token());

        assertThat(response.statusCode()).isEqualTo(400);
    }

    @Test
    void identityComesFromTheUserIdSoItSurvivesAnEmailChange() {
        Session user = register();
        String oldEmail = user.email();
        assertThat(send("PUT", "/api/usuarios/" + user.id(),
                Map.of("email", uniqueEmail(), "contraseniaActual", user.password()), user.token()).statusCode())
                .isEqualTo(200);

        // Otra persona registra el email que ha quedado libre
        HttpResponse<String> registration = send("POST", "/api/auth/register", Map.of(
                "nombre", "New", "apellido", "Owner", "email", oldEmail, "contrasenia", "pass-1234"), null);
        long newOwnerId = json(registration).get("id").asLong();

        // El token antiguo sigue siendo del mismo usuario, no del nuevo dueño del email
        assertThat(send("PUT", "/api/usuarios/" + newOwnerId,
                Map.of("nombre", "Hijacked"), user.token()).statusCode()).isEqualTo(403);
        assertThat(send("PUT", "/api/usuarios/" + user.id(),
                Map.of("nombre", "Sigo siendo yo"), user.token()).statusCode()).isEqualTo(200);
    }

    @Test
    void tokensWithoutAUserIdAreRejected() {
        Session user = register();
        String oldStyleToken = Jwts.builder()
                .subject(user.email())
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)))
                .compact();

        assertThat(send("GET", "/api/usuarios", null, oldStyleToken).statusCode()).isEqualTo(401);
    }

    @Test
    void invalidTokensAreRejected() {
        assertThat(send("GET", "/api/usuarios", null, "not-a-token").statusCode()).isEqualTo(401);
    }
}
