package com.example.demo.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Datos que se aceptan al registrarse. Cualquier otro campo (id, rol, ...) se ignora.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RegisterRequest(String nombre, String apellido, String email, String contrasenia) {
}
