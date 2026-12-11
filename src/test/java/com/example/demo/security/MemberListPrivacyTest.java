package com.example.demo.security;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.net.http.HttpResponse;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * La lista de miembros de un local y de una banda (con sus correos) solo la ve quien pertenece
 * al local. Los locales y las bandas siguen siendo visibles para cualquier usuario autenticado.
 * Reglas en docs/PERMISSIONS.md.
 */
class MemberListPrivacyTest extends HttpSecurityTestBase {

    @Autowired private LocalRepository localRepository;
    @Autowired private UsuarioLocalRepository usuarioLocalRepository;
    @Autowired private BandaRepository bandaRepository;
    @Autowired private InvitacionRepository invitacionRepository;

    private Session admin, member, outsider;
    private Local space;
    private Banda band;

    @BeforeEach
    void createWorld() {
        admin = register();
        member = register();
        outsider = register();
        space = localRepository.save(new Local("Space", stored(admin.id())));
        usuarioLocalRepository.save(new UsuarioLocal(stored(admin.id()), space));
        usuarioLocalRepository.save(new UsuarioLocal(stored(member.id()), space));
        Banda newBand = new Banda("Band", space);
        Set<Usuario> users = new HashSet<>();
        users.add(stored(member.id()));
        newBand.setMiembros(users);
        band = bandaRepository.save(newBand);
    }

    // --- Locales ---

    @Test
    void membersSeeTheMemberListOfTheirSpace() {
        for (Session who : new Session[] {admin, member}) {
            assertThat(membersOf(spaceIn("/api/locales", who)))
                    .as("lista, como " + who.email()).contains(member.email(), admin.email());
            assertThat(membersOf(json(get("/api/locales/" + space.getId(), who))))
                    .as("detalle, como " + who.email()).contains(member.email(), admin.email());
        }
        assertThat(membersOf(json(get("/api/locales/admin/" + admin.id(), admin)).get(0)))
                .contains(member.email());
    }

    @Test
    void outsidersSeeTheSpaceButNotItsMembers() {
        JsonNode inList = spaceIn("/api/locales", outsider);
        JsonNode detail = json(get("/api/locales/" + space.getId(), outsider));

        for (JsonNode seen : new JsonNode[] {inList, detail}) {
            assertThat(seen.get("nombre").asText()).isEqualTo("Space");
            assertThat(seen.get("usuarioLocales")).isEmpty();
        }
        assertThat(get("/api/locales", outsider).body()).doesNotContain(member.email());
        assertThat(get("/api/locales/" + space.getId(), outsider).body()).doesNotContain(member.email());
    }

    @Test
    void aFormerMemberStopsSeeingTheMembers() {
        HttpResponse<String> left = send("DELETE",
                "/api/usuario-locales/usuario/" + member.id() + "/local/" + space.getId(), null, member.token());
        assertThat(left.statusCode()).isEqualTo(204);

        assertThat(json(get("/api/locales/" + space.getId(), member)).get("usuarioLocales")).isEmpty();
    }

    @Test
    void theResponsesOfChangesFollowTheSameRule() {
        HttpResponse<String> renamed = send("PUT", "/api/locales/" + space.getId(),
                java.util.Map.of("nombre", "Renamed", "color", "#112233"), admin.token());
        assertThat(renamed.statusCode()).isEqualTo(200);
        assertThat(membersOf(json(renamed))).contains(member.email());

        HttpResponse<String> removed = send("DELETE",
                "/api/locales/" + space.getId() + "/usuarios/" + member.id(), null, member.token());
        assertThat(removed.statusCode()).isEqualTo(200);
        assertThat(json(removed).get("usuarioLocales")).isEmpty();
    }

    @Test
    void theAdminEmailIsOnlyForPeopleInTheSpace() {
        for (Session who : new Session[] {admin, member}) {
            assertThat(spaceIn("/api/locales", who).get("admin").get("email").asText())
                    .as(who.email()).isEqualTo(admin.email());
            assertThat(json(get("/api/locales/" + space.getId(), who)).get("admin").get("email").asText())
                    .isEqualTo(admin.email());
        }
        for (JsonNode seen : new JsonNode[] {spaceIn("/api/locales", outsider),
                json(get("/api/locales/" + space.getId(), outsider))}) {
            // Se sigue viendo quién administra el local, pero no cómo escribirle
            assertThat(seen.get("admin").get("id").asLong()).isEqualTo(admin.id());
            assertThat(seen.get("admin").get("nombre").asText()).isEqualTo("Test");
            assertThat(seen.get("admin").get("email").isNull()).isTrue();
        }
        assertThat(get("/api/locales", outsider).body()).doesNotContain(admin.email());
        assertThat(get("/api/locales/" + space.getId(), outsider).body()).doesNotContain(admin.email());
    }

    @Test
    void theAdminEmailIsAlsoHiddenInsideBands() {
        for (String path : new String[] {"/api/bandas", "/api/bandas/local/" + space.getId()}) {
            assertThat(bandIn(path, member).get("local").get("admin").get("email").asText())
                    .as(path).isEqualTo(admin.email());
            assertThat(bandIn(path, outsider).get("local").get("admin").get("email").isNull())
                    .as(path).isTrue();
            assertThat(get(path, outsider).body()).as(path).doesNotContain(admin.email());
        }
        assertThat(get("/api/bandas/" + band.getId(), outsider).body()).doesNotContain(admin.email());
    }

    // --- Bandas ---

    @Test
    void membersOfTheSpaceSeeTheBandMembers() {
        for (Session who : new Session[] {admin, member}) {
            assertThat(bandMembers(json(get("/api/bandas/" + band.getId(), who)))).contains(member.email());
            assertThat(bandMembers(bandIn("/api/bandas", who))).contains(member.email());
            assertThat(bandMembers(bandIn("/api/bandas/local/" + space.getId(), who))).contains(member.email());
            assertThat(bandMembers(bandIn("/api/bandas/search?nombre=Band", who))).contains(member.email());
        }
    }

    @Test
    void outsidersSeeTheBandButNotItsMembers() {
        String[] paths = {"/api/bandas", "/api/bandas/local/" + space.getId(), "/api/bandas/search?nombre=Band"};
        for (String path : paths) {
            JsonNode seen = bandIn(path, outsider);
            assertThat(seen.get("nombre").asText()).as(path).isEqualTo("Band");
            assertThat(seen.get("miembros")).as(path).isEmpty();
            assertThat(get(path, outsider).body()).as(path).doesNotContain(member.email());
        }
        HttpResponse<String> detail = get("/api/bandas/" + band.getId(), outsider);
        assertThat(json(detail).get("miembros")).isEmpty();
        assertThat(detail.body()).doesNotContain(member.email());
    }

    @Test
    void aBandNeverCarriesTheMemberListOfItsSpace() {
        // Ni siquiera a quien pertenece al local: los miembros del local se piden en /api/locales
        for (Session who : new Session[] {admin, member, outsider}) {
            JsonNode seen = json(get("/api/bandas/" + band.getId(), who));
            assertThat(seen.get("local").get("nombre").asText()).isEqualTo("Space");
            assertThat(seen.get("local").has("usuarioLocales")).as(who.email()).isFalse();
        }
    }

    @Test
    void theResponsesOfBandChangesFollowTheSameRule() {
        HttpResponse<String> added = send("POST",
                "/api/bandas/" + band.getId() + "/miembros/" + admin.id(), null, admin.token());
        assertThat(added.statusCode()).isEqualTo(200);
        assertThat(bandMembers(json(added))).contains(admin.email(), member.email());
    }

    // --- Invitaciones ---

    @Test
    void anInvitationDoesNotCarryTheMemberListOfItsSpace() {
        Invitacion invitation = invitacionRepository.save(
                new Invitacion(stored(admin.id()), stored(outsider.id()), space));

        for (Session who : new Session[] {admin, outsider}) {
            HttpResponse<String> response = get("/api/invitaciones/" + invitation.getId(), who);
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(json(response).get("local").get("nombre").asText()).isEqualTo("Space");
            assertThat(response.body()).as(who.email()).doesNotContain(member.email());
        }
        HttpResponse<String> received = get("/api/invitaciones/recibidas/" + outsider.id(), outsider);
        assertThat(received.body()).doesNotContain(member.email());
    }

    // --- Utilidades ---

    private HttpResponse<String> get(String path, Session who) {
        HttpResponse<String> response = send("GET", path, null, who.token());
        assertThat(response.statusCode()).as(path).isEqualTo(200);
        return response;
    }

    /** El local de la prueba dentro de una lista de locales. */
    private JsonNode spaceIn(String path, Session who) {
        for (JsonNode seen : json(get(path, who))) {
            if (seen.get("id").asLong() == space.getId()) {
                return seen;
            }
        }
        throw new AssertionError("El local no aparece en " + path);
    }

    private JsonNode bandIn(String path, Session who) {
        for (JsonNode seen : json(get(path, who))) {
            if (seen.get("id").asLong() == band.getId()) {
                return seen;
            }
        }
        throw new AssertionError("La banda no aparece en " + path);
    }

    private static Set<String> membersOf(JsonNode localJson) {
        Set<String> emails = new HashSet<>();
        localJson.get("usuarioLocales").forEach(m -> emails.add(m.get("usuario").get("email").asText()));
        return emails;
    }

    private static Set<String> bandMembers(JsonNode bandJson) {
        Set<String> emails = new HashSet<>();
        bandJson.get("miembros").forEach(m -> emails.add(m.get("email").asText()));
        return emails;
    }
}
