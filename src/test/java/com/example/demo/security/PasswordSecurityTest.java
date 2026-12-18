package com.example.demo.security;

import com.example.demo.model.Local;
import com.example.demo.model.Usuario;
import com.example.demo.repository.LocalRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.net.http.HttpResponse;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PasswordSecurityTest extends HttpSecurityTestBase {

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private LocalRepository localRepository;

    private int login(String email, String password) {
        return send("POST", "/api/auth/login",
                Map.of("email", email, "contrasenia", password), null).statusCode();
    }

    private Usuario legacyUser(String plainPassword) {
        return usuarioRepository.save(new Usuario("Legacy", "User", uniqueEmail(), plainPassword));
    }

    @Test
    void registerStoresABcryptHash() {
        Session user = register();

        String stored = stored(user.id()).getContrasenia();

        assertThat(stored).startsWith("$2").isNotEqualTo(user.password());
        assertThat(passwordEncoder.matches(user.password(), stored)).isTrue();
        assertThat(login(user.email(), user.password())).isEqualTo(200);
        assertThat(login(user.email(), "wrong-password")).isEqualTo(401);
    }

    @Test
    void theStoredHashCannotBeUsedAsAPassword() {
        Session user = register();

        assertThat(login(user.email(), stored(user.id()).getContrasenia())).isEqualTo(401);
    }

    @Test
    void legacyPlainTextPasswordIsRehashedOnTheFirstSuccessfulLogin() {
        Usuario legacy = legacyUser("legacy-pass");
        // Con datos relacionados, para comprobar que re-guardar el usuario no los toca
        localRepository.save(new Local("Local antiguo", legacy));

        assertThat(login(legacy.getEmail(), "legacy-pass")).isEqualTo(200);

        String stored = stored(legacy.getId()).getContrasenia();
        assertThat(stored).startsWith("$2");
        assertThat(passwordEncoder.matches("legacy-pass", stored)).isTrue();
        assertThat(localRepository.findByAdminId(legacy.getId())).hasSize(1);
        assertThat(login(legacy.getEmail(), "legacy-pass")).isEqualTo(200);
        assertThat(stored(legacy.getId()).getContrasenia()).isEqualTo(stored);
    }

    @Test
    void failedLoginLeavesALegacyPasswordUntouched() {
        Usuario legacy = legacyUser("legacy-pass");

        assertThat(login(legacy.getEmail(), "wrong-password")).isEqualTo(401);

        assertThat(stored(legacy.getId()).getContrasenia()).isEqualTo("legacy-pass");
    }

    @Test
    void updateStoresABcryptHash() {
        Session user = register();

        HttpResponse<String> response = send("PUT", "/api/usuarios/" + user.id(), Map.of(
                "nombre", "Test", "apellido", "User", "email", user.email(),
                "contrasenia", "new-password", "contraseniaActual", user.password()), user.token());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(stored(user.id()).getContrasenia()).startsWith("$2");
        assertThat(login(user.email(), "new-password")).isEqualTo(200);
        assertThat(login(user.email(), user.password())).isEqualTo(401);
    }

    @Test
    void passwordsLongerThanBcryptAllowsAreRejected() {
        HttpResponse<String> response = send("POST", "/api/auth/register", Map.of(
                "nombre", "A", "apellido", "B", "email", uniqueEmail(),
                "contrasenia", "x".repeat(73)), null);

        assertThat(response.statusCode()).isEqualTo(400);

        Session user = register();
        assertThat(login(user.email(), "x".repeat(73))).isEqualTo(401);
    }

    @Test
    void userResponsesDoNotContainThePassword() {
        Session user = register();

        for (String path : new String[] {
                "/api/usuarios", "/api/usuarios/" + user.id(), "/api/usuarios/email/" + user.email()}) {
            HttpResponse<String> response = send("GET", path, null, user.token());

            assertThat(response.statusCode()).as(path).isEqualTo(200);
            assertThat(response.body()).as(path).contains(user.email())
                    .doesNotContain("contrasenia", "$2a$", user.password());
        }
    }
}
