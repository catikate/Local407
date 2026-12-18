package com.example.demo.security;

import com.example.demo.repository.UsuarioRepository;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    @Autowired
    private JwtUtil jwtUtil;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        final String authorizationHeader = request.getHeader("Authorization");

        if (authorizationHeader != null && authorizationHeader.startsWith("Bearer ")
                && SecurityContextHolder.getContext().getAuthentication() == null) {
            authenticate(authorizationHeader.substring(7), request);
        }

        filterChain.doFilter(request, response);
    }

    private void authenticate(String jwt, HttpServletRequest request) {
        Long userId;
        int tokenVersion;
        try {
            // La firma y la caducidad se comprueban al leer el token
            userId = jwtUtil.extractUserId(jwt);
            tokenVersion = jwtUtil.extractTokenVersion(jwt);
        } catch (JwtException | IllegalArgumentException e) {
            logger.debug("Token JWT no válido: " + e.getMessage());
            return;
        }
        if (userId == null) {
            return; // token antiguo, sin id: hay que volver a iniciar sesión
        }

        // La identidad es el id del token; si la cuenta ya no existe, o su contraseña cambió
        // después de emitirlo (otra versión), el token no vale
        usuarioRepository.findById(userId).filter(usuario -> usuario.getTokenVersion() == tokenVersion)
                .ifPresent(usuario -> {
            UsernamePasswordAuthenticationToken authenticationToken = new UsernamePasswordAuthenticationToken(
                    new AuthenticatedUser(usuario.getId(), usuario.getEmail()), null, new ArrayList<>());
            authenticationToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(authenticationToken);
        });
    }
}
