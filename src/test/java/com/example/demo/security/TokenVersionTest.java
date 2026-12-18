package com.example.demo.security;

import com.example.demo.model.Usuario;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Un cambio de contraseña invalida los tokens emitidos antes. Cambiar el nombre o el email, no.
 * Reglas en docs/PERMISSIONS.md.
 */
class TokenVersionTest extends HttpSecurityTestBase {

    @Autowired private JwtUtil jwtUtil;
    @Value("${jwt.secret}") private String secret;

    @Test
    void changingThePasswordInvalidatesEveryTokenIssuedBefore() {
        Session user = register();
        String otherDevice = login(user, user.password());
        assertThat(listStatus(user.token())).isEqualTo(200);
        assertThat(listStatus(otherDevice)).isEqualTo(200);

        HttpResponse<String> change = send("PUT", "/api/usuarios/" + user.id(),
                Map.of("contrasenia", "new-password", "contraseniaActual", user.password()), user.token());

        assertThat(change.statusCode()).isEqualTo(200);
        assertThat(listStatus(user.token())).isEqualTo(401);
        assertThat(listStatus(otherDevice)).isEqualTo(401);
        // Entrando de nuevo con la contraseña nueva se obtiene un token que vale
        HttpResponse<String> relogin = send("POST", "/api/auth/login",
                Map.of("email", user.email(), "contrasenia", "new-password"), null);
        assertThat(relogin.statusCode()).isEqualTo(200);
        assertThat(listStatus(json(relogin).get("token").asText())).isEqualTo(200);
    }

    @Test
    void eachPasswordChangeInvalidatesTheTokensOfThePreviousOne() {
        Session user = register();
        send("PUT", "/api/usuarios/" + user.id(),
                Map.of("contrasenia", "second-pass", "contraseniaActual", user.password()), user.token());
        String second = login(user, "second-pass");

        send("PUT", "/api/usuarios/" + user.id(),
                Map.of("contrasenia", "third-pass", "contraseniaActual", "second-pass"), second);

        assertThat(listStatus(second)).isEqualTo(401);
        assertThat(listStatus(login(user, "third-pass"))).isEqualTo(200);
    }

    @Test
    void aFailedChangeLeavesTheTokensAlone() {
        Session user = register();

        send("PUT", "/api/usuarios/" + user.id(),
                Map.of("contrasenia", "new-password", "contraseniaActual", "wrong"), user.token());

        assertThat(listStatus(user.token())).isEqualTo(200);
        assertThat(stored(user.id()).getTokenVersion()).isZero();
    }

    @Test
    void changingTheNameOrTheEmailKeepsTheTokensValid() {
        Session user = register();

        send("PUT", "/api/usuarios/" + user.id(), Map.of("nombre", "Nuevo"), user.token());
        send("PUT", "/api/usuarios/" + user.id(),
                Map.of("email", uniqueEmail(), "contraseniaActual", user.password()), user.token());

        assertThat(listStatus(user.token())).isEqualTo(200);
        assertThat(stored(user.id()).getTokenVersion()).isZero();
    }

    @Test
    void aTokenWithoutVersionCountsAsVersionZero() {
        Session user = register();
        String issuedBeforeVersionsExisted = Jwts.builder()
                .subject(user.email())
                .claim("uid", user.id())
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)))
                .compact();
        assertThat(listStatus(issuedBeforeVersionsExisted)).isEqualTo(200);

        setVersion(user, 1);

        assertThat(listStatus(issuedBeforeVersionsExisted)).isEqualTo(401);
    }

    @Test
    void onlyATokenWithTheCurrentVersionIsAccepted() {
        Session user = register();
        setVersion(user, 2);

        assertThat(listStatus(jwtUtil.generateToken(user.id(), user.email(), 1))).isEqualTo(401);
        assertThat(listStatus(jwtUtil.generateToken(user.id(), user.email(), 3))).isEqualTo(401);
        assertThat(listStatus(jwtUtil.generateToken(user.id(), user.email(), 2))).isEqualTo(200);
    }

    @Test
    void theVersionIsNeverSentToTheClient() {
        Session user = register();

        for (String path : new String[] {"/api/usuarios", "/api/usuarios/" + user.id()}) {
            assertThat(send("GET", path, null, user.token()).body()).as(path)
                    .doesNotContain("tokenVersion", "token_version");
        }
        HttpResponse<String> login = send("POST", "/api/auth/login",
                Map.of("email", user.email(), "contrasenia", user.password()), null);
        assertThat(login.body()).doesNotContain("tokenVersion", "token_version");
    }

    private String login(Session user, String password) {
        HttpResponse<String> response = send("POST", "/api/auth/login",
                Map.of("email", user.email(), "contrasenia", password), null);
        assertThat(response.statusCode()).isEqualTo(200);
        return json(response).get("token").asText();
    }

    private int listStatus(String token) {
        return send("GET", "/api/usuarios", null, token).statusCode();
    }

    private void setVersion(Session user, int version) {
        Usuario account = stored(user.id());
        account.setTokenVersion(version);
        usuarioRepository.save(account);
    }
}
