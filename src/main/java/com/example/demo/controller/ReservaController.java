package com.example.demo.controller;

import com.example.demo.model.Usuario;
import com.example.demo.dto.CalendarEventDTO;
import com.example.demo.model.Reserva;
import com.example.demo.model.ReservaAprobacion;
import com.example.demo.model.ReservaEstado;
import com.example.demo.model.TipoEvento;
import com.example.demo.security.AuthenticatedUser;
import com.example.demo.service.PermisosService;
import com.example.demo.service.ReservaService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/reservas")
public class ReservaController {

    @Autowired
    private ReservaService reservaService;

    @Autowired
    private PermisosService permisos;

    @GetMapping
    public List<Reserva> getAllReservas(@AuthenticationPrincipal AuthenticatedUser yo) {
        return permisos.reservasVisibles(yo.id(), reservaService.findAll());
    }

    @GetMapping("/{id}")
    public ResponseEntity<Reserva> getReservaById(@PathVariable Long id,
                                                  @AuthenticationPrincipal AuthenticatedUser yo) {
        Optional<Reserva> reserva = reservaService.findById(id);
        reserva.ifPresent(r -> permisos.exigirVerReserva(yo.id(), r));
        return reserva.map(ResponseEntity::ok)
                      .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/usuario/{usuarioId}")
    public List<Reserva> getReservasByUsuario(@PathVariable Long usuarioId,
                                              @AuthenticationPrincipal AuthenticatedUser yo) {
        permisos.exigirSoyYo(yo.id(), usuarioId);
        return reservaService.findByUsuarioId(usuarioId);
    }

    /**
     * La lista de las pantallas: las reservas de sus locales, para evitar solapamientos, y
     * las propias y de sus bandas, que pueden no tener local. Mismo criterio que la general.
     */
    @GetMapping("/usuario/{usuarioId}/compartidas")
    public List<Reserva> getReservasCompartidasByUsuario(@PathVariable Long usuarioId,
                                                         @AuthenticationPrincipal AuthenticatedUser yo) {
        permisos.exigirSoyYo(yo.id(), usuarioId);
        return permisos.reservasVisibles(yo.id(), reservaService.findAll());
    }

    @GetMapping("/local/{localId}")
    public List<Reserva> getReservasByLocal(@PathVariable Long localId,
                                            @AuthenticationPrincipal AuthenticatedUser yo) {
        permisos.exigirPerteneceALocal(yo.id(), localId);
        return reservaService.findByLocalId(localId);
    }

    @GetMapping("/estado/{estado}")
    public List<Reserva> getReservasByEstado(@PathVariable ReservaEstado estado,
                                             @AuthenticationPrincipal AuthenticatedUser yo) {
        return permisos.reservasVisibles(yo.id(), reservaService.findByEstado(estado));
    }

    @PostMapping
    public ResponseEntity<?> createReserva(@RequestBody Reserva request,
                                           @AuthenticationPrincipal AuthenticatedUser yo) {
        // Reserva nueva (sin id) a nombre del usuario autenticado. El estado lo decide el servicio
        Reserva reserva = new Reserva();
        reserva.setUsuario(permisos.usuario(yo.id()));
        copiarDatos(request, reserva);
        // Default para backward compatibility
        if (reserva.getTipoEvento() == null) {
            reserva.setTipoEvento(TipoEvento.ENSAYO);
        }
        if (request.getLocal() != null) {
            reserva.setLocal(permisos.localPropio(yo.id(), request.getLocal()));
        }
        if (request.getBanda() != null) {
            reserva.setBanda(permisos.bandaPropia(yo.id(), request.getBanda()));
        }

        try {
            Reserva nuevaReserva = reservaService.save(reserva);
            return ResponseEntity.status(HttpStatus.CREATED).body(nuevaReserva);
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> updateReserva(@PathVariable Long id, @RequestBody Reserva request,
                                           @AuthenticationPrincipal AuthenticatedUser yo) {
        Optional<Reserva> existingOpt = reservaService.findById(id);
        if (existingOpt.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        Reserva existing = existingOpt.get();
        permisos.exigirModificarReserva(yo.id(), existing);

        // Creador y estado no se pueden cambiar desde el cliente
        Reserva reserva = new Reserva();
        reserva.setId(id);
        reserva.setUsuario(existing.getUsuario());
        reserva.setEstado(existing.getEstado());
        copiarDatos(request, reserva);
        if (reserva.getTipoEvento() == null) {
            reserva.setTipoEvento(existing.getTipoEvento());
        }
        if (reserva.getColor() == null) {
            reserva.setColor(existing.getColor());
        }
        // Solo se exige pertenecer al local o a la banda cuando cambian
        if (request.getLocal() != null) {
            reserva.setLocal(existing.getLocal() != null
                    && Objects.equals(existing.getLocal().getId(), request.getLocal().getId())
                    ? existing.getLocal() : permisos.localPropio(yo.id(), request.getLocal()));
        }
        if (request.getBanda() != null) {
            reserva.setBanda(existing.getBanda() != null
                    && Objects.equals(existing.getBanda().getId(), request.getBanda().getId())
                    ? existing.getBanda() : permisos.bandaPropia(yo.id(), request.getBanda()));
        }

        if (necesitaNuevaAprobacion(existing, reserva)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error",
                    "Este cambio necesita una nueva aprobación: crea una reserva nueva"));
        }

        try {
            Reserva reservaActualizada = reservaService.save(reserva);
            return ResponseEntity.ok(reservaActualizada);
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteReserva(@PathVariable Long id,
                                              @AuthenticationPrincipal AuthenticatedUser yo) {
        Optional<Reserva> reserva = reservaService.findById(id);
        if (reserva.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        permisos.exigirCancelarReserva(yo.id(), reserva.get());
        Usuario creador = reserva.get().getUsuario();
        if (creador != null && !yo.id().equals(creador.getId())) {
            // La cancela el admin del local: el aviso sale a su nombre
            reservaService.deleteById(id, permisos.usuario(yo.id()));
        } else {
            reservaService.deleteById(id);
        }
        return ResponseEntity.noContent().build();
    }

    private static void copiarDatos(Reserva origen, Reserva destino) {
        destino.setTipoEvento(origen.getTipoEvento());
        destino.setFechaInicio(origen.getFechaInicio());
        destino.setFechaFin(origen.getFechaFin());
        destino.setEsReservaDiaCompleto(origen.getEsReservaDiaCompleto());
        destino.setNotas(origen.getNotas());
        destino.setColor(origen.getColor());
    }

    /**
     * Un ensayo de día completo lo aprueban los demás usuarios del local. Editando no se
     * puede conseguir uno que no hayan aprobado: ni convertir otra reserva en uno, ni
     * cambiar su local o ampliar su horario (con precisión de minutos).
     */
    private static boolean necesitaNuevaAprobacion(Reserva antes, Reserva despues) {
        if (!esEnsayoDiaCompleto(despues)) {
            return false;
        }
        if (!esEnsayoDiaCompleto(antes)) {
            return true;
        }
        Long localAntes = antes.getLocal() == null ? null : antes.getLocal().getId();
        Long localDespues = despues.getLocal() == null ? null : despues.getLocal().getId();
        return !Objects.equals(localAntes, localDespues)
                || despues.getFechaInicio() == null || despues.getFechaFin() == null
                || despues.getFechaInicio().isBefore(antes.getFechaInicio().truncatedTo(ChronoUnit.MINUTES))
                || despues.getFechaFin().isAfter(antes.getFechaFin());
    }

    private static boolean esEnsayoDiaCompleto(Reserva reserva) {
        return reserva.getTipoEvento() == TipoEvento.ENSAYO
                && Boolean.TRUE.equals(reserva.getEsReservaDiaCompleto());
    }

    @GetMapping("/usuario/{usuarioId}/calendario")
    public ResponseEntity<List<CalendarEventDTO>> getCalendarEvents(
            @PathVariable Long usuarioId,
            @RequestParam int year,
            @RequestParam int month,
            @AuthenticationPrincipal AuthenticatedUser yo) {

        permisos.exigirSoyYo(yo.id(), usuarioId);

        LocalDateTime startOfMonth = LocalDateTime.of(year, month, 1, 0, 0);
        LocalDateTime endOfMonth = startOfMonth.plusMonths(1);

        List<Reserva> reservas = reservaService.findByUsuarioAndMonth(
            usuarioId, startOfMonth, endOfMonth
        );

        List<CalendarEventDTO> events = reservas.stream()
            .map(CalendarEventDTO::new)
            .collect(Collectors.toList());

        return ResponseEntity.ok(events);
    }

    @GetMapping("/{id}/aprobaciones")
    public List<ReservaAprobacion> getAprobacionesByReserva(@PathVariable Long id,
                                                            @AuthenticationPrincipal AuthenticatedUser yo) {
        reservaService.findById(id).ifPresent(r -> permisos.exigirVerReserva(yo.id(), r));
        return reservaService.findAprobacionesByReservaId(id);
    }

    @GetMapping("/aprobaciones/pendientes/usuario/{usuarioId}")
    public List<ReservaAprobacion> getAprobacionesPendientesByUsuario(@PathVariable Long usuarioId,
                                                                      @AuthenticationPrincipal AuthenticatedUser yo) {
        permisos.exigirSoyYo(yo.id(), usuarioId);
        return reservaService.findAprobacionesPendientesByUsuarioId(usuarioId);
    }

    @PutMapping("/aprobaciones/{aprobacionId}")
    public ResponseEntity<?> responderAprobacion(
            @PathVariable Long aprobacionId,
            @RequestBody Map<String, Boolean> body,
            @AuthenticationPrincipal AuthenticatedUser yo) {
        permisos.exigirResponderAprobacion(yo.id(), aprobacionId);
        try {
            Boolean aprobada = body.get("aprobada");
            if (aprobada == null) {
                return ResponseEntity.badRequest().body(Map.of("error", "El campo 'aprobada' es requerido"));
            }
            reservaService.responderAprobacion(aprobacionId, aprobada);
            return ResponseEntity.ok(Map.of("mensaje", "Respuesta registrada"));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }
}