package com.example.demo.security;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** La aplicación no arranca con un JWT_SECRET corto, ni con la clave de demo fuera del perfil "demo". */
class JwtSecretStartupTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withBean(JwtUtil.class);

    private ApplicationContextRunner with(String secret, String... profiles) {
        return runner.withPropertyValues("jwt.secret=" + secret)
                .withInitializer(context -> context.getEnvironment().setActiveProfiles(profiles));
    }

    private void assertFails(ApplicationContextRunner configured, String secret, String reason) {
        configured.run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure())
                    .rootCause()
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining(reason);
            // Ni el mensaje ni la traza (con sus causas) muestran la clave
            if (!secret.isEmpty()) {
                StringWriter trace = new StringWriter();
                context.getStartupFailure().printStackTrace(new PrintWriter(trace));
                assertThat(trace.toString()).doesNotContain(secret);
            }
        });
    }

    @Test
    void failsWithASecretShorterThan32Characters() {
        String secret = "x".repeat(31);
        assertFails(with(secret), secret, "al menos 32 caracteres");
        assertFails(with(""), "", "al menos 32 caracteres");
        // El perfil demo no relaja la longitud mínima
        assertFails(with(secret, "demo"), secret, "al menos 32 caracteres");
    }

    @Test
    void countsCharactersNotBytes() {
        // 16 caracteres de 2 bytes: suficientes bytes para HMAC, pero no 32 caracteres
        String secret = "ñ".repeat(16);
        assertFails(with(secret), secret, "al menos 32 caracteres");
    }

    @Test
    void startsWithA32CharacterSecret() {
        with("x".repeat(32)).run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void failsWithThePublicDemoSecretWithoutTheDemoProfile() {
        String secret = JwtUtil.PUBLIC_DEMO_SECRET;
        assertFails(with(secret), secret, "clave pública de demo");
        assertFails(with(secret, "prod"), secret, "clave pública de demo");
    }

    @Test
    void startsWithThePublicDemoSecretWhenTheDemoProfileIsActive() {
        with(JwtUtil.PUBLIC_DEMO_SECRET, "demo").run(context -> assertThat(context).hasNotFailed());
        with(JwtUtil.PUBLIC_DEMO_SECRET, "prod", "demo").run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void theRejectedDemoSecretIsTheDefaultInComposeYaml() throws IOException {
        assertThat(Files.readString(Path.of("compose.yaml")))
                .contains("JWT_SECRET=${JWT_SECRET:-" + JwtUtil.PUBLIC_DEMO_SECRET + "}");
    }
}
