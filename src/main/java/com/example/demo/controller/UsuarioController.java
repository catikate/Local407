package com.example.demo.controller;

import com.example.demo.repository.ItemRepository;
import com.example.demo.exception.ConflictException;
import com.example.demo.repository.LocalRepository;
import com.example.demo.dto.UpdateUsuarioRequest;
import com.example.demo.model.Usuario;
import com.example.demo.security.AuthenticatedUser;
import com.example.demo.service.PermisosService;
import com.example.demo.service.UsuarioService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Optional;

@RestController
@RequestMapping("/api/usuarios")
public class UsuarioController {

    @Autowired
    private UsuarioService usuarioService;

    @Autowired
    private LocalRepository localRepository;

    @Autowired
    private ItemRepository itemRepository;

    @Autowired
    private PermisosService permisos;

    // La lista y la consulta por id solo alcanzan a quien comparte un local con quien consulta.
    // Para cualquier otra persona la respuesta es 404, igual que si no existiera.

    @GetMapping
    public ResponseEntity<List<Usuario>> getAllUsuarios(@AuthenticationPrincipal AuthenticatedUser yo) {
        return ResponseEntity.ok(permisos.usuariosVisibles(yo.id(), usuarioService.findAll()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<Usuario> getUsuarioById(@PathVariable Long id,
                                                  @AuthenticationPrincipal AuthenticatedUser yo) {
        if (!permisos.puedeVerUsuario(yo.id(), id)) {
            return ResponseEntity.notFound().build();
        }
        return usuarioService.findById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    // Abierta a cualquier usuario autenticado: así el admin de un local invita a quien aún no
    // comparte local con él, escribiendo su correo exacto.
    @GetMapping("/email/{email}")
    public ResponseEntity<Usuario> getUsuarioByEmail(@PathVariable String email) {
        return usuarioService.findByEmail(email)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> updateUsuario(@PathVariable Long id,
                                           @RequestBody UpdateUsuarioRequest request,
                                           @AuthenticationPrincipal AuthenticatedUser actual) {
        // No hay rol de administrador global: cada usuario solo puede modificar su cuenta
        if (!actual.id().equals(id)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }

        Optional<Usuario> usuarioOpt = usuarioService.findById(id);
        if (usuarioOpt.isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        if (isBlankIfPresent(request.nombre()) || isBlankIfPresent(request.apellido())
                || isBlankIfPresent(request.email()) || isBlankIfPresent(request.contrasenia())) {
            return ResponseEntity.badRequest().body("Los campos enviados no pueden estar vacíos");
        }
        if (request.contrasenia() != null && UsuarioService.isPasswordTooLong(request.contrasenia())) {
            return ResponseEntity.badRequest().body("La contraseña no puede superar los 72 bytes");
        }
        if (request.email() != null && usuarioService.findByEmail(request.email())
                .filter(otro -> !otro.getId().equals(id))
                .isPresent()) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body("El email ya está registrado");
        }

        // Se modifica la entidad existente, solo en los campos editables
        Usuario usuario = usuarioOpt.get();
        if (request.nombre() != null) {
            usuario.setNombre(request.nombre());
        }
        if (request.apellido() != null) {
            usuario.setApellido(request.apellido());
        }
        if (request.email() != null) {
            usuario.setEmail(request.email());
        }
        if (request.contrasenia() != null) {
            usuario.setContrasenia(usuarioService.encodePassword(request.contrasenia()));
        }
        return ResponseEntity.ok(usuarioService.save(usuario));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteUsuario(@PathVariable Long id,
                                              @AuthenticationPrincipal AuthenticatedUser actual) {
        if (!actual.id().equals(id)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        if (usuarioService.findById(id).isPresent()) {
            if (!localRepository.findByAdminId(id).isEmpty()) {
                throw new ConflictException("Administras un local: traspasa su función o bórralo antes "
                        + "de eliminar tu cuenta");
            }
            // Al borrar la cuenta se borran sus items (campo deprecated "usuario"). En datos
            // antiguos, uno de una banda o de otra persona puede tener todavía ese campo
            boolean arrastraEquipoAjeno = itemRepository.findByUsuarioId(id).stream()
                    .anyMatch(item -> item.getPropietarioBanda() != null
                            || (item.getPropietarioUsuario() != null
                                    && !item.getPropietarioUsuario().getId().equals(id)));
            if (arrastraEquipoAjeno) {
                throw new ConflictException("Hay equipo de una banda o de otra persona asociado a tu cuenta "
                        + "y se borraría con ella");
            }
            ConflictException.siQuedanDatosVinculados(() -> usuarioService.deleteById(id),
                    "La cuenta todavía tiene bandas, reservas, préstamos u otros datos vinculados "
                            + "y no se puede eliminar");
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.notFound().build();
    }

    private static boolean isBlankIfPresent(String value) {
        return value != null && value.isBlank();
    }
}
