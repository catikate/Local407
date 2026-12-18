package com.example.demo.security;

import com.example.demo.model.Local;
import com.example.demo.model.UsuarioLocal;
import com.example.demo.repository.LocalRepository;
import com.example.demo.repository.UsuarioLocalRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.net.http.HttpResponse;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Cambiar el email o la contraseña, o borrar la cuenta, exige la contraseña actual: un token
 * robado no basta. Cambiar el nombre o el apellido, no. Reglas en docs/PERMISSIONS.md.
 */
class CurrentPasswordTest extends HttpSecurityTestBase {

    @Autowired private LocalRepository localRepository;
    @Autowired private UsuarioLocalRepository usuarioLocalRepository;

    private Session user;
    private String path;

    @BeforeEach
    void createUser() {
        user = register();
        path = "/api/usuarios/" + user.id();
    }

    // --- Cambiar la contraseña ---

    @Test
    void changingThePasswordNeedsTheCurrentOne() {
        String hashBefore = stored(user.id()).getContrasenia();

        for (Map<String, Object> body : new Map[] {
                Map.of("contrasenia", "new-password"),
                Map.of("contrasenia", "new-password", "contraseniaActual", "not-my-password"),
                Map.of("contrasenia", "new-password", "contraseniaActual", "")}) {
            HttpResponse<String> response = send("PUT", path, body, user.token());

            assertThat(response.statusCode()).as(body.toString()).isEqualTo(403);
            assertThat(json(response).get("error").asText()).isEqualTo("La contraseña actual no es correcta");
        }
        assertThat(stored(user.id()).getContrasenia()).isEqualTo(hashBefore);
        assertThat(login(user.email(), user.password())).isEqualTo(200);
    }

    @Test
    void withTheCurrentPasswordItChanges() {
        HttpResponse<String> response = send("PUT", path,
                Map.of("contrasenia", "new-password", "contraseniaActual", user.password()), user.token());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(login(user.email(), "new-password")).isEqualTo(200);
        assertThat(login(user.email(), user.password())).isEqualTo(401);
        assertThat(response.body()).doesNotContain("new-password", "contrasenia");
    }

    // --- Cambiar el email ---

    @Test
    void changingTheEmailNeedsTheCurrentPassword() {
        String newEmail = uniqueEmail();

        for (Map<String, Object> body : new Map[] {
                Map.of("email", newEmail),
                Map.of("email", newEmail, "contraseniaActual", "not-my-password")}) {
            assertThat(send("PUT", path, body, user.token()).statusCode()).as(body.toString()).isEqualTo(403);
        }
        assertThat(stored(user.id()).getEmail()).isEqualTo(user.email());

        assertThat(send("PUT", path, Map.of("email", newEmail, "contraseniaActual", user.password()),
                user.token()).statusCode()).isEqualTo(200);
        assertThat(stored(user.id()).getEmail()).isEqualTo(newEmail);
    }

    @Test
    void withoutThePasswordAStolenTokenCannotTellWhichEmailsAreRegistered() {
        Session other = register();

        // Sin contraseña no se llega ni a saber que el email ya existe (409)
        assertThat(send("PUT", path, Map.of("email", other.email()), user.token()).statusCode()).isEqualTo(403);
        assertThat(send("PUT", path, Map.of("email", other.email(), "contraseniaActual", user.password()),
                user.token()).statusCode()).isEqualTo(409);
    }

    // --- Lo que no necesita la contraseña ---

    @Test
    void theNameTheSurnameAndTheUnchangedEmailNeedNoPassword() {
        assertThat(send("PUT", path, Map.of("nombre", "Nuevo", "apellido", "Apellido"), user.token())
                .statusCode()).isEqualTo(200);
        // Reenviar el mismo email (un formulario lo hace) no es cambiarlo
        assertThat(send("PUT", path, Map.of("nombre", "Otro", "email", user.email()), user.token())
                .statusCode()).isEqualTo(200);

        assertThat(stored(user.id()).getNombre()).isEqualTo("Otro");
        assertThat(stored(user.id()).getApellido()).isEqualTo("Apellido");
    }

    // --- Borrar la cuenta ---

    @Test
    void deletingTheAccountNeedsTheCurrentPassword() {
        for (Object body : new Object[] {null, Map.of(), Map.of("contraseniaActual", "not-my-password")}) {
            HttpResponse<String> response = send("DELETE", path, body, user.token());

            assertThat(response.statusCode()).as(String.valueOf(body)).isEqualTo(403);
        }
        assertThat(usuarioRepository.findById(user.id())).isPresent();

        assertThat(send("DELETE", path, Map.of("contraseniaActual", user.password()), user.token())
                .statusCode()).isEqualTo(204);
        assertThat(usuarioRepository.findById(user.id())).isEmpty();
    }

    @Test
    void withoutThePasswordTheStateOfTheAccountIsNotRevealed() {
        // Quien administra un local recibe 409 al borrar su cuenta, pero solo si acredita quién es
        Local space = localRepository.save(new Local("Space", stored(user.id())));
        usuarioLocalRepository.save(new UsuarioLocal(stored(user.id()), space));

        assertThat(send("DELETE", path, null, user.token()).statusCode()).isEqualTo(403);
        HttpResponse<String> response = send("DELETE", path,
                Map.of("contraseniaActual", user.password()), user.token());
        assertThat(response.statusCode()).isEqualTo(409);
        assertThat(json(response).get("error").asText()).contains("Administras un local");
    }

    @Test
    void anotherUsersPasswordIsNotEnoughToTouchTheirAccount() {
        Session victim = register();

        HttpResponse<String> response = send("DELETE", "/api/usuarios/" + victim.id(),
                Map.of("contraseniaActual", victim.password()), user.token());

        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(usuarioRepository.findById(victim.id())).isPresent();
    }

    private int login(String email, String password) {
        return send("POST", "/api/auth/login", Map.of("email", email, "contrasenia", password), null).statusCode();
    }
}
