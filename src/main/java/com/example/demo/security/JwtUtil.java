package com.example.demo.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

@Component
public class JwtUtil {

    private static final String USER_ID_CLAIM = "uid";
    private static final String TOKEN_VERSION_CLAIM = "ver";
    private final SecretKey SECRET_KEY;
    private static final long JWT_TOKEN_VALIDITY = 1000 * 60 * 60 * 10; // 10 hours

    static final int MIN_SECRET_LENGTH = 32;

    /** La clave por defecto de compose.yaml. Es pública: solo vale con el perfil "demo". */
    static final String PUBLIC_DEMO_SECRET = "local407-demo-only-secret-key-change-me-0123456789";

    public JwtUtil(@Value("${jwt.secret}") String secret, Environment environment) {
        comprobarClave(secret, environment);
        this.SECRET_KEY = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    /** Impide arrancar con una clave débil o conocida. El mensaje nunca incluye la clave. */
    private static void comprobarClave(String secret, Environment environment) {
        if (secret.length() < MIN_SECRET_LENGTH) {
            throw new IllegalStateException(
                    "JWT_SECRET debe tener al menos " + MIN_SECRET_LENGTH + " caracteres");
        }
        if (PUBLIC_DEMO_SECRET.equals(secret) && !environment.acceptsProfiles(Profiles.of("demo"))) {
            throw new IllegalStateException(
                    "JWT_SECRET es la clave pública de demo, que solo se admite con el perfil \"demo\". "
                            + "Define tu propia clave");
        }
    }

    public String extractEmail(String token) {
        return extractClaim(token, Claims::getSubject);
    }

    public Date extractExpiration(String token) {
        return extractClaim(token, Claims::getExpiration);
    }

    public <T> T extractClaim(String token, Function<Claims, T> claimsResolver) {
        final Claims claims = extractAllClaims(token);
        return claimsResolver.apply(claims);
    }

    private Claims extractAllClaims(String token) {
        return Jwts.parser()
                .verifyWith(SECRET_KEY)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    private Boolean isTokenExpired(String token) {
        return extractExpiration(token).before(new Date());
    }

    /** Id del usuario del token, o null si el token no lo incluye. */
    public Long extractUserId(String token) {
        Number userId = extractClaim(token, claims -> claims.get(USER_ID_CLAIM, Number.class));
        return userId == null ? null : userId.longValue();
    }

    /** Versión de sesión del token. Los emitidos antes de existir este campo cuentan como 0. */
    public int extractTokenVersion(String token) {
        Number version = extractClaim(token, claims -> claims.get(TOKEN_VERSION_CLAIM, Number.class));
        return version == null ? 0 : version.intValue();
    }

    public String generateToken(Long userId, String email) {
        return generateToken(userId, email, 0);
    }

    public String generateToken(Long userId, String email, int tokenVersion) {
        Map<String, Object> claims = new HashMap<>();
        claims.put(USER_ID_CLAIM, userId);
        claims.put(TOKEN_VERSION_CLAIM, tokenVersion);
        return createToken(claims, email);
    }

    private String createToken(Map<String, Object> claims, String subject) {
        return Jwts.builder()
                .setClaims(claims)
                .setSubject(subject)
                .setIssuedAt(new Date(System.currentTimeMillis()))
                .setExpiration(new Date(System.currentTimeMillis() + JWT_TOKEN_VALIDITY))
                .signWith(SECRET_KEY)
                .compact();
    }

    public Boolean validateToken(String token, String email) {
        final String extractedEmail = extractEmail(token);
        return (extractedEmail.equals(email) && !isTokenExpired(token));
    }
}