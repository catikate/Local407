package com.example.demo.dto;

import com.example.demo.model.EstadoPrestamo;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDateTime;

/** Campos editables de un préstamo. Un campo ausente (o null) no cambia. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record UpdatePrestamoRequest(LocalDateTime fechaDevolucionEsperada, EstadoPrestamo estado, String notas) {
}
