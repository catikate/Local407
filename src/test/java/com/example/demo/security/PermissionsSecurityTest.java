package com.example.demo.security;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Comprueba docs/PERMISSIONS.md.
 *
 * Reparto: "admin" administra el local; "owner", "member" y "bandmate" están en
 * usuario_local; owner y bandmate forman la banda;
 * "borrower" no tiene relación con el local: solo recibe un préstamo; "outsider"
 * administra otro local y no tiene nada que ver con este.
 */
class PermissionsSecurityTest extends HttpSecurityTestBase {

    @Autowired private LocalRepository localRepository;
    @Autowired private UsuarioLocalRepository usuarioLocalRepository;
    @Autowired private BandaRepository bandaRepository;
    @Autowired private ItemRepository itemRepository;
    @Autowired private PrestamoRepository prestamoRepository;
    @Autowired private ReservaRepository reservaRepository;
    @Autowired private ReservaAprobacionRepository aprobacionRepository;
    @Autowired private NotificacionRepository notificacionRepository;
    @Autowired private InvitacionRepository invitacionRepository;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlerMapping;

    private Session admin, owner, member, bandmate, borrower, outsider;
    private Local space, otherSpace;
    private Banda band;
    private Item item, bandItem;
    private Prestamo loan;
    private Reserva booking, fullDay;
    private ReservaAprobacion approval;
    private Notificacion notification;
    private Invitacion invitation;
    private LocalDateTime day;

    @BeforeEach
    void createWorld() {
        admin = register();
        owner = register();
        member = register();
        bandmate = register();
        borrower = register();
        outsider = register();

        space = localRepository.save(new Local("Space", stored(admin.id())));
        otherSpace = localRepository.save(new Local("Other space", stored(outsider.id())));
        for (Session s : new Session[] {owner, member, bandmate}) {
            usuarioLocalRepository.save(new UsuarioLocal(stored(s.id()), space));
        }
        Banda newBand = new Banda("Band", space);
        newBand.setMiembros(new HashSet<>(Set.of(stored(owner.id()), stored(bandmate.id()))));
        band = bandaRepository.save(newBand);

        item = newItem("Amp");
        item.setPropietarioUsuario(stored(owner.id()));
        item = itemRepository.save(item);
        bandItem = itemRepository.save(new Item(band, "Mic", 1, space));

        Prestamo newLoan = new Prestamo(item, stored(owner.id()), LocalDateTime.now().plusDays(7));
        newLoan.setPrestadoAUsuario(stored(borrower.id()));
        loan = prestamoRepository.save(newLoan);

        day = LocalDate.now().plusDays(20 + new Random().nextInt(1000)).atStartOfDay();
        booking = reservaRepository.save(newBooking(day.plusHours(10), day.plusHours(12), false,
                ReservaEstado.CONFIRMADA));
        fullDay = reservaRepository.save(newBooking(day.plusDays(1), day.plusDays(1).plusHours(23), true,
                ReservaEstado.PENDIENTE_APROBACIONES));
        ReservaAprobacion newApproval = new ReservaAprobacion();
        newApproval.setReserva(fullDay);
        newApproval.setUsuario(stored(member.id()));
        approval = aprobacionRepository.save(newApproval);

        notification = notificacionRepository.save(new Notificacion(
                stored(owner.id()), TipoNotificacion.values()[0], "Title", "Message"));
        // Enviada por quien no es admin, como las anteriores a esta regla
        invitation = invitacionRepository.save(
                new Invitacion(stored(member.id()), stored(borrower.id()), space));
    }

    private Item newItem(String description) {
        Item newItem = new Item();
        newItem.setDescripcion(description);
        newItem.setCantidad(1);
        newItem.setLocalOriginal(space);
        newItem.setLocalActual(space);
        return newItem;
    }

    private Reserva newBooking(LocalDateTime from, LocalDateTime to, boolean wholeDay, ReservaEstado state) {
        Reserva reserva = new Reserva();
        reserva.setUsuario(stored(owner.id()));
        reserva.setLocal(space);
        reserva.setBanda(band);
        reserva.setTipoEvento(TipoEvento.ENSAYO);
        reserva.setFechaInicio(from);
        reserva.setFechaFin(to);
        reserva.setEsReservaDiaCompleto(wholeDay);
        reserva.setEstado(state);
        return reserva;
    }

    private static Map<String, Object> ref(Long id) {
        return Map.of("id", id);
    }

    private static Map<String, Object> ref(Session session) {
        return Map.of("id", session.id());
    }

    private int status(String method, String path, Object body, Session who) {
        return send(method, path, body, who.token()).statusCode();
    }

    private List<Long> ids(String path, Session who) {
        HttpResponse<String> response = send("GET", path, null, who.token());
        assertThat(response.statusCode()).as(path).isEqualTo(200);
        List<Long> ids = new ArrayList<>();
        json(response).forEach(node -> ids.add(node.get("id").asLong()));
        return ids;
    }

    private void allowed(String path, Session... who) {
        for (Session s : who) {
            assertThat(status("GET", path, null, s)).as(path + " " + s.id()).isEqualTo(200);
        }
    }

    private void forbidden(String method, String path, Object body, Session... who) {
        for (Session s : who) {
            assertThat(status(method, path, body, s)).as(method + " " + path + " " + s.id()).isEqualTo(403);
        }
    }

    private Map<String, Object> itemBody(Map<String, Object> ownerField) {
        Map<String, Object> body = new HashMap<>(Map.of("descripcion", "New", "cantidad", 2,
                "localOriginal", ref(space.getId()), "localActual", ref(space.getId())));
        body.putAll(ownerField);
        return body;
    }

    private Map<String, Object> loanBody(Long itemId) {
        return new HashMap<>(Map.of("item", ref(itemId), "prestadoPor", ref(outsider),
                "prestadoAUsuario", ref(member), "localDestino", ref(space.getId()),
                "fechaDevolucionEsperada", day.toString()));
    }

    private Map<String, Object> bookingBody(LocalDateTime from, LocalDateTime to, boolean wholeDay) {
        return new HashMap<>(Map.of("usuario", ref(outsider), "local", ref(space.getId()),
                "banda", ref(band.getId()), "tipoEvento", "ENSAYO", "esReservaDiaCompleto", wholeDay,
                "fechaInicio", from.toString(), "fechaFin", to.toString(), "estado", "APROBADA"));
    }

    // --- Cobertura: todos los endpoints tienen una decisión para alguien sin relación ---

    private enum Outsider {
        FORBIDDEN,   // 403
        FILTERED,    // 200 sin ningún dato del local
        OPEN         // abierto a cualquier usuario autenticado (documentado)
    }

    @Test
    void everyEndpointHasADecisionForAnUnrelatedUser() {
        Map<String, Outsider> expected = new TreeMap<>();
        String[] forbidden = {
                "GET /api/items/{id}", "GET /api/items/usuario/{usuarioId}", "GET /api/items/local/{localId}",
                "GET /api/items/prestado/{prestadoAId}", "GET /api/items/usuario/{usuarioId}/locales",
                "POST /api/items", "PUT /api/items/{id}", "DELETE /api/items/{id}",
                "GET /api/prestamos/{id}", "GET /api/prestamos/prestado-por/{usuarioId}",
                "GET /api/prestamos/prestado-a-usuario/{usuarioId}", "GET /api/prestamos/prestado-a-banda/{bandaId}",
                "POST /api/prestamos", "PUT /api/prestamos/{id}", "PUT /api/prestamos/{id}/devolver",
                "POST /api/prestamos/{id}/aviso-devolucion", "DELETE /api/prestamos/{id}",
                "GET /api/reservas/{id}", "GET /api/reservas/usuario/{usuarioId}",
                "GET /api/reservas/usuario/{usuarioId}/compartidas", "GET /api/reservas/usuario/{usuarioId}/calendario",
                "GET /api/reservas/local/{localId}", "GET /api/reservas/{id}/aprobaciones",
                "GET /api/reservas/aprobaciones/pendientes/usuario/{usuarioId}",
                "POST /api/reservas", "PUT /api/reservas/{id}", "DELETE /api/reservas/{id}",
                "PUT /api/reservas/aprobaciones/{aprobacionId}",
                "GET /api/notifications/usuario/{usuarioId}", "GET /api/notifications/usuario/{usuarioId}/unread",
                "GET /api/notifications/usuario/{usuarioId}/unread/count",
                "PATCH /api/notifications/{id}/read", "PATCH /api/notifications/usuario/{usuarioId}/read-all",
                "DELETE /api/notifications/{id}",
                "PUT /api/bandas/{id}", "DELETE /api/bandas/{id}",
                "POST /api/bandas/{bandaId}/miembros/{usuarioId}", "DELETE /api/bandas/{bandaId}/miembros/{usuarioId}",
                "POST /api/bandas",
                "GET /api/locales/admin/{adminId}", "PUT /api/locales/{id}", "DELETE /api/locales/{id}",
                "POST /api/locales/{localId}/usuarios/{usuarioId}",
                "PUT /api/locales/{localId}/admin/{usuarioId}",
                "DELETE /api/locales/{localId}/usuarios/{usuarioId}",
                "GET /api/invitaciones/{id}", "GET /api/invitaciones/enviadas/{deId}",
                "GET /api/invitaciones/recibidas/{aId}", "GET /api/invitaciones/local/{localId}",
                "POST /api/invitaciones", "PUT /api/invitaciones/{id}", "DELETE /api/invitaciones/{id}",
                "GET /api/usuario-locales/usuario/{usuarioId}", "GET /api/usuario-locales/local/{localId}",
                "POST /api/usuario-locales", "DELETE /api/usuario-locales/usuario/{usuarioId}/local/{localId}",
                "PUT /api/usuarios/{id}", "DELETE /api/usuarios/{id}",
        };
        for (String endpoint : forbidden) {
            expected.put(endpoint, Outsider.FORBIDDEN);
        }
        for (String endpoint : new String[] {
                "GET /api/items", "GET /api/prestamos", "GET /api/prestamos/item/{itemId}",
                "GET /api/prestamos/estado/{estado}", "GET /api/prestamos/vencidos",
                "PUT /api/prestamos/actualizar-vencidos", "GET /api/reservas", "GET /api/reservas/estado/{estado}",
                "GET /api/invitaciones", "GET /api/invitaciones/estado/{estado}", "GET /api/usuario-locales"}) {
            expected.put(endpoint, Outsider.FILTERED);
        }
        for (String endpoint : new String[] {
                "GET /api/bandas", "GET /api/bandas/{id}", "GET /api/bandas/local/{localId}",
                "GET /api/bandas/search",
                "GET /api/locales", "GET /api/locales/{id}", "POST /api/locales",
                "GET /api/usuarios", "GET /api/usuarios/{id}", "GET /api/usuarios/email/{email}",
                "GET /api/notifications/{id}"}) { // 501, no implementado
            expected.put(endpoint, Outsider.OPEN);
        }

        Set<String> mapped = new TreeSet<>();
        handlerMapping.getHandlerMethods().keySet().forEach(info -> {
            for (String pattern : info.getPatternValues()) {
                if (pattern.startsWith("/api/") && !pattern.startsWith("/api/auth/")) {
                    for (RequestMethod m : info.getMethodsCondition().getMethods()) {
                        mapped.add(m.name() + " " + pattern);
                    }
                }
            }
        });
        assertThat(expected.keySet()).containsExactlyInAnyOrderElementsOf(mapped);

        expected.forEach((endpoint, decision) -> {
            if (decision == Outsider.OPEN) {
                return;
            }
            String[] parts = endpoint.split(" ");
            HttpResponse<String> response = send(parts[0], outsiderPath(parts[1]),
                    outsiderBody(endpoint), outsider.token());

            if (decision == Outsider.FORBIDDEN) {
                assertThat(response.statusCode()).as(endpoint + " " + response.body()).isEqualTo(403);
            } else {
                assertThat(response.statusCode()).as(endpoint).isEqualTo(200);
                if (parts[0].equals("GET")) {
                    assertThat(response.body()).as(endpoint)
                            .doesNotContain(owner.email(), member.email(), borrower.email());
                }
            }
        });

        // Ninguno de los intentos anteriores ha cambiado nada
        assertThat(itemRepository.findById(item.getId()).orElseThrow().getDescripcion()).isEqualTo("Amp");
        assertThat(prestamoRepository.findById(loan.getId()).orElseThrow().getEstado())
                .isEqualTo(EstadoPrestamo.ACTIVO);
        assertThat(reservaRepository.findById(booking.getId())).isPresent();
        assertThat(aprobacionRepository.findById(approval.getId()).orElseThrow().getAprobada()).isNull();
        assertThat(notificacionRepository.findById(notification.getId()).orElseThrow().getIsRead()).isFalse();
        assertThat(bandaRepository.findByMiembrosId(owner.id())).hasSize(1);
        assertThat(bandaRepository.findByMiembrosId(outsider.id())).isEmpty();
        assertThat(bandaRepository.findByLocalId(space.getId())).hasSize(1);
        assertThat(localRepository.findById(space.getId()).orElseThrow().getNombre()).isEqualTo("Space");
        assertThat(invitacionRepository.findById(invitation.getId()).orElseThrow().getEstado())
                .isEqualTo(InvitacionEstado.PENDIENTE);
        assertThat(usuarioLocalRepository.findByLocalId(space.getId())).hasSize(3);
    }

    private String outsiderPath(String pattern) {
        long id = pattern.startsWith("/api/items") ? item.getId()
                : pattern.startsWith("/api/prestamos") ? loan.getId()
                : pattern.startsWith("/api/reservas") ? booking.getId()
                : pattern.startsWith("/api/notifications") ? notification.getId()
                : pattern.startsWith("/api/bandas") ? band.getId()
                : pattern.startsWith("/api/locales") ? space.getId()
                : pattern.startsWith("/api/invitaciones") ? invitation.getId()
                : owner.id();
        String estado = pattern.startsWith("/api/prestamos") ? "ACTIVO"
                : pattern.startsWith("/api/reservas") ? "CONFIRMADA" : "PENDIENTE";
        String path = pattern.replace("{id}", String.valueOf(id))
                .replace("{usuarioId}", String.valueOf(owner.id()))
                .replace("{adminId}", String.valueOf(admin.id()))
                .replace("{deId}", String.valueOf(member.id()))
                .replace("{aId}", String.valueOf(borrower.id()))
                .replace("{prestadoAId}", String.valueOf(borrower.id()))
                .replace("{localId}", String.valueOf(space.getId()))
                .replace("{bandaId}", String.valueOf(band.getId()))
                .replace("{itemId}", String.valueOf(item.getId()))
                .replace("{aprobacionId}", String.valueOf(approval.getId()))
                .replace("{estado}", estado);
        if (pattern.endsWith("/calendario")) {
            path += "?year=2027&month=1";
        } else if (pattern.startsWith("/api/notifications") && pattern.contains("{id}")) {
            path += "?usuarioId=" + owner.id();
        }
        return path;
    }

    private Object outsiderBody(String endpoint) {
        return switch (endpoint) {
            case "POST /api/items" -> itemBody(Map.of("propietarioUsuario", ref(outsider)));
            case "PUT /api/items/{id}" -> itemBody(Map.of("propietarioUsuario", ref(outsider)));
            case "POST /api/prestamos" -> loanBody(item.getId());
            case "PUT /api/prestamos/{id}" -> Map.of("estado", "DEVUELTO");
            case "POST /api/reservas", "PUT /api/reservas/{id}" ->
                    bookingBody(day.plusHours(14), day.plusHours(15), false);
            case "PUT /api/reservas/aprobaciones/{aprobacionId}" -> Map.of("aprobada", true);
            case "POST /api/bandas" -> Map.of("nombre", "Intruders", "local", ref(space.getId()));
            case "PUT /api/bandas/{id}" -> Map.of("nombre", "Hijacked", "local", ref(otherSpace.getId()));
            case "PUT /api/locales/{id}" -> Map.of("nombre", "Hijacked", "admin", ref(outsider));
            case "POST /api/invitaciones" -> Map.of("a", ref(member), "local", ref(space.getId()));
            case "PUT /api/invitaciones/{id}" -> Map.of("estado", "ACEPTADA");
            case "POST /api/usuario-locales" -> Map.of("usuario", ref(outsider), "local", ref(space.getId()));
            case "PUT /api/usuarios/{id}" -> Map.of("nombre", "Hijacked");
            default -> null;
        };
    }

    // --- Items ---

    @Test
    void itemsAreVisibleToTheSpaceAndManagedOnlyByTheirOwner() {
        allowed("/api/items/" + item.getId(), owner, member, admin, bandmate);
        forbidden("GET", "/api/items/" + item.getId(), null, borrower, outsider);
        assertThat(ids("/api/items", member)).contains(item.getId(), bandItem.getId());

        // Ni los demás usuarios del local ni su admin gestionan el equipo de otra persona
        forbidden("PUT", "/api/items/" + item.getId(), itemBody(Map.of()), member, admin, bandmate);
        forbidden("DELETE", "/api/items/" + item.getId(), null, member, admin, bandmate);
        // El equipo de una banda lo gestiona cualquiera de sus miembros, no el admin del local
        forbidden("PUT", "/api/items/" + bandItem.getId(), itemBody(Map.of()), member, admin);
        assertThat(status("PUT", "/api/items/" + bandItem.getId(), itemBody(Map.of()), bandmate)).isEqualTo(200);
        assertThat(status("DELETE", "/api/items/" + bandItem.getId(), null, owner)).isEqualTo(204);
    }

    @Test
    void creatingOrUpdatingAnItemCannotOverwriteOrChangeItsOwner() {
        Map<String, Object> create = itemBody(Map.of("propietarioUsuario", ref(member)));
        create.put("id", item.getId());

        HttpResponse<String> created = send("POST", "/api/items", create, member.token());

        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(json(created).get("id").asLong()).isNotEqualTo(item.getId());
        assertThat(itemRepository.findById(item.getId()).orElseThrow().getDescripcion()).isEqualTo("Amp");

        // No se puede crear en nombre de otro, de una banda ajena o en un local ajeno
        forbidden("POST", "/api/items", itemBody(Map.of("propietarioUsuario", ref(owner))), member);
        forbidden("POST", "/api/items", itemBody(Map.of("propietarioBanda", ref(band.getId()))), member);
        Map<String, Object> foreignSpace = itemBody(Map.of("propietarioUsuario", ref(member)));
        foreignSpace.put("localActual", ref(otherSpace.getId()));
        forbidden("POST", "/api/items", foreignSpace, member);

        assertThat(status("PUT", "/api/items/" + item.getId(),
                itemBody(Map.of("propietarioUsuario", ref(outsider))), owner)).isEqualTo(200);
        Item after = itemRepository.findById(item.getId()).orElseThrow();
        assertThat(after.getPropietarioUsuario().getId()).isEqualTo(owner.id());
        assertThat(after.getDescripcion()).isEqualTo("New");
    }

    // --- Préstamos ---

    @Test
    void loansAreVisibleOnlyToThePartiesAndManagedByTheLender() {
        String path = "/api/prestamos/" + loan.getId();
        allowed(path, owner, borrower);
        forbidden("GET", path, null, member, admin, bandmate, outsider);
        assertThat(ids("/api/prestamos", borrower)).containsExactly(loan.getId());
        assertThat(ids("/api/prestamos", member)).isEmpty();

        forbidden("PUT", path + "/devolver", null, borrower, member, admin);
        forbidden("PUT", path, Map.of("notas", "x"), borrower, member, admin);
        forbidden("DELETE", path, null, borrower, member, admin);

        assertThat(status("PUT", path, Map.of("notas", "Cuidado"), owner)).isEqualTo(200);
        Prestamo after = prestamoRepository.findById(loan.getId()).orElseThrow();
        assertThat(after.getNotas()).isEqualTo("Cuidado");
        assertThat(after.getEstado()).isEqualTo(EstadoPrestamo.ACTIVO);
        assertThat(status("PUT", path + "/devolver", null, owner)).isEqualTo(200);
        assertThat(status("DELETE", path, null, owner)).isEqualTo(204);
    }

    @Test
    void anOverdueBandLoanIsSeenAndManagedByTheWholeBandButNotByTheBorrower() {
        Prestamo overdue = new Prestamo(bandItem, stored(owner.id()), LocalDateTime.now().minusDays(2));
        overdue.setPrestadoAUsuario(stored(borrower.id()));
        overdue.setEstado(EstadoPrestamo.VENCIDO);
        overdue = prestamoRepository.save(overdue);
        String path = "/api/prestamos/" + overdue.getId();

        // The lender, a bandmate who did not lend it, and the borrower all see it...
        assertThat(ids("/api/prestamos", bandmate)).contains(overdue.getId());
        assertThat(ids("/api/prestamos", borrower)).contains(overdue.getId());
        // ...but only the people who manage the item are told they can act on it
        assertThat(canManage(path, owner)).isTrue();
        assertThat(canManage(path, bandmate)).isTrue();
        assertThat(canManage(path, borrower)).isFalse();
        JsonNode inList = json(send("GET", "/api/prestamos", null, bandmate.token()));
        for (JsonNode loanNode : inList) {
            if (loanNode.get("id").asLong() == overdue.getId()) {
                assertThat(loanNode.get("puedeGestionar").asBoolean()).isTrue();
            }
        }

        forbidden("PUT", path + "/devolver", null, borrower);
        assertThat(status("PUT", path + "/devolver", null, bandmate)).isEqualTo(200);
        assertThat(prestamoRepository.findById(overdue.getId()).orElseThrow().getEstado())
                .isEqualTo(EstadoPrestamo.DEVUELTO);
    }

    private boolean canManage(String path, Session who) {
        return json(send("GET", path, null, who.token())).get("puedeGestionar").asBoolean();
    }

    @Test
    void onlyWhoHoldsTheItemCanReportItReturnedAndTheLoanStaysOpenUntilTheLenderConfirms() {
        String path = "/api/prestamos/" + loan.getId();
        forbidden("POST", path + "/aviso-devolucion", null, owner, member, admin, bandmate, outsider);
        assertThat(notificacionRepository.findByUsuarioIdAndTypeOrderByCreatedAtDesc(
                owner.id(), TipoNotificacion.ITEM_STATUS_CHANGED)).isEmpty();

        assertThat(status("POST", path + "/aviso-devolucion", null, borrower)).isEqualTo(204);

        // Sigue abierto. Quien lo presta, que además es el dueño del item, recibe un único aviso
        assertThat(prestamoRepository.findById(loan.getId()).orElseThrow().getEstado())
                .isEqualTo(EstadoPrestamo.ACTIVO);
        assertThat(notificacionRepository.findByUsuarioIdAndTypeOrderByCreatedAtDesc(
                owner.id(), TipoNotificacion.ITEM_STATUS_CHANGED)).hasSize(1);
        assertThat(notificacionRepository.findByUsuarioIdAndTypeOrderByCreatedAtDesc(
                borrower.id(), TipoNotificacion.ITEM_STATUS_CHANGED)).isEmpty();

        // Quien lo recibe sigue sin poder cerrarlo; al confirmarlo quien lo presta ya no se puede avisar
        forbidden("PUT", path + "/devolver", null, borrower);
        assertThat(status("PUT", path + "/devolver", null, owner)).isEqualTo(200);
        assertThat(status("POST", path + "/aviso-devolucion", null, borrower)).isEqualTo(400);
    }

    @Test
    void aBandMemberCanReportABandLoanReturnedAndTheLenderIsNotified() {
        Item pedal = newItem("Pedal");
        pedal.setPropietarioUsuario(stored(member.id()));
        pedal = itemRepository.save(pedal);
        Prestamo bandLoan = new Prestamo(pedal, stored(member.id()), LocalDateTime.now().plusDays(7));
        bandLoan.setPrestadoABanda(band);
        bandLoan = prestamoRepository.save(bandLoan);
        String path = "/api/prestamos/" + bandLoan.getId() + "/aviso-devolucion";

        forbidden("POST", path, null, member, admin, borrower, outsider);
        assertThat(status("POST", path, null, bandmate)).isEqualTo(204);

        assertThat(notificacionRepository.findByUsuarioIdAndTypeOrderByCreatedAtDesc(
                member.id(), TipoNotificacion.ITEM_STATUS_CHANGED)).hasSize(1);
        assertThat(prestamoRepository.findById(bandLoan.getId()).orElseThrow().getEstado())
                .isEqualTo(EstadoPrestamo.ACTIVO);
    }

    @Test
    void onlyWhoManagesAnItemCanLendItAndTheLenderIsTheAuthenticatedUser() {
        forbidden("POST", "/api/prestamos", loanBody(bandItem.getId()), member, admin);
        Map<String, Object> body = loanBody(bandItem.getId());
        body.put("id", loan.getId());
        body.put("estado", "DEVUELTO");

        HttpResponse<String> response = send("POST", "/api/prestamos", body, bandmate.token());

        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        JsonNode created = json(response);
        assertThat(created.get("id").asLong()).isNotEqualTo(loan.getId());
        assertThat(created.get("prestadoPor").get("id").asLong()).isEqualTo(bandmate.id());
        assertThat(created.get("estado").asText()).isEqualTo("ACTIVO");
        assertThat(prestamoRepository.findById(loan.getId()).orElseThrow().getPrestadoPor().getId())
                .isEqualTo(owner.id());
    }

    @Test
    void updatingOverdueLoansOnlyTouchesTheCallersLoans() {
        loan.setFechaDevolucionEsperada(LocalDateTime.now().minusDays(1));
        prestamoRepository.save(loan);

        assertThat(status("PUT", "/api/prestamos/actualizar-vencidos", null, member)).isEqualTo(200);
        assertThat(prestamoRepository.findById(loan.getId()).orElseThrow().getEstado())
                .isEqualTo(EstadoPrestamo.ACTIVO);

        assertThat(status("PUT", "/api/prestamos/actualizar-vencidos", null, owner)).isEqualTo(200);
        assertThat(prestamoRepository.findById(loan.getId()).orElseThrow().getEstado())
                .isEqualTo(EstadoPrestamo.VENCIDO);
    }

    // --- Reservas ---

    @Test
    void bookingsAreVisibleToTheSpaceEditedByTheirCreatorAndCancelledAlsoByTheAdmin() {
        String path = "/api/reservas/" + booking.getId();
        allowed(path, owner, member, admin, bandmate);
        forbidden("GET", path, null, borrower, outsider);
        assertThat(ids("/api/reservas", member)).contains(booking.getId());

        Map<String, Object> change = bookingBody(day.plusHours(10), day.plusHours(13), false);
        forbidden("PUT", path, change, member, admin, bandmate);
        // El admin puede cancelarla (SpaceAdminSecurityTest), pero no editarla
        forbidden("DELETE", path, null, member, bandmate);

        assertThat(status("PUT", path, change, owner)).isEqualTo(200);
        Reserva after = reservaRepository.findById(booking.getId()).orElseThrow();
        assertThat(after.getUsuario().getId()).isEqualTo(owner.id());
        assertThat(after.getEstado()).isEqualTo(ReservaEstado.CONFIRMADA);
        assertThat(after.getFechaFin()).isEqualTo(day.plusHours(13));
        assertThat(status("DELETE", path, null, owner)).isEqualTo(204);
    }

    @Test
    void newBookingsBelongToTheAuthenticatedUserAndNeverOverwrite() {
        Map<String, Object> body = bookingBody(day.plusHours(15), day.plusHours(16), false);
        body.put("id", booking.getId());

        HttpResponse<String> response = send("POST", "/api/reservas", body, member.token());

        // member no es miembro de la banda
        assertThat(response.statusCode()).isEqualTo(403);
        response = send("POST", "/api/reservas", body, bandmate.token());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        JsonNode created = json(response);
        assertThat(created.get("id").asLong()).isNotEqualTo(booking.getId());
        assertThat(created.get("usuario").get("id").asLong()).isEqualTo(bandmate.id());
        assertThat(created.get("estado").asText()).isEqualTo("CONFIRMADA");
    }

    @Test
    void editingCannotSkipTheFullDayApproval() {
        // Convertir una reserva normal en día completo
        assertThat(status("PUT", "/api/reservas/" + booking.getId(),
                bookingBody(day, day.plusHours(23), true), owner)).isEqualTo(409);
        // Cambiar de fecha una reserva de día completo
        assertThat(status("PUT", "/api/reservas/" + fullDay.getId(),
                bookingBody(day.plusDays(5), day.plusDays(5).plusHours(23), true), owner)).isEqualTo(409);

        // Sin cambiar el horario sí se puede editar, pero el estado no lo decide el cliente
        assertThat(status("PUT", "/api/reservas/" + fullDay.getId(),
                bookingBody(day.plusDays(1), day.plusDays(1).plusHours(23), true), owner)).isEqualTo(200);
        assertThat(reservaRepository.findById(fullDay.getId()).orElseThrow().getEstado())
                .isEqualTo(ReservaEstado.PENDIENTE_APROBACIONES);
        assertThat(reservaRepository.findById(booking.getId()).orElseThrow().getEsReservaDiaCompleto())
                .isFalse();
    }

    @Test
    void onlyTheAskedUserCanAnswerAnApproval() {
        String path = "/api/reservas/aprobaciones/" + approval.getId();
        forbidden("PUT", path, Map.of("aprobada", true), owner, admin, bandmate, outsider);

        assertThat(status("PUT", path, Map.of("aprobada", true), member)).isEqualTo(200);
        assertThat(reservaRepository.findById(fullDay.getId()).orElseThrow().getEstado())
                .isEqualTo(ReservaEstado.APROBADA);
    }

    // --- Notificaciones ---

    @Test
    void notificationsBelongToTheirRecipient() {
        String asOwner = "?usuarioId=" + owner.id();
        String asMember = "?usuarioId=" + member.id();
        forbidden("PATCH", "/api/notifications/" + notification.getId() + "/read" + asOwner, null, member, admin);
        // Con su propio usuarioId tampoco puede tocar una notificación ajena
        forbidden("PATCH", "/api/notifications/" + notification.getId() + "/read" + asMember, null, member);
        forbidden("DELETE", "/api/notifications/" + notification.getId() + asMember, null, member);
        forbidden("GET", "/api/notifications/usuario/" + owner.id(), null, member, admin);

        assertThat(status("PATCH", "/api/notifications/" + notification.getId() + "/read" + asOwner,
                null, owner)).isEqualTo(204);
        assertThat(status("DELETE", "/api/notifications/" + notification.getId() + asOwner, null, owner))
                .isEqualTo(204);
        assertThat(status("DELETE", "/api/notifications/" + notification.getId() + asOwner, null, owner))
                .isEqualTo(404);
    }

    // --- Bandas ---

    @Test
    void bandsAreManagedByTheirMembersAndTheSpaceAdmin() {
        String path = "/api/bandas/" + band.getId();
        Map<String, Object> change = Map.of("nombre", "Renamed", "local", ref(space.getId()),
                "miembros", List.of(ref(outsider)));
        forbidden("PUT", path, change, member, borrower);
        forbidden("DELETE", path, null, member, borrower);
        forbidden("POST", path + "/miembros/" + borrower.id(), null, member, borrower);
        forbidden("DELETE", path + "/miembros/" + owner.id(), null, member, borrower);

        assertThat(status("PUT", path, change, bandmate)).isEqualTo(200);
        // Editar no cambia los miembros: ni añade a nadie ni los borra
        assertThat(bandaRepository.findByMiembrosId(outsider.id())).isEmpty();
        assertThat(bandaRepository.findByMiembrosId(owner.id())).hasSize(1);
        assertThat(status("PUT", path, change, admin)).isEqualTo(200);
        // Moverla a un local ajeno no está permitido
        forbidden("PUT", path, Map.of("nombre", "Moved", "local", ref(otherSpace.getId())), bandmate);

        assertThat(status("POST", path + "/miembros/" + member.id(), null, bandmate)).isEqualTo(200);
        assertThat(status("DELETE", path + "/miembros/" + member.id(), null, member)).isEqualTo(200);
        assertThat(status("DELETE", path + "/miembros/" + bandmate.id(), null, admin)).isEqualTo(200);
    }

    @Test
    void newBandsNeedASpaceMemberAndStartWithOnlyTheirCreator() {
        Map<String, Object> body = Map.of("id", band.getId(), "nombre", "New", "local", ref(space.getId()),
                "miembros", List.of(ref(owner), ref(outsider)));
        forbidden("POST", "/api/bandas", body, borrower, outsider);

        HttpResponse<String> response = send("POST", "/api/bandas", body, member.token());

        assertThat(response.statusCode()).isEqualTo(201);
        long createdId = json(response).get("id").asLong();
        assertThat(createdId).isNotEqualTo(band.getId());
        assertThat(bandaRepository.findById(band.getId()).orElseThrow().getNombre()).isEqualTo("Band");
        assertThat(bandaRepository.findByMiembrosId(member.id())).extracting(Banda::getId)
                .containsExactly(createdId);
        assertThat(bandaRepository.findByMiembrosId(owner.id())).hasSize(1);
        assertThat(bandaRepository.findByMiembrosId(outsider.id())).isEmpty();
    }

    @Test
    void nobodyCanJoinABandOnTheirOwn() {
        assertThat(status("POST", "/api/bandas/" + band.getId() + "/unirse/" + outsider.id(), null, outsider))
                .isEqualTo(404);

        assertThat(bandaRepository.findByMiembrosId(outsider.id())).isEmpty();
        forbidden("GET", spaceBookings(), null, outsider);
    }

    @Test
    void onlySpaceMembersCanBeAddedToABand() {
        String members = "/api/bandas/" + band.getId() + "/miembros/";
        for (Session who : new Session[] {owner, bandmate, admin}) {
            assertThat(status("POST", members + outsider.id(), null, who)).isEqualTo(409);
        }
        assertThat(bandaRepository.findByMiembrosId(outsider.id())).isEmpty();
        forbidden("GET", spaceBookings(), null, outsider);
        assertThat(status("POST", members + 999_999, null, owner)).isEqualTo(404);

        assertThat(status("POST", members + member.id(), null, owner)).isEqualTo(200);
        assertThat(status("POST", members + admin.id(), null, admin)).isEqualTo(200);
    }

    @Test
    void aBandNeverGivesAccessToItsSpace() {
        // bandmate sigue en la banda, pero deja de pertenecer al local
        usuarioLocalRepository.deleteById(new UsuarioLocal.UsuarioLocalId(bandmate.id(), space.getId()));
        assertThat(bandaRepository.findByMiembrosId(bandmate.id())).hasSize(1);

        forbidden("GET", spaceBookings(), null, bandmate);
        forbidden("GET", "/api/items/" + item.getId(), null, bandmate);
        forbidden("GET", "/api/usuario-locales/local/" + space.getId(), null, bandmate);
        // Tampoco gestiona ya la banda ni su equipo
        forbidden("PUT", "/api/bandas/" + band.getId(), Map.of("nombre", "x"), bandmate);
        forbidden("PUT", "/api/items/" + bandItem.getId(), itemBody(Map.of()), bandmate);
        // Las listas que se calculaban a partir de sus bandas tampoco muestran nada del local
        String mine = "/api/reservas/usuario/" + bandmate.id();
        assertThat(ids(mine + "/compartidas", bandmate)).isEmpty();
        assertThat(ids(mine + "/calendario?year=" + day.getYear() + "&month=" + day.getMonthValue(), bandmate))
                .isEmpty();
        assertThat(ids("/api/items/usuario/" + bandmate.id() + "/locales", bandmate)).isEmpty();
        // Salir de la banda sigue siendo posible
        assertThat(status("DELETE", "/api/bandas/" + band.getId() + "/miembros/" + bandmate.id(),
                null, bandmate)).isEqualTo(200);
    }

    @Test
    void spaceMembersSeeTheirSpaceAndTheirBandsInListsAndCalendar() {
        String mine = "/api/reservas/usuario/" + bandmate.id();

        assertThat(ids(mine + "/compartidas", bandmate)).contains(booking.getId());
        assertThat(ids(mine + "/calendario?year=" + day.getYear() + "&month=" + day.getMonthValue(), bandmate))
                .contains(booking.getId());
        assertThat(ids("/api/items/usuario/" + bandmate.id() + "/locales", bandmate)).contains(item.getId());
    }

    @Test
    void fullDayRehearsalsAreApprovedByDirectMembersOnly() {
        usuarioLocalRepository.deleteById(new UsuarioLocal.UsuarioLocalId(bandmate.id(), space.getId()));
        Map<String, Object> body = bookingBody(day.plusDays(5).plusHours(1), day.plusDays(5).plusHours(23), true);

        HttpResponse<String> response = send("POST", "/api/reservas", body, owner.token());

        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        assertThat(aprobacionRepository.findByReservaId(json(response).get("id").asLong()))
                .extracting(a -> a.getUsuario().getId())
                .containsExactly(member.id());
    }

    @Test
    void movingABandNeedsTheTargetAdminAndEveryMemberAlreadyThere() {
        String path = "/api/bandas/" + band.getId();
        Map<String, Object> move = Map.of("nombre", "Band", "local", ref(otherSpace.getId()));
        usuarioLocalRepository.save(new UsuarioLocal(stored(bandmate.id()), otherSpace));
        // Pertenecer al destino no basta: hay que ser su admin
        forbidden("PUT", path, move, bandmate, admin);

        // outsider administra el destino y ahora también está en la banda y en su local actual
        usuarioLocalRepository.save(new UsuarioLocal(stored(outsider.id()), space));
        assertThat(status("POST", path + "/miembros/" + outsider.id(), null, admin)).isEqualTo(200);
        // owner no pertenece al destino
        assertThat(status("PUT", path, move, outsider)).isEqualTo(409);
        assertThat(bandaRepository.findById(band.getId()).orElseThrow().getLocal().getId())
                .isEqualTo(space.getId());

        usuarioLocalRepository.save(new UsuarioLocal(stored(owner.id()), otherSpace));
        assertThat(status("PUT", path, move, outsider)).isEqualTo(200);
        assertThat(bandaRepository.findById(band.getId()).orElseThrow().getLocal().getId())
                .isEqualTo(otherSpace.getId());
    }

    private String spaceBookings() {
        return "/api/reservas/local/" + space.getId();
    }

    // --- Locales y membresías ---

    @Test
    void onlyTheAdminManagesASpace() {
        String path = "/api/locales/" + space.getId();
        forbidden("PUT", path, Map.of("nombre", "x"), owner, member, bandmate);
        forbidden("DELETE", path, null, owner, member);
        forbidden("POST", path + "/usuarios/" + borrower.id(), null, owner, member);
        forbidden("DELETE", path + "/usuarios/" + owner.id(), null, member);

        assertThat(status("PUT", path, Map.of("nombre", "Renamed", "admin", ref(member)), admin)).isEqualTo(200);
        assertThat(localRepository.findById(space.getId()).orElseThrow().getAdmin().getId()).isEqualTo(admin.id());
        assertThat(status("POST", path + "/usuarios/" + borrower.id(), null, admin)).isEqualTo(200);
        assertThat(status("DELETE", path + "/usuarios/" + borrower.id(), null, borrower)).isEqualTo(200);
        assertThat(status("DELETE", path + "/usuarios/" + member.id(), null, admin)).isEqualTo(200);
    }

    @Test
    void newSpacesBelongToTheirCreatorAndCannotOverwriteOrAddMembers() {
        HttpResponse<String> response = send("POST", "/api/locales", Map.of(
                "id", space.getId(), "nombre", "Mine", "admin", ref(admin)),
                outsider.token());

        assertThat(response.statusCode()).isEqualTo(201);
        long createdId = json(response).get("id").asLong();
        assertThat(createdId).isNotEqualTo(space.getId());
        assertThat(localRepository.findById(createdId).orElseThrow().getAdmin().getId()).isEqualTo(outsider.id());
        assertThat(usuarioLocalRepository.findByLocalId(createdId))
                .extracting(m -> m.getUsuario().getId()).containsExactly(outsider.id());
        assertThat(localRepository.findById(space.getId()).orElseThrow().getNombre()).isEqualTo("Space");
        assertThat(status("DELETE", "/api/locales/" + createdId, null, outsider)).isEqualTo(204);
        assertThat(usuarioLocalRepository.findByLocalId(createdId)).isEmpty();
    }

    @Test
    void membershipsAreManagedByTheSpaceAdmin() {
        Map<String, Object> body = Map.of("usuario", ref(borrower), "local", ref(space.getId()));
        forbidden("POST", "/api/usuario-locales", body, owner, member, borrower);
        assertThat(status("POST", "/api/usuario-locales", body, admin)).isEqualTo(201);

        String mine = "/api/usuario-locales/usuario/" + borrower.id() + "/local/" + space.getId();
        forbidden("DELETE", mine, null, member, outsider);
        assertThat(status("DELETE", mine, null, borrower)).isEqualTo(204);
        allowed("/api/usuario-locales/local/" + space.getId(), admin, member, bandmate);
    }

    // --- Invitaciones ---

    @Test
    void invitationsFollowSenderRecipientAndSpaceAdmin() {
        String path = "/api/invitaciones/" + invitation.getId();
        allowed(path, member, borrower, admin);
        forbidden("GET", path, null, owner, outsider);

        // Solo responde quien la recibe
        forbidden("PUT", path, Map.of("estado", "ACEPTADA"), member, admin, owner);
        assertThat(status("PUT", path, Map.of("estado", "RECHAZADA", "a", ref(outsider)), borrower))
                .isEqualTo(200);
        Invitacion after = invitacionRepository.findById(invitation.getId()).orElseThrow();
        assertThat(after.getEstado()).isEqualTo(InvitacionEstado.RECHAZADA);
        assertThat(after.getA().getId()).isEqualTo(borrower.id());

        forbidden("DELETE", path, null, borrower, owner);
        assertThat(status("DELETE", path, null, member)).isEqualTo(204);
    }

    @Test
    void invitationsAreSentOnlyByTheSpaceAdminInTheirOwnName() {
        Map<String, Object> body = Map.of("id", invitation.getId(), "de", ref(member), "a", ref(outsider),
                "local", ref(space.getId()), "estado", "ACEPTADA");
        forbidden("POST", "/api/invitaciones", body, owner, member, bandmate, borrower, outsider);

        HttpResponse<String> response = send("POST", "/api/invitaciones", body, admin.token());

        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(json(response).get("id").asLong()).isNotEqualTo(invitation.getId());
        assertThat(json(response).get("de").get("id").asLong()).isEqualTo(admin.id());
        assertThat(json(response).get("estado").asText()).isEqualTo("PENDIENTE");
        forbidden("GET", spaceBookings(), null, outsider);
    }

    @Test
    void acceptingAnInvitationAddsTheMembershipOnlyOnce() {
        Invitacion sent = invitacionRepository.save(
                new Invitacion(stored(admin.id()), stored(outsider.id()), space));
        String path = "/api/invitaciones/" + sent.getId();
        assertThat(status("PUT", path, Map.of("estado", "PENDIENTE"), outsider)).isEqualTo(400);
        assertThat(status("PUT", path, Map.of(), outsider)).isEqualTo(400);

        assertThat(status("PUT", path, Map.of("estado", "ACEPTADA"), outsider)).isEqualTo(200);
        allowed(spaceBookings(), outsider);

        // Si el admin lo expulsa, no puede volver a entrar con la misma invitación
        assertThat(status("DELETE", "/api/locales/" + space.getId() + "/usuarios/" + outsider.id(),
                null, admin)).isEqualTo(200);
        assertThat(status("PUT", path, Map.of("estado", "ACEPTADA"), outsider)).isEqualTo(409);
        forbidden("GET", spaceBookings(), null, outsider);
    }

    @Test
    void aRejectedInvitationCannotBeAcceptedLater() {
        Invitacion sent = invitacionRepository.save(
                new Invitacion(stored(admin.id()), stored(outsider.id()), space));
        String path = "/api/invitaciones/" + sent.getId();

        assertThat(status("PUT", path, Map.of("estado", "RECHAZADA"), outsider)).isEqualTo(200);

        assertThat(status("PUT", path, Map.of("estado", "ACEPTADA"), outsider)).isEqualTo(409);
        forbidden("GET", spaceBookings(), null, outsider);
    }

    @Test
    void pendingInvitationsFromNonAdminsDoNotGiveAccess() {
        String path = "/api/invitaciones/" + invitation.getId();

        assertThat(status("PUT", path, Map.of("estado", "ACEPTADA"), borrower)).isEqualTo(409);

        assertThat(invitacionRepository.findById(invitation.getId()).orElseThrow().getEstado())
                .isEqualTo(InvitacionEstado.PENDIENTE);
        forbidden("GET", spaceBookings(), null, borrower);
    }
}
