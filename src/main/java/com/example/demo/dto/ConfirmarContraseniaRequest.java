package com.example.demo.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Cuerpo de las acciones que piden la contraseña actual, como borrar la cuenta. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ConfirmarContraseniaRequest(String contraseniaActual) {
}
