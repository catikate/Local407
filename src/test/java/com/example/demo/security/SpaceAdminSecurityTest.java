package com.example.demo.security;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.net.http.HttpResponse;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Traspaso del admin, salida de un local, cancelaciones del admin y protecciones de borrado.
 * Reglas en docs/PERMISSIONS.md.
 *
 * "admin" administra el local; "leaver" y "mate" son miembros y forman la banda.
 */
class SpaceAdminSecurityTest extends HttpSecurityTestBase {

    @Autowired private LocalRepository localRepository;
    @Autowired private UsuarioLocalRepository usuarioLocalRepository;
    @Autowired private BandaRepository bandaRepository;
    @Autowired private ItemRepository itemRepository;
    @Autowired private PrestamoRepository prestamoRepository;
    @Autowired private ReservaRepository reservaRepository;
    @Autowired private ReservaAprobacionRepository aprobacionRepository;
    @Autowired private NotificacionRepository notificacionRepository;
    @Autowired private InvitacionRepository invitacionRepository;

    private Session admin, leaver, mate, outsider;
    private Local space, otherSpace;
    private Banda band;
    private final LocalDateTime soon = LocalDateTime.now().plusDays(40).truncatedTo(ChronoUnit.MINUTES);

    @BeforeEach
    void createWorld() {
        admin = register();
        leaver = register();
        mate = register();
        outsider = register();
        space = newSpace(admin, leaver, mate);
        otherSpace = newSpace(outsider, leaver);
        band = newBand(space, leaver, mate);
    }

    // --- Traspaso del admin ---

    @Test
    void theAdminCanHandTheRoleToAMemberAndStaysAsAMember() {
        String transfer = "/api/locales/" + space.getId() + "/admin/";
        assertThat(status("PUT", transfer + mate.id(), null, mate)).isEqualTo(403);
        assertThat(status("PUT", transfer + outsider.id(), null, admin)).isEqualTo(409);
        assertThat(status("PUT", transfer + 999_999, null, admin)).isEqualTo(404);
        assertThat(adminId(space)).isEqualTo(admin.id());
        // Aunque el admin no tuviera fila (datos anteriores), al traspasar queda como miembro
        usuarioLocalRepository.deleteById(new UsuarioLocal.UsuarioLocalId(admin.id(), space.getId()));

        assertThat(status("PUT", transfer + mate.id(), null, admin)).isEqualTo(200);

        assertThat(adminId(space)).isEqualTo(mate.id());
        assertThat(memberIds(space)).contains(admin.id(), mate.id());
        String rename = "/api/locales/" + space.getId();
        assertThat(status("PUT", rename, Map.of("nombre", "x"), admin)).isEqualTo(403);
        assertThat(status("PUT", rename, Map.of("nombre", "x"), mate)).isEqualTo(200);
        // Ya no es admin: ahora puede salir
        assertThat(status("DELETE", membership(admin, space), null, admin)).isEqualTo(204);
        assertThat(status("GET", "/api/reservas/local/" + space.getId(), null, admin)).isEqualTo(403);
    }

    @Test
    void theAdminCannotLeaveBeforeHandingOverTheRole() {
        for (String path : new String[] {membership(admin, space),
                "/api/locales/" + space.getId() + "/usuarios/" + admin.id()}) {
            HttpResponse<String> response = send("DELETE", path, null, admin.token());
            assertThat(response.statusCode()).isEqualTo(409);
            assertThat(json(response).get("error").asText()).contains("traspasar");
        }
        assertThat(memberIds(space)).contains(admin.id());
    }

    // --- Salir de un local ---

    @Test
    void leavingASpaceCleansUpBandsBookingsAndInvitations() {
        leavingCleansUp("/api/locales/" + space.getId() + "/usuarios/" + leaver.id(), leaver, 200);
    }

    @Test
    void beingRemovedByTheAdminFollowsTheSameRules() {
        leavingCleansUp(membership(leaver, space), admin, 204);
    }

    private void leavingCleansUp(String path, Session who, int expected) {
        Banda elsewhere = newBand(otherSpace, leaver);
        Reserva personal = booking(leaver, space, null, soon);
        Reserva past = booking(leaver, space, null, LocalDateTime.now().minusDays(3));
        Reserva forTheBand = booking(leaver, space, band, soon.plusDays(1));
        Reserva inOtherSpace = booking(leaver, otherSpace, null, soon.plusDays(2));
        Invitacion pending = invitacionRepository.save(
                new Invitacion(stored(admin.id()), stored(leaver.id()), space));
        Invitacion otherPending = invitacionRepository.save(
                new Invitacion(stored(outsider.id()), stored(leaver.id()), otherSpace));
        Item gear = item(leaver, space);
        Prestamo loan = new Prestamo(gear, stored(leaver.id()), soon);
        loan.setPrestadoAUsuario(stored(mate.id()));
        loan = prestamoRepository.save(loan);

        assertThat(status("DELETE", path, null, who)).isEqualTo(expected);

        assertThat(memberIds(space)).doesNotContain(leaver.id());
        assertThat(memberIds(otherSpace)).contains(leaver.id());
        assertThat(bandaRepository.findByMiembrosId(leaver.id())).extracting(Banda::getId)
                .containsExactly(elsewhere.getId());
        assertThat(state(personal)).isEqualTo(ReservaEstado.CANCELADA);
        assertThat(state(past)).isEqualTo(ReservaEstado.CONFIRMADA);
        assertThat(state(forTheBand)).isEqualTo(ReservaEstado.CONFIRMADA);
        assertThat(state(inOtherSpace)).isEqualTo(ReservaEstado.CONFIRMADA);
        assertThat(invitacionRepository.findById(pending.getId())).isEmpty();
        assertThat(invitacionRepository.findById(otherPending.getId())).isPresent();
        assertThat(prestamoRepository.findById(loan.getId()).orElseThrow().getEstado())
                .isEqualTo(EstadoPrestamo.ACTIVO);

        // La reserva de banda se mantiene, pero ya no puede tocarla; el admin sí puede cancelarla
        String bandBooking = "/api/reservas/" + forTheBand.getId();
        assertThat(status("PUT", bandBooking, Map.of("notas", "x"), leaver)).isEqualTo(403);
        assertThat(status("DELETE", bandBooking, null, leaver)).isEqualTo(403);
        assertThat(status("DELETE", bandBooking, null, admin)).isEqualTo(204);

        // Su equipo sigue registrado en el local y sigue siendo suyo: puede llevárselo
        assertThat(itemRepository.findById(gear.getId()).orElseThrow().getLocalActual().getId())
                .isEqualTo(space.getId());
        String gearPath = "/api/items/" + gear.getId();
        assertThat(status("PUT", gearPath, Map.of("descripcion", "x", "cantidad", 1), admin)).isEqualTo(403);
        assertThat(status("PUT", gearPath, Map.of("descripcion", "Amp", "cantidad", 1,
                "localOriginal", ref(otherSpace.getId()), "localActual", ref(otherSpace.getId())), leaver))
                .isEqualTo(200);
        assertThat(itemRepository.findById(gear.getId()).orElseThrow().getLocalActual().getId())
                .isEqualTo(otherSpace.getId());
    }

    @Test
    void aBookingStopsWaitingForWhoeverLeaves() {
        Reserva fullDay = pendingBooking(mate);
        approval(fullDay, admin, true);
        ReservaAprobacion waiting = approval(fullDay, leaver, null);
        Reserva onlyLeaver = pendingBooking(mate);
        approval(onlyLeaver, leaver, null);
        Reserva stillWaiting = pendingBooking(mate);
        approval(stillWaiting, admin, null);
        approval(stillWaiting, leaver, null);

        assertThat(status("DELETE", membership(leaver, space), null, leaver)).isEqualTo(204);

        assertThat(aprobacionRepository.findById(waiting.getId())).isEmpty();
        assertThat(state(fullDay)).isEqualTo(ReservaEstado.APROBADA);
        assertThat(state(onlyLeaver)).isEqualTo(ReservaEstado.APROBADA);
        assertThat(state(stillWaiting)).isEqualTo(ReservaEstado.PENDIENTE_APROBACIONES);
    }

    @Test
    void someoneRemovedCannotChangeAnEarlierApproval() {
        ReservaAprobacion answered = approval(pendingBooking(mate), leaver, true);
        assertThat(status("DELETE", membership(leaver, space), null, admin)).isEqualTo(204);

        assertThat(status("PUT", "/api/reservas/aprobaciones/" + answered.getId(),
                Map.of("aprobada", false), leaver)).isEqualTo(403);
    }

    @Test
    void answeringCannotReviveACancelledBooking() {
        Reserva cancelled = pendingBooking(mate);
        ReservaAprobacion answered = approval(cancelled, admin, true);
        cancelled.setEstado(ReservaEstado.CANCELADA);
        reservaRepository.save(cancelled);

        assertThat(status("PUT", "/api/reservas/aprobaciones/" + answered.getId(),
                Map.of("aprobada", true), admin)).isEqualTo(400);

        assertThat(state(cancelled)).isEqualTo(ReservaEstado.CANCELADA);
    }

    // --- Cancelar reservas ---

    @Test
    void theAdminCanCancelAnyBookingOfTheSpaceIncludingFullDayOnes() {
        Reserva fullDay = pendingBooking(mate);
        ReservaAprobacion waiting = approval(fullDay, leaver, null);
        String path = "/api/reservas/" + fullDay.getId();
        assertThat(status("DELETE", path, null, leaver)).isEqualTo(403);
        assertThat(status("DELETE", path, null, outsider)).isEqualTo(403);

        assertThat(status("DELETE", path, null, admin)).isEqualTo(204);

        assertThat(reservaRepository.findById(fullDay.getId())).isEmpty();
        assertThat(aprobacionRepository.findById(waiting.getId())).isEmpty();
    }

    @Test
    void theCreatorCanDeleteABookingThatHasApprovals() {
        Reserva fullDay = pendingBooking(mate);
        approval(fullDay, leaver, null);

        assertThat(status("DELETE", "/api/reservas/" + fullDay.getId(), null, mate)).isEqualTo(204);
    }

    @Test
    void beingAdminElsewhereDoesNotAllowCancelling() {
        Reserva here = booking(mate, space, null, soon);

        assertThat(status("DELETE", "/api/reservas/" + here.getId(), null, outsider)).isEqualTo(403);
    }

    // --- Borrar un local ---

    @Test
    void aSpaceWithOtherPeoplesGearCannotBeDeleted() {
        Local mine = newSpace(admin);
        Item theirs = item(mate, mine);

        assertRefused("/api/locales/" + mine.getId(), admin, "equipo de otros");

        assertThat(localRepository.findById(mine.getId())).isPresent();
        assertThat(itemRepository.findById(theirs.getId())).isPresent();
    }

    @Test
    void bandGearAndGearBasedThereAlsoProtectASpace() {
        Local withBandGear = newSpace(admin);
        Item bandGear = itemRepository.save(new Item(newBand(withBandGear, admin), "Mic", 1, withBandGear));
        Local awayFromHome = newSpace(admin);
        Item lent = item(mate, awayFromHome);
        lent.setLocalActual(space);
        itemRepository.save(lent);

        assertRefused("/api/locales/" + withBandGear.getId(), admin, "equipo de otros");
        assertRefused("/api/locales/" + awayFromHome.getId(), admin, "equipo de otros");

        assertThat(itemRepository.findById(bandGear.getId())).isPresent();
        assertThat(itemRepository.findById(lent.getId())).isPresent();
    }

    @Test
    void aSpaceWithBandsOrBookingsIsRefusedWithAnExplanation() {
        Local withBand = newSpace(admin);
        newBand(withBand, admin);
        Local withBooking = newSpace(admin);
        booking(admin, withBooking, null, soon);

        assertRefused("/api/locales/" + withBand.getId(), admin, "vinculado");
        assertRefused("/api/locales/" + withBooking.getId(), admin, "vinculado");

        assertThat(localRepository.findById(withBand.getId())).isPresent();
        assertThat(localRepository.findById(withBooking.getId())).isPresent();
    }

    @Test
    void aSpaceWithOnlyTheAdminsGearCanBeDeletedWithIt() {
        Local mine = newSpace(admin, mate);
        Item own = item(admin, mine);

        assertThat(status("DELETE", "/api/locales/" + mine.getId(), null, admin)).isEqualTo(204);

        assertThat(localRepository.findById(mine.getId())).isEmpty();
        assertThat(itemRepository.findById(own.getId())).isEmpty();
        assertThat(usuarioRepository.findById(mate.id())).isPresent();
    }

    // --- Borrar una banda ---

    @Test
    void aBandWithGearCannotBeDeletedSoItsGearIsNeverLost() {
        Item bandGear = itemRepository.save(new Item(band, "Mic", 1, space));
        String path = "/api/bandas/" + band.getId();

        assertRefused(path, admin, "tiene equipo");
        assertRefused(path, mate, "tiene equipo");
        assertThat(itemRepository.findById(bandGear.getId())).isPresent();

        itemRepository.delete(bandGear);
        assertThat(status("DELETE", path, null, admin)).isEqualTo(204);
    }

    @Test
    void aBandWithBookingsIsRefusedWithAnExplanation() {
        booking(mate, space, band, soon);

        assertRefused("/api/bandas/" + band.getId(), mate, "vinculados");

        assertThat(bandaRepository.findById(band.getId())).isPresent();
    }

    // --- Borrar una cuenta ---

    @Test
    void anAdminCannotDeleteTheirAccountWhileTheyRunASpace() {
        Item theirs = item(mate, space);

        assertRefused("/api/usuarios/" + admin.id(), admin, "Administras un local");

        assertThat(localRepository.findById(space.getId())).isPresent();
        assertThat(itemRepository.findById(theirs.getId())).isPresent();

        assertThat(status("PUT", "/api/locales/" + space.getId() + "/admin/" + mate.id(), null, admin))
                .isEqualTo(200);
        assertThat(status("DELETE", "/api/usuarios/" + admin.id(), Map.of("contraseniaActual", admin.password()), admin))
                .isEqualTo(204);
        assertThat(localRepository.findById(space.getId())).isPresent();
        assertThat(itemRepository.findById(theirs.getId())).isPresent();
    }

    @Test
    void anAccountWithLinkedDataIsRefusedWithAnExplanation() {
        Session notified = register();
        notificacionRepository.save(new Notificacion(
                stored(notified.id()), TipoNotificacion.values()[0], "Title", "Message"));

        assertRefused("/api/usuarios/" + mate.id(), mate, "datos vinculados"); // está en una banda
        assertRefused("/api/usuarios/" + notified.id(), notified, "datos vinculados");

        assertThat(usuarioRepository.findById(mate.id())).isPresent();
        assertThat(usuarioRepository.findById(notified.id())).isPresent();
        assertThat(memberIds(space)).contains(mate.id());
    }

    @Test
    void bookingsAndLoansAlsoProtectAccountsSpacesAndBands() {
        Session booker = register();
        booking(booker, space, null, soon);
        Session lender = register();
        Item lent = item(lender, space);
        Prestamo loan = new Prestamo(lent, stored(lender.id()), soon);
        loan.setPrestadoABanda(band);
        loan.setLocalOrigen(space);
        loan.setLocalDestino(space);
        prestamoRepository.save(loan);
        Local lentFrom = newSpace(admin);
        Item adminGear = item(admin, lentFrom);
        Prestamo adminLoan = new Prestamo(adminGear, stored(admin.id()), soon);
        adminLoan.setPrestadoAUsuario(stored(mate.id()));
        adminLoan.setLocalOrigen(lentFrom);
        adminLoan.setLocalDestino(lentFrom);
        prestamoRepository.save(adminLoan);

        assertRefused("/api/usuarios/" + booker.id(), booker, "datos vinculados");
        assertRefused("/api/usuarios/" + lender.id(), lender, "datos vinculados");
        assertRefused("/api/locales/" + lentFrom.getId(), admin, "vinculado");
        assertRefused("/api/bandas/" + band.getId(), mate, "vinculados");

        assertThat(usuarioRepository.findById(booker.id())).isPresent();
        assertThat(itemRepository.findById(lent.getId())).isPresent();
        assertThat(itemRepository.findById(adminGear.getId())).isPresent();
        assertThat(localRepository.findById(lentFrom.getId())).isPresent();
        assertThat(bandaRepository.findById(band.getId())).isPresent();
    }

    @Test
    void deletingAnAccountNeverTakesBandGearWithIt() {
        Session former = register();
        // Dato antiguo: equipo de una banda que aún tiene el campo deprecated "usuario"
        Item legacy = new Item(band, "Mic", 1, space);
        legacy.setUsuario(stored(former.id()));
        legacy = itemRepository.save(legacy);

        assertRefused("/api/usuarios/" + former.id(), former, "se borraría");

        assertThat(itemRepository.findById(legacy.getId())).isPresent();
    }

    // --- Utilidades ---

    private Local newSpace(Session spaceAdmin, Session... members) {
        Local local = localRepository.save(new Local("Space", stored(spaceAdmin.id())));
        // Como un local creado por la API, el admin tiene su pertenencia
        usuarioLocalRepository.save(new UsuarioLocal(stored(spaceAdmin.id()), local));
        for (Session s : members) {
            usuarioLocalRepository.save(new UsuarioLocal(stored(s.id()), local));
        }
        return local;
    }

    private Banda newBand(Local local, Session... members) {
        Banda newBand = new Banda("Band", local);
        Set<Usuario> users = new HashSet<>();
        for (Session s : members) {
            users.add(stored(s.id()));
        }
        newBand.setMiembros(users);
        return bandaRepository.save(newBand);
    }

    private Item item(Session itemOwner, Local local) {
        Item item = new Item();
        item.setPropietarioUsuario(stored(itemOwner.id()));
        item.setDescripcion("Amp");
        item.setCantidad(1);
        item.setLocalOriginal(local);
        item.setLocalActual(local);
        return itemRepository.save(item);
    }

    private Reserva booking(Session creator, Local local, Banda forBand, LocalDateTime from) {
        Reserva reserva = new Reserva();
        reserva.setUsuario(stored(creator.id()));
        reserva.setLocal(local);
        reserva.setBanda(forBand);
        reserva.setTipoEvento(TipoEvento.ENSAYO);
        reserva.setFechaInicio(from);
        reserva.setFechaFin(from.plusHours(1));
        reserva.setEsReservaDiaCompleto(false);
        reserva.setEstado(ReservaEstado.CONFIRMADA);
        return reservaRepository.save(reserva);
    }

    private Reserva pendingBooking(Session creator) {
        Reserva reserva = booking(creator, space, null, soon.plusDays(10));
        reserva.setEsReservaDiaCompleto(true);
        reserva.setEstado(ReservaEstado.PENDIENTE_APROBACIONES);
        // La del propio creador no se cancela al salir otra persona
        return reservaRepository.save(reserva);
    }

    private ReservaAprobacion approval(Reserva reserva, Session asked, Boolean answer) {
        ReservaAprobacion approval = new ReservaAprobacion();
        approval.setReserva(reserva);
        approval.setUsuario(stored(asked.id()));
        approval.setAprobada(answer);
        return aprobacionRepository.save(approval);
    }

    private ReservaEstado state(Reserva reserva) {
        return reservaRepository.findById(reserva.getId()).orElseThrow().getEstado();
    }

    private Long adminId(Local local) {
        return localRepository.findById(local.getId()).orElseThrow().getAdmin().getId();
    }

    private java.util.List<Long> memberIds(Local local) {
        return usuarioLocalRepository.findByLocalId(local.getId()).stream()
                .map(m -> m.getId().getUsuarioId())
                .toList();
    }

    private static String membership(Session who, Local local) {
        return "/api/usuario-locales/usuario/" + who.id() + "/local/" + local.getId();
    }

    private static Map<String, Object> ref(Long id) {
        return Map.of("id", id);
    }

    private int status(String method, String path, Object body, Session who) {
        return send(method, path, body, who.token()).statusCode();
    }

    private void assertRefused(String path, Session who, String reason) {
        HttpResponse<String> response = send("DELETE", path, Map.of("contraseniaActual", who.password()), who.token());
        assertThat(response.statusCode()).as(path + " " + response.body()).isEqualTo(409);
        assertThat(json(response).get("error").asText()).contains(reason);
    }
}
