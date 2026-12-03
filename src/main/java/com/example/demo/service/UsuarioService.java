package com.example.demo.service;

import com.example.demo.model.Usuario;
import com.example.demo.repository.UsuarioRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

@Service
public class UsuarioService {

    private static final Logger log = LoggerFactory.getLogger(UsuarioService.class);
    private static final int MAX_PASSWORD_BYTES = 72;
    private static final Pattern BCRYPT_HASH = Pattern.compile("^\\$2[aby]\\$\\d{2}\\$[./A-Za-z0-9]{53}$");

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    public List<Usuario> findAll() {
        return usuarioRepository.findAll();
    }

    public Optional<Usuario> findById(Long id) {
        return usuarioRepository.findById(id);
    }

    public Optional<Usuario> findByEmail(String email) {
        return usuarioRepository.findByEmail(email);
    }

    /** Crea un usuario guardando el hash BCrypt de la contraseña recibida. */
    public Usuario crear(Usuario usuario) {
        usuario.setContrasenia(encodePassword(usuario.getContrasenia()));
        return usuarioRepository.save(usuario);
    }

    public String encodePassword(String rawPassword) {
        return passwordEncoder.encode(rawPassword);
    }

    /** BCrypt solo admite 72 bytes. */
    public static boolean isPasswordTooLong(String rawPassword) {
        return rawPassword.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES;
    }

    /**
     * Comprueba la contraseña. Las cuentas antiguas, guardadas en texto plano, se
     * convierten a BCrypt la primera vez que inician sesión correctamente.
     */
    public boolean verificarContrasenia(Usuario usuario, String rawPassword) {
        String stored = usuario.getContrasenia();
        if (rawPassword == null || stored == null) {
            return false;
        }

        // Un hash guardado solo se compara con BCrypt: enviar el propio hash no sirve para entrar
        if (BCRYPT_HASH.matcher(stored).matches()) {
            return !isPasswordTooLong(rawPassword) && passwordEncoder.matches(rawPassword, stored);
        }

        boolean matches = MessageDigest.isEqual(
                stored.getBytes(StandardCharsets.UTF_8),
                rawPassword.getBytes(StandardCharsets.UTF_8));
        if (matches) {
            if (isPasswordTooLong(rawPassword)) {
                log.warn("El usuario {} tiene una contraseña de más de {} bytes y no se puede cifrar; debe cambiarla",
                        usuario.getId(), MAX_PASSWORD_BYTES);
            } else {
                usuario.setContrasenia(encodePassword(rawPassword));
                usuarioRepository.save(usuario);
            }
        }
        return matches;
    }

    public Usuario save(Usuario usuario) {
        return usuarioRepository.save(usuario);
    }

    public void deleteById(Long id) {
        usuarioRepository.deleteById(id);
    }
}