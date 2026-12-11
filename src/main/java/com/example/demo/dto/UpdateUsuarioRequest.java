package com.example.demo.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Únicos campos que un usuario puede modificar. Un campo ausente (o null) no cambia;
 * cualquier otro (id, rol, relaciones, ...) se ignora.
 *
 * Cambiar el email o la contraseña exige además {@code contraseniaActual}; el nombre y el
 * apellido no.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record UpdateUsuarioRequest(String nombre, String apellido, String email, String contrasenia,
                                   String contraseniaActual) {
}
