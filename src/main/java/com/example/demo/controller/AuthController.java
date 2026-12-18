package com.example.demo.controller;

import com.example.demo.dto.AuthResponse;
import com.example.demo.dto.LoginRequest;
import com.example.demo.dto.RegisterRequest;
import com.example.demo.model.Usuario;
import com.example.demo.security.JwtUtil;
import com.example.demo.service.UsuarioService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Optional;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    @Autowired
    private UsuarioService usuarioService;

    @Autowired
    private JwtUtil jwtUtil;

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest loginRequest) {
        Optional<Usuario> usuarioOpt = usuarioService.findByEmail(loginRequest.getEmail());

        if (usuarioOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body("Usuario no encontrado");
        }

        Usuario usuario = usuarioOpt.get();

        if (!usuarioService.verificarContrasenia(usuario, loginRequest.getContrasenia())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body("Contraseña incorrecta");
        }

        String token = jwtUtil.generateToken(usuario.getId(), usuario.getEmail(), usuario.getTokenVersion());

        AuthResponse response = new AuthResponse(
                token,
                usuario.getEmail(),
                usuario.getNombre(),
                usuario.getApellido(),
                usuario.getId()
        );

        return ResponseEntity.ok(response);
    }

    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody RegisterRequest request) {
        if (isBlank(request.nombre()) || isBlank(request.apellido())
                || isBlank(request.email()) || isBlank(request.contrasenia())) {
            return ResponseEntity.badRequest()
                    .body("Nombre, apellido, email y contraseña son obligatorios");
        }

        if (UsuarioService.isPasswordTooLong(request.contrasenia())) {
            return ResponseEntity.badRequest().body("La contraseña no puede superar los 72 bytes");
        }

        if (usuarioService.findByEmail(request.email()).isPresent()) {
            return emailEnUso();
        }

        // Siempre una entidad nueva, sin id: el registro nunca puede sobrescribir una cuenta
        Usuario usuario = new Usuario(request.nombre(), request.apellido(),
                request.email(), request.contrasenia());

        Usuario savedUsuario;
        try {
            savedUsuario = usuarioService.crear(usuario);
        } catch (DataIntegrityViolationException e) {
            // Otro registro con el mismo email ha llegado entre la comprobación y el guardado
            if (usuarioService.findByEmail(request.email()).isPresent()) {
                return emailEnUso();
            }
            throw e;
        }

        String token = jwtUtil.generateToken(savedUsuario.getId(), savedUsuario.getEmail(),
                savedUsuario.getTokenVersion());

        AuthResponse response = new AuthResponse(
                token,
                savedUsuario.getEmail(),
                savedUsuario.getNombre(),
                savedUsuario.getApellido(),
                savedUsuario.getId()
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    private static ResponseEntity<String> emailEnUso() {
        return ResponseEntity.status(HttpStatus.CONFLICT).body("El email ya está registrado");
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
