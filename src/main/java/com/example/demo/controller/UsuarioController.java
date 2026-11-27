package com.example.demo.controller;

import com.example.demo.dto.UpdateUsuarioRequest;
import com.example.demo.model.Usuario;
import com.example.demo.security.AuthenticatedUser;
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

    @GetMapping
    public ResponseEntity<List<Usuario>> getAllUsuarios() {
        return ResponseEntity.ok(usuarioService.findAll());
    }

    @GetMapping("/{id}")
    public ResponseEntity<Usuario> getUsuarioById(@PathVariable Long id) {
        return usuarioService.findById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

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
            usuarioService.deleteById(id);
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.notFound().build();
    }

    private static boolean isBlankIfPresent(String value) {
        return value != null && value.isBlank();
    }
}
