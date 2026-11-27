package com.example.demo.security;

import com.example.demo.model.Usuario;
import com.example.demo.repository.UsuarioRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Base para probar la seguridad con peticiones HTTP reales (servidor en un puerto aleatorio),
 * pasando por los filtros y por el reenvío a /error, como en producción.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.datasource.url=jdbc:h2:mem:http-security;DB_CLOSE_DELAY=-1"
})
@ActiveProfiles("test")
abstract class HttpSecurityTestBase {

    protected static final ObjectMapper JSON = new ObjectMapper();

    @MockitoBean
    private JavaMailSender mailSender;

    @Autowired
    protected UsuarioRepository usuarioRepository;

    @LocalServerPort
    private int port;

    private final HttpClient client = HttpClient.newHttpClient();

    /** Usuario recién registrado por la API, con su token. */
    protected record Session(long id, String email, String password, String token) {
    }

    protected static String uniqueEmail() {
        return "user-" + UUID.randomUUID() + "@test.local";
    }

    protected Session register() {
        String email = uniqueEmail();
        String password = "secret-" + UUID.randomUUID();
        HttpResponse<String> response = send("POST", "/api/auth/register", Map.of(
                "nombre", "Test", "apellido", "User", "email", email, "contrasenia", password), null);
        assertThat(response.statusCode()).isEqualTo(201);
        JsonNode body = json(response);
        return new Session(body.get("id").asLong(), email, password, body.get("token").asText());
    }

    protected Usuario stored(long id) {
        return usuarioRepository.findById(id).orElseThrow();
    }

    protected HttpResponse<String> send(String method, String path, Object body, String token) {
        try {
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                    .method(method, body == null
                            ? HttpRequest.BodyPublishers.noBody()
                            : HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)));
            if (body != null) {
                request.header("Content-Type", "application/json");
            }
            if (token != null) {
                request.header("Authorization", "Bearer " + token);
            }
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new AssertionError(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }

    protected static JsonNode json(HttpResponse<String> response) {
        try {
            return JSON.readTree(response.body());
        } catch (IOException e) {
            throw new AssertionError("Respuesta no JSON: " + response.body(), e);
        }
    }
}
