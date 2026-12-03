package com.example.demo.dto;

import com.example.demo.model.Local;
import com.example.demo.model.Usuario;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Referencias {"id": 1} al usuario y al local de una membresía nueva. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record UsuarioLocalRequest(Usuario usuario, Local local) {
}
