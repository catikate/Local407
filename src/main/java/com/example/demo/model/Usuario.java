package com.example.demo.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "usuario")
@JsonIgnoreProperties({"localesAdministrados", "usuarioLocales", "items", "invitacionesEnviadas", "invitacionesRecibidas", "bandas"})
public class Usuario {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String nombre;

    @Column(nullable = false)
    private String apellido;

    @Column(nullable = false, unique = true)
    private String email;

    // Hash BCrypt. Nunca se incluye en las respuestas
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    @Column(nullable = false)
    private String contrasenia;

    // Sube con cada cambio de contraseña: los tokens emitidos con una versión anterior dejan de valer.
    // Nunca sale en las respuestas. Las cuentas existentes empiezan en 0, como sus tokens
    @JsonIgnore
    @Column(name = "token_version", nullable = false, columnDefinition = "integer not null default 0")
    private int tokenVersion = 0;

    // Sin cascade: borrar una cuenta nunca puede borrar un local
    @OneToMany(mappedBy = "admin")
    private Set<Local> localesAdministrados = new HashSet<>();

    @OneToMany(mappedBy = "usuario", cascade = CascadeType.ALL)
    private Set<UsuarioLocal> usuarioLocales = new HashSet<>();

    @OneToMany(mappedBy = "usuario", cascade = CascadeType.ALL)
    private Set<Item> items = new HashSet<>();

    @OneToMany(mappedBy = "de", cascade = CascadeType.ALL)
    private Set<Invitacion> invitacionesEnviadas = new HashSet<>();

    @OneToMany(mappedBy = "a", cascade = CascadeType.ALL)
    private Set<Invitacion> invitacionesRecibidas = new HashSet<>();

    @ManyToMany(mappedBy = "miembros")
    private Set<Banda> bandas = new HashSet<>();

    public Usuario() {}

    public Usuario(String nombre, String apellido, String email, String contrasenia) {
        this.nombre = nombre;
        this.apellido = apellido;
        this.email = email;
        this.contrasenia = contrasenia;
    }

    // Getters and Setters

    public Long getId() {
        return id;
    }

    public int getTokenVersion() {
        return tokenVersion;
    }

    public void setTokenVersion(int tokenVersion) {
        this.tokenVersion = tokenVersion;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getNombre() {
        return nombre;
    }

    public void setNombre(String nombre) {
        this.nombre = nombre;
    }

    public String getApellido() {
        return apellido;
    }

    public void setApellido(String apellido) {
        this.apellido = apellido;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getContrasenia() {
        return contrasenia;
    }

    public void setContrasenia(String contrasenia) {
        this.contrasenia = contrasenia;
    }

    public Set<Local> getLocalesAdministrados() {
        return localesAdministrados;
    }

    public void setLocalesAdministrados(Set<Local> localesAdministrados) {
        this.localesAdministrados = localesAdministrados;
    }

    public Set<UsuarioLocal> getUsuarioLocales() {
        return usuarioLocales;
    }

    public void setUsuarioLocales(Set<UsuarioLocal> usuarioLocales) {
        this.usuarioLocales = usuarioLocales;
    }

    public Set<Item> getItems() {
        return items;
    }

    public void setItems(Set<Item> items) {
        this.items = items;
    }

    public Set<Invitacion> getInvitacionesEnviadas() {
        return invitacionesEnviadas;
    }

    public void setInvitacionesEnviadas(Set<Invitacion> invitacionesEnviadas) {
        this.invitacionesEnviadas = invitacionesEnviadas;
    }

    public Set<Invitacion> getInvitacionesRecibidas() {
        return invitacionesRecibidas;
    }

    public void setInvitacionesRecibidas(Set<Invitacion> invitacionesRecibidas) {
        this.invitacionesRecibidas = invitacionesRecibidas;
    }

    public Set<Banda> getBandas() {
        return bandas;
    }

    public void setBandas(Set<Banda> bandas) {
        this.bandas = bandas;
    }
}