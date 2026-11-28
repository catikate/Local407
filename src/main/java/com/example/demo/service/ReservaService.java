package com.example.demo.service;

import com.example.demo.model.*;
import com.example.demo.repository.BandaRepository;
import com.example.demo.repository.ReservaAprobacionRepository;
import com.example.demo.repository.ReservaRepository;
import com.example.demo.repository.UsuarioLocalRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class ReservaService {

    @Autowired
    private ReservaRepository reservaRepository;

    @Autowired
    private ReservaAprobacionRepository aprobacionRepository;

    @Autowired
    private UsuarioLocalRepository usuarioLocalRepository;

    @Autowired
    private BandaRepository bandaRepository;

    @Autowired
    private NotificacionService notificationService;

    public List<Reserva> findAll() {
        return reservaRepository.findAll();
    }

    public Optional<Reserva> findById(Long id) {
        return reservaRepository.findById(id);
    }

    public List<Reserva> findByUsuarioId(Long usuarioId) {
        return reservaRepository.findByUsuarioId(usuarioId);
    }

    // Obtener TODAS las reservas de los locales del usuario
    // Esto permite que todos los usuarios del local vean todas las reservas
    // para evitar solapamientos y organizar el espacio compartido
    public List<Reserva> findByUsuarioYBandas(Long usuarioId) {
        java.util.Set<Long> localIds = new java.util.HashSet<>();

        // Solo cuenta la pertenencia directa (tabla usuario_local)
        List<UsuarioLocal> usuarioLocales = usuarioLocalRepository.findByUsuarioId(usuarioId);
        for (UsuarioLocal ul : usuarioLocales) {
            localIds.add(ul.getLocal().getId());
        }

        // Obtener TODAS las reservas de esos locales
        List<Reserva> todasReservas = new ArrayList<>();
        for (Long localId : localIds) {
            todasReservas.addAll(reservaRepository.findByLocalId(localId));
        }

        return todasReservas;
    }

    public List<Reserva> findByLocalId(Long localId) {
        return reservaRepository.findByLocalId(localId);
    }

    public List<Reserva> findByEstado(ReservaEstado estado) {
        return reservaRepository.findByEstado(estado);
    }

    @Transactional
    public Reserva save(Reserva reserva) {
        if (reserva.getId() == null) {
            return crearNuevaReserva(reserva);
        } else {
            return actualizarReserva(reserva);
        }
    }

    private Reserva crearNuevaReserva(Reserva reserva) {
        if (reserva.getFechaInicio().isAfter(reserva.getFechaFin())) {
            throw new IllegalArgumentException("La fecha de inicio debe ser anterior a la fecha de fin");
        }

        // Validación específica por tipo
        validateByTipo(reserva);

        // Asignar color si no está definido
        if (reserva.getColor() == null) {
            reserva.setColor(determinarColor(reserva));
        }

        // Workflow de aprobación SOLO para ENSAYO día completo
        if (reserva.getTipoEvento() == TipoEvento.ENSAYO && reserva.getEsReservaDiaCompleto()) {
            reserva.setEstado(ReservaEstado.PENDIENTE_APROBACIONES);
            Reserva reservaGuardada = reservaRepository.save(reserva);
            crearAprobaciones(reservaGuardada);

            // Notificar reserva pendiente de aprobación
            try {
                // Cargar banda completa con miembros si existe
                if (reservaGuardada.getBanda() != null) {
                    Banda bandaCompleta = bandaRepository.findById(reservaGuardada.getBanda().getId()).orElse(null);
                    if (bandaCompleta != null) {
                        // Forzar carga de miembros
                        bandaCompleta.getMiembros().size();
                        reservaGuardada.setBanda(bandaCompleta);
                    }
                }
                notificationService.notificarReservaPendiente(reservaGuardada);
            } catch (Exception e) {
                // Log error pero no fallar la creación de la reserva
                System.err.println("ERROR enviando notificaciones: " + e.getMessage());
                e.printStackTrace();
            }

            return reservaGuardada;
        } else {
            // Todo lo demás: confirmación inmediata
            reserva.setEstado(ReservaEstado.CONFIRMADA);
            Reserva reservaGuardada = reservaRepository.save(reserva);

            // Notificar nueva reserva creada
            try {
                // Cargar banda completa con miembros si existe
                if (reservaGuardada.getBanda() != null) {
                    Banda bandaCompleta = bandaRepository.findById(reservaGuardada.getBanda().getId()).orElse(null);
                    if (bandaCompleta != null) {
                        // Forzar carga de miembros
                        bandaCompleta.getMiembros().size();
                        reservaGuardada.setBanda(bandaCompleta);
                    }
                }
                notificationService.notificarReservaCreada(reservaGuardada, reserva.getUsuario());
            } catch (Exception e) {
                System.err.println("ERROR enviando notificaciones: " + e.getMessage());
                e.printStackTrace();
            }

            return reservaGuardada;
        }
    }

    private Reserva actualizarReserva(Reserva reserva) {
        if (reserva.getFechaInicio().isAfter(reserva.getFechaFin())) {
            throw new IllegalArgumentException("La fecha de inicio debe ser anterior a la fecha de fin");
        }

        // Validación por tipo (excluyendo la reserva actual)
        validateByTipoExcluding(reserva);

        return reservaRepository.save(reserva);
    }

    private void validateByTipo(Reserva reserva) {
        switch (reserva.getTipoEvento()) {
            case ENSAYO:
                if (reserva.getLocal() == null) {
                    throw new IllegalArgumentException("El local es obligatorio para ensayos");
                }
                List<Reserva> conflictosLocal = reservaRepository.findConflictingReservas(
                    reserva.getLocal().getId(),
                    reserva.getFechaInicio(),
                    reserva.getFechaFin()
                );
                if (!conflictosLocal.isEmpty()) {
                    throw new IllegalStateException("Ya existe una reserva en ese horario en el local");
                }
                break;

            case SHOW:
                if (reserva.getBanda() == null) {
                    throw new IllegalArgumentException("La banda es obligatoria para shows");
                }
                List<Reserva> conflictosShow = reservaRepository.findConflictingShowsForBanda(
                    reserva.getBanda().getId(),
                    reserva.getFechaInicio(),
                    reserva.getFechaFin()
                );
                if (!conflictosShow.isEmpty()) {
                    throw new IllegalStateException("La banda ya tiene un show en ese horario");
                }
                break;

            case SHOW_PERSONAL:
                List<Reserva> conflictosPersonal = reservaRepository.findConflictingPersonalShows(
                    reserva.getUsuario().getId(),
                    reserva.getFechaInicio(),
                    reserva.getFechaFin()
                );
                if (!conflictosPersonal.isEmpty()) {
                    throw new IllegalStateException("Ya tienes un show personal en ese horario");
                }
                break;
        }
    }

    private void validateByTipoExcluding(Reserva reserva) {
        switch (reserva.getTipoEvento()) {
            case ENSAYO:
                if (reserva.getLocal() == null) {
                    throw new IllegalArgumentException("El local es obligatorio para ensayos");
                }
                List<Reserva> conflictosLocal = reservaRepository.findConflictingReservasExcluding(
                    reserva.getLocal().getId(),
                    reserva.getId(),
                    reserva.getFechaInicio(),
                    reserva.getFechaFin()
                );
                if (!conflictosLocal.isEmpty()) {
                    throw new IllegalStateException("Ya existe una reserva en ese horario en el local");
                }
                break;

            case SHOW:
                if (reserva.getBanda() == null) {
                    throw new IllegalArgumentException("La banda es obligatoria para shows");
                }
                // For SHOW, we need to find conflicting shows excluding current
                // Since we don't have a method for this, we'll check all and filter
                List<Reserva> conflictosShow = reservaRepository.findConflictingShowsForBanda(
                    reserva.getBanda().getId(),
                    reserva.getFechaInicio(),
                    reserva.getFechaFin()
                );
                conflictosShow = conflictosShow.stream()
                    .filter(r -> !r.getId().equals(reserva.getId()))
                    .collect(Collectors.toList());
                if (!conflictosShow.isEmpty()) {
                    throw new IllegalStateException("La banda ya tiene un show en ese horario");
                }
                break;

            case SHOW_PERSONAL:
                List<Reserva> conflictosPersonal = reservaRepository.findConflictingPersonalShows(
                    reserva.getUsuario().getId(),
                    reserva.getFechaInicio(),
                    reserva.getFechaFin()
                );
                conflictosPersonal = conflictosPersonal.stream()
                    .filter(r -> !r.getId().equals(reserva.getId()))
                    .collect(Collectors.toList());
                if (!conflictosPersonal.isEmpty()) {
                    throw new IllegalStateException("Ya tienes un show personal en ese horario");
                }
                break;
        }
    }

    private String determinarColor(Reserva reserva) {
        switch (reserva.getTipoEvento()) {
            case ENSAYO:
                if (reserva.getBanda() != null && reserva.getBanda().getColor() != null) {
                    return reserva.getBanda().getColor();
                } else if (reserva.getLocal() != null && reserva.getLocal().getColor() != null) {
                    return reserva.getLocal().getColor();
                }
                return "#4CAF50"; // Default green
            case SHOW:
                if (reserva.getBanda() != null && reserva.getBanda().getColor() != null) {
                    return reserva.getBanda().getColor();
                }
                return "#2196F3"; // Default blue
            case SHOW_PERSONAL:
                return "#9C27B0"; // Purple
            default:
                return "#757575"; // Gray
        }
    }

    /** Aprueban los demás miembros del local (tabla usuario_local). */
    private void crearAprobaciones(Reserva reserva) {
        Long localId = reserva.getLocal().getId();
        Long usuarioSolicitanteId = reserva.getUsuario().getId();

        for (UsuarioLocal ul : usuarioLocalRepository.findByLocalId(localId)) {
            if (!ul.getUsuario().getId().equals(usuarioSolicitanteId)) {
                ReservaAprobacion aprobacion = new ReservaAprobacion();
                aprobacion.setReserva(reserva);
                aprobacion.setUsuario(ul.getUsuario());
                aprobacion.setAprobada(null);
                aprobacionRepository.save(aprobacion);
            }
        }
    }

    @Transactional
    public void responderAprobacion(Long aprobacionId, Boolean aprobada) {
        Optional<ReservaAprobacion> aprobacionOpt = aprobacionRepository.findById(aprobacionId);
        if (aprobacionOpt.isEmpty()) {
            throw new IllegalArgumentException("Aprobación no encontrada");
        }

        ReservaAprobacion aprobacion = aprobacionOpt.get();
        // Responder no puede reactivar una reserva cancelada
        if (aprobacion.getReserva().getEstado() == ReservaEstado.CANCELADA) {
            throw new IllegalArgumentException("La reserva está cancelada");
        }
        aprobacion.setAprobada(aprobada);
        aprobacion.setFechaRespuesta(LocalDateTime.now());
        aprobacionRepository.save(aprobacion);

        actualizarEstadoReserva(aprobacion.getReserva().getId());
    }

    private void actualizarEstadoReserva(Long reservaId) {
        Optional<Reserva> reservaOpt = reservaRepository.findById(reservaId);
        if (reservaOpt.isEmpty()) {
            return;
        }

        Reserva reserva = reservaOpt.get();
        List<ReservaAprobacion> aprobaciones = aprobacionRepository.findByReservaId(reservaId);

        boolean hayRechazos = aprobaciones.stream().anyMatch(a -> Boolean.FALSE.equals(a.getAprobada()));
        if (hayRechazos) {
            reserva.setEstado(ReservaEstado.RECHAZADA);
            reservaRepository.save(reserva);

            // Notificar reserva rechazada (las notificaciones son para la banda)
            if (reserva.getBanda() != null) {
                try {
                    String razon = "Uno o más usuarios rechazaron la reserva";
                    notificationService.notificarReservaRechazada(reserva, razon);
                } catch (Exception e) {
                    System.err.println("Error enviando notificaciones: " + e.getMessage());
                }
            }

            return;
        }

        boolean todasAprobadas = aprobaciones.stream().allMatch(a -> Boolean.TRUE.equals(a.getAprobada()));
        if (todasAprobadas && !aprobaciones.isEmpty()) {
            reserva.setEstado(ReservaEstado.APROBADA);
            reservaRepository.save(reserva);

            // Notificar reserva aprobada
            if (reserva.getBanda() != null) {
                try {
                    // Cargar banda completa con miembros
                    if (reserva.getBanda() != null) {
                        Banda bandaCompleta = bandaRepository.findById(reserva.getBanda().getId()).orElse(null);
                        if (bandaCompleta != null) {
                            bandaCompleta.getMiembros().size();
                            reserva.setBanda(bandaCompleta);
                        }
                    }
                    notificationService.notificarReservaAprobada(reserva);
                } catch (Exception e) {
                    System.err.println("Error enviando notificaciones: " + e.getMessage());
                    e.printStackTrace();
                }
            }
        }
    }

    public List<ReservaAprobacion> findAprobacionesByReservaId(Long reservaId) {
        return aprobacionRepository.findByReservaId(reservaId);
    }

    public List<ReservaAprobacion> findAprobacionesPendientesByUsuarioId(Long usuarioId) {
        return aprobacionRepository.findByUsuarioId(usuarioId).stream()
            .filter(a -> a.getAprobada() == null)
            .toList();
    }

    @Transactional
    public void deleteById(Long id) {
        deleteById(id, null);
    }

    /** canceladaPor es quien la borra si no es su creador (el admin del local). */
    @Transactional
    public void deleteById(Long id, Usuario canceladaPor) {
        // Obtener reserva antes de eliminarla para notificar
        Optional<Reserva> reservaOpt = reservaRepository.findById(id);

        if (reservaOpt.isPresent()) {
            Reserva reserva = reservaOpt.get();

            // Notificar cancelación. Solo hay a quién avisar si es de una banda
            if (reserva.getBanda() != null) {
                try {
                    // Cargar banda completa con miembros
                    Banda bandaCompleta = bandaRepository.findById(reserva.getBanda().getId()).orElse(null);
                    if (bandaCompleta != null) {
                        bandaCompleta.getMiembros().size();
                        reserva.setBanda(bandaCompleta);
                    }
                    notificationService.notificarReservaCancelada(reserva,
                            canceladaPor != null ? canceladaPor : reserva.getUsuario());
                } catch (Exception e) {
                    System.err.println("Error enviando notificaciones: " + e.getMessage());
                    e.printStackTrace();
                }
            }
        }

        // Las aprobaciones apuntan a la reserva: hay que borrarlas antes
        aprobacionRepository.deleteAll(aprobacionRepository.findByReservaId(id));
        reservaRepository.deleteById(id);
    }

    /** Parte de la salida de un local que afecta a las reservas (ver MembresiaService). */
    @Transactional
    public void alSalirDelLocal(Long usuarioId, Long localId) {
        // Sus reservas personales futuras se cancelan; las de banda se mantienen
        LocalDateTime ahora = LocalDateTime.now();
        reservaRepository.findByUsuarioId(usuarioId).stream()
                .filter(r -> esDelLocal(r, localId) && r.getBanda() == null && r.getFechaInicio().isAfter(ahora)
                        && r.getEstado() != ReservaEstado.CANCELADA && r.getEstado() != ReservaEstado.RECHAZADA)
                .forEach(r -> {
                    r.setEstado(ReservaEstado.CANCELADA);
                    reservaRepository.save(r);
                    aprobacionRepository.deleteAll(aprobacionRepository.findByReservaIdAndAprobadaIsNull(r.getId()));
                });

        // Ya no tiene que aprobar nada en este local: las reservas que le esperaban se recalculan
        List<ReservaAprobacion> pendientes = findAprobacionesPendientesByUsuarioId(usuarioId).stream()
                .filter(a -> esDelLocal(a.getReserva(), localId))
                .toList();
        aprobacionRepository.deleteAll(pendientes);
        pendientes.stream()
                .map(ReservaAprobacion::getReserva)
                .filter(r -> r.getEstado() == ReservaEstado.PENDIENTE_APROBACIONES)
                .forEach(r -> {
                    if (aprobacionRepository.findByReservaId(r.getId()).isEmpty()) {
                        r.setEstado(ReservaEstado.APROBADA);
                        reservaRepository.save(r);
                    } else {
                        actualizarEstadoReserva(r.getId());
                    }
                });
    }

    private static boolean esDelLocal(Reserva reserva, Long localId) {
        return reserva.getLocal() != null && reserva.getLocal().getId().equals(localId);
    }

    public List<Reserva> findByUsuarioAndMonth(Long usuarioId, LocalDateTime startDate, LocalDateTime endDate) {
        return reservaRepository.findByUsuarioAndMonth(usuarioId, startDate, endDate);
    }
}