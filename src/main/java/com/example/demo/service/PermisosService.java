package com.example.demo.service;

import com.example.demo.exception.ConflictException;
import com.example.demo.exception.UnauthorizedException;
import com.example.demo.model.*;
import com.example.demo.repository.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * Quién puede hacer qué. La tabla completa está en docs/PERMISSIONS.md: cualquier
 * cambio aquí debe reflejarse allí.
 *
 * "Pertenecer a un local": estar en usuario_local (su admin pertenece siempre). Estar en
 * una banda nunca da acceso a un local, y solo cuentan las bandas de los locales propios.
 *
 * Los métodos exigir* lanzan UnauthorizedException (403).
 */
@Service
public class PermisosService {

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private LocalRepository localRepository;

    @Autowired
    private BandaRepository bandaRepository;

    @Autowired
    private UsuarioLocalRepository usuarioLocalRepository;

    @Autowired
    private ReservaAprobacionRepository aprobacionRepository;

    /** Relaciones de un usuario, calculadas una vez para poder filtrar listas. */
    private record Pertenencia(Long usuarioId, Set<Long> locales, Set<Long> localesAdministrados, Set<Long> bandas) {

        boolean gestiona(Item item) {
            if (item.getPropietarioUsuario() != null) {
                return usuarioId.equals(item.getPropietarioUsuario().getId());
            }
            if (item.getPropietarioBanda() != null) {
                return bandas.contains(item.getPropietarioBanda().getId());
            }
            // Datos antiguos: solo tienen el campo deprecated "usuario"
            return item.getUsuario() != null && usuarioId.equals(item.getUsuario().getId());
        }

        boolean ve(Item item) {
            return gestiona(item)
                    || (item.getLocalOriginal() != null && locales.contains(item.getLocalOriginal().getId()))
                    || (item.getLocalActual() != null && locales.contains(item.getLocalActual().getId()));
        }

        boolean gestiona(Prestamo prestamo) {
            return esUsuario(prestamo.getPrestadoPor()) || gestiona(prestamo.getItem());
        }

        /** Quien tiene el item prestado: el usuario receptor o un miembro de la banda receptora. */
        boolean recibe(Prestamo prestamo) {
            return esUsuario(prestamo.getPrestadoAUsuario())
                    || (prestamo.getPrestadoABanda() != null && bandas.contains(prestamo.getPrestadoABanda().getId()));
        }

        boolean participa(Prestamo prestamo) {
            return gestiona(prestamo) || recibe(prestamo);
        }

        boolean ve(Reserva reserva) {
            return esUsuario(reserva.getUsuario())
                    || (reserva.getLocal() != null && locales.contains(reserva.getLocal().getId()))
                    || (reserva.getBanda() != null && bandas.contains(reserva.getBanda().getId()));
        }

        boolean ve(Invitacion invitacion) {
            return esUsuario(invitacion.getDe()) || esUsuario(invitacion.getA());
        }

        private boolean esUsuario(Usuario usuario) {
            return usuario != null && usuarioId.equals(usuario.getId());
        }
    }

    private Pertenencia pertenencia(Long usuarioId) {
        Set<Long> administrados = new HashSet<>();
        localRepository.findByAdminId(usuarioId).forEach(l -> administrados.add(l.getId()));

        Set<Long> locales = new HashSet<>(administrados);
        usuarioLocalRepository.findByUsuarioId(usuarioId).forEach(ul -> locales.add(ul.getLocal().getId()));

        Set<Long> bandas = new HashSet<>();
        bandaRepository.findByMiembrosId(usuarioId).stream()
                .filter(b -> locales.contains(b.getLocal().getId()))
                .forEach(b -> bandas.add(b.getId()));
        return new Pertenencia(usuarioId, locales, administrados, bandas);
    }

    private static void exigir(boolean permitido) {
        if (!permitido) {
            throw new UnauthorizedException("No tienes permiso para realizar esta acción");
        }
    }

    // --- Identidad y relaciones ---

    public void exigirSoyYo(Long yo, Long usuarioId) {
        exigir(yo.equals(usuarioId));
    }

    public void exigirPerteneceALocal(Long yo, Long localId) {
        exigir(pertenencia(yo).locales().contains(localId));
    }

    public void exigirAdminDeLocal(Long yo, Long localId) {
        exigir(pertenencia(yo).localesAdministrados().contains(localId));
    }

    /** El propio usuario (salir) o el admin del local (expulsar). */
    public void exigirSalirOAdminDeLocal(Long yo, Long usuarioId, Long localId) {
        if (!yo.equals(usuarioId)) {
            exigirAdminDeLocal(yo, localId);
        }
    }

    public void exigirMiembroDeBanda(Long yo, Long bandaId) {
        exigir(pertenencia(yo).bandas().contains(bandaId));
    }

    /** Miembro de la banda o admin del local de la banda. */
    public void exigirGestionarBanda(Long yo, Banda banda) {
        Pertenencia p = pertenencia(yo);
        exigir(p.bandas().contains(banda.getId())
                || (banda.getLocal() != null && p.localesAdministrados().contains(banda.getLocal().getId())));
    }

    /** 409 si el usuario existe pero no pertenece al local. Si no existe, responde quien llama. */
    public void exigirQueEsteEnLocal(Long usuarioId, Long localId) {
        if (usuarioRepository.existsById(usuarioId) && !pertenencia(usuarioId).locales().contains(localId)) {
            throw new ConflictException("El usuario tiene que ser miembro del local");
        }
    }

    public boolean esAdminDeLocal(Long yo, Long localId) {
        return pertenencia(yo).localesAdministrados().contains(localId);
    }

    // --- Items ---

    public List<Item> itemsVisibles(Long yo, List<Item> items) {
        Pertenencia p = pertenencia(yo);
        return items.stream().filter(p::ve).toList();
    }

    public void exigirVerItem(Long yo, Item item) {
        exigir(pertenencia(yo).ve(item));
    }

    public void exigirGestionarItem(Long yo, Item item) {
        exigir(pertenencia(yo).gestiona(item));
    }

    /**
     * Quienes gestionan el item: su dueño, o los miembros de la banda dueña que están en el
     * local de la banda. Las mismas personas que {@link #exigirGestionarItem} deja pasar.
     */
    public List<Usuario> gestoresDeItem(Item item) {
        if (item.getPropietarioUsuario() != null) {
            return List.of(item.getPropietarioUsuario());
        }
        if (item.getPropietarioBanda() != null) {
            Long bandaId = item.getPropietarioBanda().getId();
            return item.getPropietarioBanda().getMiembros().stream()
                    .filter(m -> pertenencia(m.getId()).bandas().contains(bandaId))
                    .toList();
        }
        // Datos antiguos: solo tienen el campo deprecated "usuario"
        return item.getUsuario() != null ? List.of(item.getUsuario()) : List.of();
    }

    // --- Préstamos ---

    /** Los préstamos en los que participa {@code yo}, cada uno marcado con si puede gestionarlo. */
    public List<Prestamo> prestamosVisibles(Long yo, List<Prestamo> prestamos) {
        Pertenencia p = pertenencia(yo);
        List<Prestamo> visibles = prestamos.stream().filter(p::participa).toList();
        visibles.forEach(prestamo -> prestamo.setPuedeGestionar(p.gestiona(prestamo)));
        return visibles;
    }

    public void exigirVerPrestamo(Long yo, Prestamo prestamo) {
        exigir(pertenencia(yo).participa(prestamo));
    }

    /** Marca un préstamo con si {@code yo} puede gestionarlo, para devolverlo en la respuesta. */
    public Prestamo marcarGestionable(Long yo, Prestamo prestamo) {
        prestamo.setPuedeGestionar(pertenencia(yo).gestiona(prestamo));
        return prestamo;
    }

    /** Quien presta o el propietario del item. */
    public void exigirGestionarPrestamo(Long yo, Prestamo prestamo) {
        exigir(pertenencia(yo).gestiona(prestamo));
    }

    /** Avisar de que ya se ha devuelto: solo quien tiene el item prestado, no quien lo presta. */
    public void exigirAvisarDevolucion(Long yo, Prestamo prestamo) {
        exigir(pertenencia(yo).recibe(prestamo));
    }

    // --- Reservas ---

    public List<Reserva> reservasVisibles(Long yo, List<Reserva> reservas) {
        Pertenencia p = pertenencia(yo);
        return reservas.stream().filter(p::ve).toList();
    }

    public void exigirVerReserva(Long yo, Reserva reserva) {
        exigir(pertenencia(yo).ve(reserva));
    }

    /** Su creador, mientras siga perteneciendo al local de la reserva. */
    public void exigirModificarReserva(Long yo, Reserva reserva) {
        exigir(esCreadorConAcceso(pertenencia(yo), reserva));
    }

    /** Cancelarla: además de su creador, el admin del local. */
    public void exigirCancelarReserva(Long yo, Reserva reserva) {
        Pertenencia p = pertenencia(yo);
        exigir(esCreadorConAcceso(p, reserva)
                || (reserva.getLocal() != null && p.localesAdministrados().contains(reserva.getLocal().getId())));
    }

    private boolean esCreadorConAcceso(Pertenencia p, Reserva reserva) {
        return reserva.getUsuario() != null && p.usuarioId().equals(reserva.getUsuario().getId())
                && (reserva.getLocal() == null || p.locales().contains(reserva.getLocal().getId()));
    }

    /** La persona a la que se pide, mientras pertenezca al local. Si no existe, responde el servicio. */
    public void exigirResponderAprobacion(Long yo, Long aprobacionId) {
        aprobacionRepository.findById(aprobacionId).ifPresent(a -> {
            Local local = a.getReserva().getLocal();
            exigir(yo.equals(a.getUsuario().getId())
                    && (local == null || pertenencia(yo).locales().contains(local.getId())));
        });
    }

    // --- Invitaciones ---

    public List<Invitacion> invitacionesPropias(Long yo, List<Invitacion> invitaciones) {
        Pertenencia p = pertenencia(yo);
        return invitaciones.stream().filter(p::ve).toList();
    }

    /** Remitente, destinatario o admin del local. */
    public void exigirVerInvitacion(Long yo, Invitacion invitacion) {
        Pertenencia p = pertenencia(yo);
        exigir(p.ve(invitacion) || p.localesAdministrados().contains(invitacion.getLocal().getId()));
    }

    /** Remitente o admin del local. */
    public void exigirBorrarInvitacion(Long yo, Invitacion invitacion) {
        exigir(yo.equals(invitacion.getDe().getId())
                || pertenencia(yo).localesAdministrados().contains(invitacion.getLocal().getId()));
    }

    // --- Membresías ---

    public List<UsuarioLocal> membresiasVisibles(Long yo, List<UsuarioLocal> membresias) {
        Pertenencia p = pertenencia(yo);
        return membresias.stream().filter(m -> p.locales().contains(m.getLocal().getId())).toList();
    }

    // --- Quién ve los miembros ---
    // Locales y bandas los puede consultar cualquiera (los usan los formularios), pero la lista
    // de miembros y el correo del admin solo los ve quien pertenece al local. Se devuelve una
    // copia sin guardar: la entidad real no se toca.

    public Local localVisible(Long yo, Local local) {
        return vistaDeLocal(pertenencia(yo), local);
    }

    public List<Local> localesVisibles(Long yo, List<Local> locales) {
        Pertenencia p = pertenencia(yo);
        return locales.stream().map(l -> vistaDeLocal(p, l)).toList();
    }

    public Banda bandaVisible(Long yo, Banda banda) {
        return vistaDeBanda(pertenencia(yo), banda);
    }

    public List<Banda> bandasVisibles(Long yo, List<Banda> bandas) {
        Pertenencia p = pertenencia(yo);
        return bandas.stream().map(b -> vistaDeBanda(p, b)).toList();
    }

    private static Local vistaDeLocal(Pertenencia p, Local local) {
        boolean pertenece = p.locales().contains(local.getId());
        Local vista = new Local(local.getNombre(), pertenece ? local.getAdmin() : sinCorreo(local.getAdmin()));
        vista.setId(local.getId());
        vista.setColor(local.getColor());
        if (pertenece) {
            vista.setUsuarioLocales(new HashSet<>(local.getUsuarioLocales()));
        }
        return vista;
    }

    /** Copia del usuario con solo lo que identifica a la persona: sin correo. */
    private static Usuario sinCorreo(Usuario usuario) {
        if (usuario == null) {
            return null;
        }
        Usuario copia = new Usuario();
        copia.setId(usuario.getId());
        copia.setNombre(usuario.getNombre());
        copia.setApellido(usuario.getApellido());
        return copia;
    }

    private static Banda vistaDeBanda(Pertenencia p, Banda banda) {
        Local local = banda.getLocal() == null ? null : vistaDeLocal(p, banda.getLocal());
        Banda vista = new Banda(banda.getNombre(), banda.getDescripcion(), local);
        vista.setId(banda.getId());
        vista.setColor(banda.getColor());
        if (banda.getLocal() != null && p.locales().contains(banda.getLocal().getId())) {
            vista.setMiembros(new HashSet<>(banda.getMiembros()));
        }
        return vista;
    }

    // --- Quién ve a quién ---
    // Una persona ve a las que comparten algún local con ella (y a sí misma). El resto se
    // encuentra solo escribiendo su correo exacto.

    private Set<Long> companeros(Long yo) {
        Set<Long> ids = new HashSet<>();
        ids.add(yo);
        Set<Long> locales = pertenencia(yo).locales();
        localRepository.findAllById(locales).forEach(l -> ids.add(l.getAdmin().getId()));
        locales.forEach(id -> usuarioLocalRepository.findByLocalId(id)
                .forEach(ul -> ids.add(ul.getId().getUsuarioId())));
        return ids;
    }

    public List<Usuario> usuariosVisibles(Long yo, List<Usuario> usuarios) {
        Set<Long> visibles = companeros(yo);
        return usuarios.stream().filter(u -> visibles.contains(u.getId())).toList();
    }

    public boolean puedeVerUsuario(Long yo, Long usuarioId) {
        return companeros(yo).contains(usuarioId);
    }

    // --- Referencias que llegan en el cuerpo ({"id": 1}) ---
    // Nunca se usan tal cual: se cargan de la base de datos (400 si faltan o no existen).

    public Usuario usuario(Usuario referencia) {
        return cargar(referencia, Usuario::getId, id -> usuarioRepository.findById(id).orElse(null), "usuario");
    }

    public Usuario usuario(Long id) {
        return usuarioRepository.findById(id).orElse(null);
    }

    public Local local(Local referencia) {
        return cargar(referencia, Local::getId, id -> localRepository.findById(id).orElse(null), "local");
    }

    public Banda banda(Banda referencia) {
        return cargar(referencia, Banda::getId, id -> bandaRepository.findById(id).orElse(null), "banda");
    }

    /** El local referenciado, exigiendo que el usuario pertenezca a él. */
    public Local localPropio(Long yo, Local referencia) {
        Local local = local(referencia);
        exigirPerteneceALocal(yo, local.getId());
        return local;
    }

    /** La banda referenciada, exigiendo que el usuario sea miembro. */
    public Banda bandaPropia(Long yo, Banda referencia) {
        Banda banda = banda(referencia);
        exigirMiembroDeBanda(yo, banda.getId());
        return banda;
    }

    private static <T> T cargar(T referencia, Function<T, Long> id, Function<Long, T> buscar, String nombre) {
        Long valor = referencia == null ? null : id.apply(referencia);
        T encontrado = Objects.isNull(valor) ? null : buscar.apply(valor);
        if (encontrado == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Referencia a " + nombre + " no válida");
        }
        return encontrado;
    }
}
