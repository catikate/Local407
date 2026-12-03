package com.example.demo.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.http.HttpResponse;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * La lista "compartidas", que usan las pantallas de reservas, inicio y calendario: las
 * reservas propias, las de los locales propios y las de las bandas propias.
 *
 * "creator" administra el local; "mate" es miembro y forma la banda con creator.
 */
class BookingListTest extends HttpSecurityTestBase {

    private Session creator, mate, stranger;
    private long spaceId, bandId;
    private final LocalDateTime start = LocalDateTime.of(2031, 3, 10, 10, 0);

    @BeforeEach
    void createWorld() {
        creator = register();
        mate = register();
        stranger = register();
        spaceId = created("/api/locales", Map.of("nombre", "Space"), creator);
        add("/api/locales/" + spaceId + "/usuarios/" + mate.id(), creator);
        bandId = created("/api/bandas", Map.of("nombre", "Band", "local", Map.of("id", spaceId)), creator);
        add("/api/bandas/" + bandId + "/miembros/" + mate.id(), creator);
        // El desconocido tiene su propio local: su lista no está vacía por no tener ninguno
        created("/api/locales", Map.of("nombre", "Other"), stranger);
    }

    @Test
    void aPersonalShowWithoutASpaceIsListedOnlyForItsCreator() {
        long show = book(creator, "SHOW_PERSONAL", null, null, 0);

        assertThat(list(creator)).containsExactly(show);
        assertThat(list(mate)).isEmpty();
        assertThat(list(stranger)).isEmpty();
    }

    @Test
    void aBandShowWithoutASpaceIsListedForTheBand() {
        long show = book(creator, "SHOW", null, bandId, 0);

        assertThat(list(creator)).containsExactly(show);
        assertThat(list(mate)).containsExactly(show);
        assertThat(list(stranger)).isEmpty();
    }

    @Test
    void aBookingThatMatchesSeveralRulesIsListedOnce() {
        // Propia, de su local y de su banda
        long rehearsal = book(creator, "ENSAYO", spaceId, bandId, 0);
        long others = book(mate, "ENSAYO", spaceId, null, 1);

        assertThat(list(creator)).containsExactlyInAnyOrder(rehearsal, others);
        assertThat(list(stranger)).isEmpty();
    }

    @Test
    void afterLeavingASpaceOnlyTheirOwnBookingsStayListed() {
        long ownBandRehearsal = book(mate, "ENSAYO", spaceId, bandId, 0);
        long othersInSpace = book(creator, "ENSAYO", spaceId, null, 1);
        long bandShow = book(creator, "SHOW", null, bandId, 2);
        assertThat(list(mate)).containsExactlyInAnyOrder(ownBandRehearsal, othersInSpace, bandShow);

        assertThat(send("DELETE", "/api/locales/" + spaceId + "/usuarios/" + mate.id(), null,
                mate.token()).statusCode()).isEqualTo(200);

        // Al salir deja la banda y el local. Lo suyo lo sigue viendo, como en GET /api/reservas
        assertThat(list(mate)).containsExactly(ownBandRehearsal);
    }

    private List<Long> list(Session who) {
        HttpResponse<String> response = send("GET", "/api/reservas/usuario/" + who.id() + "/compartidas",
                null, who.token());
        assertThat(response.statusCode()).isEqualTo(200);
        List<Long> ids = new ArrayList<>();
        json(response).forEach(booking -> ids.add(booking.get("id").asLong()));
        return ids;
    }

    private long book(Session who, String type, Long space, Long band, int daysLater) {
        Map<String, Object> body = new HashMap<>(Map.of(
                "tipoEvento", type,
                "fechaInicio", start.plusDays(daysLater).toString(),
                "fechaFin", start.plusDays(daysLater).plusHours(1).toString(),
                "esReservaDiaCompleto", false));
        if (space != null) {
            body.put("local", Map.of("id", space));
        }
        if (band != null) {
            body.put("banda", Map.of("id", band));
        }
        return created("/api/reservas", body, who);
    }

    private long created(String path, Object body, Session who) {
        HttpResponse<String> response = send("POST", path, body, who.token());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return json(response).get("id").asLong();
    }

    private void add(String path, Session who) {
        assertThat(send("POST", path, null, who.token()).statusCode()).isEqualTo(200);
    }
}
