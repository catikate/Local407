package com.example.demo.security;

import com.example.demo.model.Local;
import com.example.demo.model.UsuarioLocal;
import com.example.demo.repository.LocalRepository;
import com.example.demo.repository.UsuarioLocalRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.net.http.HttpResponse;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Cada persona ve en la lista y por id solo a quienes comparten algún local con ella (y a sí
 * misma). A quien no comparte local se le encuentra únicamente por su correo exacto.
 * Reglas en docs/PERMISSIONS.md.
 *
 * "admin" administra el local y "member" es miembro; "outsider" no pertenece a él.
 */
class UserVisibilityTest extends HttpSecurityTestBase {

    @Autowired private LocalRepository localRepository;
    @Autowired private UsuarioLocalRepository usuarioLocalRepository;

    private Session admin, member, outsider, stranger;

    @BeforeEach
    void createWorld() {
        admin = register();
        member = register();
        outsider = register();
        stranger = register();
        Local space = localRepository.save(new Local("Space", stored(admin.id())));
        usuarioLocalRepository.save(new UsuarioLocal(stored(admin.id()), space));
        usuarioLocalRepository.save(new UsuarioLocal(stored(member.id()), space));
        // "outsider" tiene su propio local, que no comparte con nadie de arriba
        Local other = localRepository.save(new Local("Other", stored(outsider.id())));
        usuarioLocalRepository.save(new UsuarioLocal(stored(outsider.id()), other));
    }

    @Test
    void theListHoldsOnlyYouAndThePeopleSharingASpaceWithYou() {
        assertThat(listed(admin)).containsExactlyInAnyOrder(admin.id(), member.id());
        assertThat(listed(member)).containsExactlyInAnyOrder(admin.id(), member.id());
        assertThat(listed(outsider)).containsExactly(outsider.id());
        assertThat(listed(stranger)).containsExactly(stranger.id());
    }

    @Test
    void theListDoesNotRevealOtherEmails() {
        String body = send("GET", "/api/usuarios", null, outsider.token()).body();

        assertThat(body).contains(outsider.email())
                .doesNotContain(admin.email(), member.email(), stranger.email());
    }

    @Test
    void anAdminCountsAsSharingTheSpaceEvenWithoutAMembershipRow() {
        usuarioLocalRepository.deleteById(
                new UsuarioLocal.UsuarioLocalId(admin.id(), localRepository.findByAdminId(admin.id()).get(0).getId()));

        assertThat(listed(member)).contains(admin.id());
        assertThat(listed(admin)).contains(member.id());
    }

    @Test
    void lookupByIdWorksForYouAndYourSpaceMatesOnly() {
        assertThat(statusOf("/api/usuarios/" + member.id(), admin)).isEqualTo(200);
        assertThat(statusOf("/api/usuarios/" + admin.id(), member)).isEqualTo(200);
        assertThat(statusOf("/api/usuarios/" + outsider.id(), outsider)).isEqualTo(200);

        // Igual que si no existiera, para que no sirva para recorrer ids
        assertThat(statusOf("/api/usuarios/" + member.id(), outsider)).isEqualTo(404);
        assertThat(statusOf("/api/usuarios/" + outsider.id(), admin)).isEqualTo(404);
        assertThat(statusOf("/api/usuarios/" + 999_999, admin)).isEqualTo(404);
        assertThat(send("GET", "/api/usuarios/" + member.id(), null, outsider.token()).body())
                .doesNotContain(member.email());
    }

    @Test
    void anyLoggedInUserCanFindSomeoneByTheirExactEmail() {
        HttpResponse<String> response = send("GET", "/api/usuarios/email/" + stranger.email(), null, admin.token());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(json(response).get("id").asLong()).isEqualTo(stranger.id());
        assertThat(statusOf("/api/usuarios/email/nobody-" + stranger.id() + "@test.local", admin)).isEqualTo(404);
    }

    @Test
    void theUserEndpointsStillNeedLogin() {
        for (String path : new String[] {"/api/usuarios", "/api/usuarios/" + admin.id(),
                "/api/usuarios/email/" + admin.email()}) {
            assertThat(send("GET", path, null, null).statusCode()).as(path).isIn(401, 403);
        }
    }

    private Set<Long> listed(Session who) {
        HttpResponse<String> response = send("GET", "/api/usuarios", null, who.token());
        assertThat(response.statusCode()).isEqualTo(200);
        Set<Long> ids = new HashSet<>();
        for (JsonNode user : json(response)) {
            ids.add(user.get("id").asLong());
        }
        return ids;
    }

    private int statusOf(String path, Session who) {
        return send("GET", path, null, who.token()).statusCode();
    }
}
