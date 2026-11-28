package com.example.demo.security;

import com.example.demo.config.DemoDataSeeder;
import com.example.demo.model.Invitacion;
import com.example.demo.model.Usuario;
import com.example.demo.repository.InvitacionRepository;
import com.example.demo.repository.LocalRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Garantías de seguridad que no deben romperse. Las rutas se leen de Spring, así que
 * un endpoint nuevo queda cubierto automáticamente (o hace fallar el test hasta que se
 * revise). BD propia con los datos de demo.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.datasource.url=jdbc:h2:mem:security-regression;DB_CLOSE_DELAY=-1"
})
@ActiveProfiles({"test", "demo"})
class SecurityRegressionTest extends HttpSecurityTestBase {

    /** Lo único que responde sin token. Añadir algo aquí es una decisión de seguridad. */
    private static final Set<String> PUBLIC_ENDPOINTS = Set.of(
            "GET /",
            "POST /api/auth/login",
            "POST /api/auth/register");

    private static final Pattern PATH_VARIABLE = Pattern.compile("\\{([^}]+)}");

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlerMapping;

    @Autowired
    private LocalRepository localRepository;

    @Autowired
    private InvitacionRepository invitacionRepository;

    private record Endpoint(String method, String pattern) {
    }

    private List<Endpoint> endpoints() {
        List<Endpoint> endpoints = new ArrayList<>();
        handlerMapping.getHandlerMethods().keySet().forEach(info -> {
            for (String pattern : info.getPatternValues()) {
                Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
                if (methods.isEmpty()) {
                    endpoints.add(new Endpoint("GET", pattern));
                }
                methods.forEach(m -> endpoints.add(new Endpoint(m.name(), pattern)));
            }
        });
        return endpoints;
    }

    private static String fill(String pattern, Map<String, String> values) {
        Matcher matcher = PATH_VARIABLE.matcher(pattern);
        StringBuilder path = new StringBuilder();
        while (matcher.find()) {
            matcher.appendReplacement(path, values.getOrDefault(matcher.group(1), "1"));
        }
        matcher.appendTail(path);
        return path.toString();
    }

    private String loginDemo(String email) {
        HttpResponse<String> response = send("POST", "/api/auth/login",
                Map.of("email", email, "contrasenia", DemoDataSeeder.DEMO_PASSWORD), null);
        assertThat(response.statusCode()).isEqualTo(200);
        assertNoPassword("POST /api/auth/login", response);
        return json(response).get("token").asText();
    }

    private void assertNoPassword(String endpoint, HttpResponse<String> response) {
        assertThat(response.body()).as(endpoint)
                .doesNotContain("contrasenia", "$2a$", "$2b$", "$2y$", DemoDataSeeder.DEMO_PASSWORD);
    }

    @Test
    void onlyTheExpectedEndpointsAnswerWithoutAToken() {
        List<Endpoint> endpoints = endpoints();
        assertThat(endpoints).hasSizeGreaterThan(50);

        Set<String> reachable = new TreeSet<>();
        for (Endpoint endpoint : endpoints) {
            HttpResponse<String> response = send(endpoint.method(), fill(endpoint.pattern(), Map.of()), null, null);
            if (response.statusCode() != 401) {
                reachable.add(endpoint.method() + " " + endpoint.pattern());
            }
        }

        assertThat(reachable).containsExactlyInAnyOrderElementsOf(PUBLIC_ENDPOINTS);
    }

    @Test
    void unauthenticatedPostReturnsUnauthorized() {
        for (String path : new String[] {"/api/usuarios", "/api/items", "/api/reservas", "/api/prestamos"}) {
            assertThat(send("POST", path, Map.of(), null).statusCode()).as(path).isEqualTo(401);
        }
    }

    @Test
    void overwritingAnotherUserIsForbidden() {
        Session attacker = register();
        Session victim = register();
        String hashBefore = stored(victim.id()).getContrasenia();

        HttpResponse<String> response = send("PUT", "/api/usuarios/" + victim.id(), Map.of(
                "id", victim.id(), "nombre", "Hijacked", "apellido", "X",
                "email", uniqueEmail(), "contrasenia", "hijacked"), attacker.token());

        assertThat(response.statusCode()).isEqualTo(403);
        Usuario after = stored(victim.id());
        assertThat(after.getEmail()).isEqualTo(victim.email());
        assertThat(after.getContrasenia()).isEqualTo(hashBefore);
    }

    @Test
    void noResponseContainsAPassword() {
        long ana = demoUser(DemoDataSeeder.ADMIN_EMAIL).getId();
        long carla = demoUser(DemoDataSeeder.GUEST_EMAIL).getId();
        String token = loginDemo(DemoDataSeeder.ADMIN_EMAIL);
        long local = localRepository.findByAdminId(ana).get(0).getId();

        // Datos que la demo no crea, para que ninguna lista quede vacía
        invitacionRepository.save(new Invitacion(
                demoUser(DemoDataSeeder.ADMIN_EMAIL), demoUser(DemoDataSeeder.MEMBER_EMAIL),
                localRepository.findById(local).orElseThrow()));
        invitacionRepository.save(new Invitacion(
                demoUser(DemoDataSeeder.MEMBER_EMAIL), demoUser(DemoDataSeeder.ADMIN_EMAIL),
                localRepository.findById(local).orElseThrow()));

        // Respuestas de escritura que devuelven usuarios (directamente o anidados)
        LocalDateTime day = LocalDate.now().plusDays(30).atStartOfDay();
        assertWrite("POST", "/api/reservas", Map.of(
                "usuario", Map.of("id", ana), "local", Map.of("id", local), "banda", Map.of("id", 1),
                "tipoEvento", "ENSAYO", "esReservaDiaCompleto", true,
                "fechaInicio", day.plusHours(1).toString(), "fechaFin", day.plusHours(23).toString()), token);
        assertWrite("POST", "/api/bandas/1/miembros/" + carla, null, token);
        assertWrite("DELETE", "/api/bandas/1/miembros/" + carla, null, token);
        // Unirse solo puede hacerlo el propio usuario
        assertWrite("POST", "/api/bandas/1/unirse/" + carla, null, loginDemo(DemoDataSeeder.GUEST_EMAIL));
        assertWrite("POST", "/api/locales/" + local + "/usuarios/" + carla, null, token);
        assertWrite("POST", "/api/locales", Map.of("nombre", "Otro local", "admin", Map.of("id", ana)), token);
        assertWrite("PUT", "/api/usuarios/" + ana, Map.of("nombre", "Ana"), token);
        assertWrite("PUT", "/api/prestamos/1/devolver", null, token);

        HttpResponse<String> registration = send("POST", "/api/auth/register", Map.of(
                "nombre", "A", "apellido", "B", "email", uniqueEmail(),
                "contrasenia", DemoDataSeeder.DEMO_PASSWORD), null);
        assertThat(registration.statusCode()).isEqualTo(201);
        assertNoPassword("POST /api/auth/register", registration);

        // Todos los GET de la API
        Map<String, String> values = new LinkedHashMap<>();
        values.put("id", "1");
        values.put("usuarioId", String.valueOf(ana));
        values.put("adminId", String.valueOf(ana));
        values.put("deId", String.valueOf(ana));
        // Las consultas "por usuario" solo se permiten sobre uno mismo
        values.put("aId", String.valueOf(ana));
        values.put("prestadoAId", String.valueOf(ana));
        values.put("localId", String.valueOf(local));
        values.put("bandaId", "1");
        values.put("itemId", "1");
        values.put("email", DemoDataSeeder.ADMIN_EMAIL);

        int responsesWithUserData = 0;
        for (Endpoint endpoint : endpoints()) {
            if (!endpoint.method().equals("GET") || !endpoint.pattern().startsWith("/api/")) {
                continue;
            }
            if (endpoint.pattern().equals("/api/usuarios/{id}")) {
                values.put("id", String.valueOf(ana));
            } else {
                values.put("id", "1");
            }
            String estado = endpoint.pattern().startsWith("/api/prestamos") ? "ACTIVO"
                    : endpoint.pattern().startsWith("/api/reservas") ? "CONFIRMADA" : "PENDIENTE";
            values.put("estado", estado);

            String path = fill(endpoint.pattern(), values);
            if (endpoint.pattern().endsWith("/calendario")) {
                path += "?year=" + LocalDate.now().plusDays(1).getYear()
                        + "&month=" + LocalDate.now().plusDays(1).getMonthValue();
            } else if (endpoint.pattern().endsWith("/search")) {
                path += "?nombre=Los%20Reverb";
            }

            HttpResponse<String> response = send("GET", path, null, token);

            // /api/notifications/{id} no está implementado y responde 501
            int expected = endpoint.pattern().equals("/api/notifications/{id}") ? 501 : 200;
            assertThat(response.statusCode()).as("GET " + path).isEqualTo(expected);
            assertNoPassword("GET " + path, response);
            if (response.body().contains("@local407.demo")) {
                responsesWithUserData++;
            }
        }
        // Sin esto el test podría pasar solo porque las respuestas vienen vacías
        assertThat(responsesWithUserData).isGreaterThanOrEqualTo(15);
    }

    private void assertWrite(String method, String path, Object body, String token) {
        HttpResponse<String> response = send(method, path, body, token);
        assertThat(response.statusCode()).as(method + " " + path + " -> " + response.body()).isBetween(200, 201);
        assertNoPassword(method + " " + path, response);
    }

    private Usuario demoUser(String email) {
        return usuarioRepository.findByEmail(email).orElseThrow();
    }
}
