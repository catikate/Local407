package com.example.demo.security;

import com.example.demo.repository.NotificacionRepository;
import com.example.demo.repository.ReservaRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

import java.net.http.HttpResponse;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Reservas sin banda (ensayos personales y shows personales). No hay a quién avisar, y eso
 * no puede impedir crearlas. Se prueban por HTTP porque el fallo estaba en la transacción
 * que comparten la reserva y sus avisos.
 */
class BookingWithoutBandTest extends HttpSecurityTestBase {

    @Autowired private ReservaRepository reservaRepository;
    @Autowired private NotificacionRepository notificacionRepository;

    @ParameterizedTest
    @ValueSource(strings = {"ENSAYO", "SHOW_PERSONAL"})
    void aBookingWithoutABandIsSavedAndNotifiesNobody(String type) {
        Session member = register();
        long spaceId = newSpace(member);
        long notificationsBefore = notificacionRepository.count();

        HttpResponse<String> response = book(member, spaceId, type, null);

        assertThat(response.statusCode()).isEqualTo(201);
        long id = json(response).get("id").asLong();
        assertThat(reservaRepository.findById(id)).isPresent();
        assertThat(notificacionRepository.count()).isEqualTo(notificationsBefore);
        // También sale en el calendario y se puede cancelar
        LocalDateTime start = reservaRepository.findById(id).orElseThrow().getFechaInicio();
        HttpResponse<String> calendar = send("GET", "/api/reservas/usuario/" + member.id()
                + "/calendario?year=" + start.getYear() + "&month=" + start.getMonthValue(),
                null, member.token());
        assertThat(calendar.statusCode()).isEqualTo(200);
        assertThat(json(calendar).findValues("id")).anyMatch(node -> node.asLong() == id);
        assertThat(send("DELETE", "/api/reservas/" + id, null, member.token()).statusCode())
                .isEqualTo(204);
    }

    @Test
    void aBandBookingStillNotifiesTheOtherMembers() {
        Session creator = register();
        Session mate = register();
        long spaceId = newSpace(creator);
        assertThat(send("POST", "/api/locales/" + spaceId + "/usuarios/" + mate.id(), null,
                creator.token()).statusCode()).isEqualTo(200);
        HttpResponse<String> band = send("POST", "/api/bandas",
                Map.of("nombre", "Band", "local", Map.of("id", spaceId)), creator.token());
        long bandId = json(band).get("id").asLong();
        assertThat(send("POST", "/api/bandas/" + bandId + "/miembros/" + mate.id(), null,
                creator.token()).statusCode()).isEqualTo(200);

        assertThat(book(creator, spaceId, "ENSAYO", bandId).statusCode()).isEqualTo(201);

        assertThat(notificacionRepository.findByUsuarioIdOrderByCreatedAtDesc(mate.id())).hasSize(1);
        assertThat(notificacionRepository.findByUsuarioIdOrderByCreatedAtDesc(creator.id())).isEmpty();
    }

    private long newSpace(Session admin) {
        HttpResponse<String> response = send("POST", "/api/locales", Map.of("nombre", "Space"), admin.token());
        assertThat(response.statusCode()).isEqualTo(201);
        return json(response).get("id").asLong();
    }

    private HttpResponse<String> book(Session who, long spaceId, String type, Long bandId) {
        LocalDateTime start = LocalDateTime.now().plusDays(20).truncatedTo(ChronoUnit.HOURS);
        Map<String, Object> body = new HashMap<>(Map.of(
                "tipoEvento", type,
                "local", Map.of("id", spaceId),
                "fechaInicio", start.toString(),
                "fechaFin", start.plusHours(1).toString(),
                "esReservaDiaCompleto", false));
        if (bandId != null) {
            body.put("banda", Map.of("id", bandId));
        }
        return send("POST", "/api/reservas", body, who.token());
    }
}
