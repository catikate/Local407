package com.example.demo.controller;

import com.example.demo.dto.UpdatePrestamoRequest;
import com.example.demo.model.EstadoPrestamo;
import com.example.demo.model.Item;
import com.example.demo.model.Prestamo;
import com.example.demo.service.ItemService;
import com.example.demo.service.PrestamoService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import com.example.demo.security.AuthenticatedUser;
import com.example.demo.service.PermisosService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

@RestController
@RequestMapping("/api/prestamos")
public class PrestamoController {

    @Autowired
    private PrestamoService prestamoService;

    @Autowired
    private ItemService itemService;

    @Autowired
    private PermisosService permisos;

    private ResponseEntity<List<Prestamo>> visibles(AuthenticatedUser yo, List<Prestamo> prestamos) {
        return ResponseEntity.ok(permisos.prestamosVisibles(yo.id(), prestamos));
    }

    @GetMapping
    public ResponseEntity<List<Prestamo>> getAllPrestamos(@AuthenticationPrincipal AuthenticatedUser yo) {
        return visibles(yo, prestamoService.findAll());
    }

    @GetMapping("/{id}")
    public ResponseEntity<Prestamo> getPrestamoById(@PathVariable Long id,
                                                    @AuthenticationPrincipal AuthenticatedUser yo) {
        return prestamoService.findById(id)
                .map(prestamo -> {
                    permisos.exigirVerPrestamo(yo.id(), prestamo);
                    return ResponseEntity.ok(permisos.marcarGestionable(yo.id(), prestamo));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/item/{itemId}")
    public ResponseEntity<List<Prestamo>> getPrestamosByItemId(@PathVariable Long itemId,
                                                               @AuthenticationPrincipal AuthenticatedUser yo) {
        return visibles(yo, prestamoService.findByItemId(itemId));
    }

    @GetMapping("/prestado-por/{usuarioId}")
    public ResponseEntity<List<Prestamo>> getPrestamosByPrestadoPorId(@PathVariable Long usuarioId,
                                                                      @AuthenticationPrincipal AuthenticatedUser yo) {
        permisos.exigirSoyYo(yo.id(), usuarioId);
        return ResponseEntity.ok(prestamoService.findByPrestadoPorId(usuarioId));
    }

    @GetMapping("/prestado-a-usuario/{usuarioId}")
    public ResponseEntity<List<Prestamo>> getPrestamosByPrestadoAUsuarioId(@PathVariable Long usuarioId,
                                                                           @AuthenticationPrincipal AuthenticatedUser yo) {
        permisos.exigirSoyYo(yo.id(), usuarioId);
        return ResponseEntity.ok(prestamoService.findByPrestadoAUsuarioId(usuarioId));
    }

    @GetMapping("/prestado-a-banda/{bandaId}")
    public ResponseEntity<List<Prestamo>> getPrestamosByPrestadoABandaId(@PathVariable Long bandaId,
                                                                         @AuthenticationPrincipal AuthenticatedUser yo) {
        permisos.exigirMiembroDeBanda(yo.id(), bandaId);
        return ResponseEntity.ok(prestamoService.findByPrestadoABandaId(bandaId));
    }

    @GetMapping("/estado/{estado}")
    public ResponseEntity<List<Prestamo>> getPrestamosByEstado(@PathVariable EstadoPrestamo estado,
                                                               @AuthenticationPrincipal AuthenticatedUser yo) {
        return visibles(yo, prestamoService.findByEstado(estado));
    }

    @GetMapping("/vencidos")
    public ResponseEntity<List<Prestamo>> getPrestamosVencidos(@AuthenticationPrincipal AuthenticatedUser yo) {
        return visibles(yo, prestamoService.findVencidos());
    }

    @PostMapping
    public ResponseEntity<?> createPrestamo(@RequestBody Prestamo request,
                                            @AuthenticationPrincipal AuthenticatedUser yo) {
        if (request.getItem() == null || request.getItem().getId() == null) {
            return ResponseEntity.badRequest().body("El item es obligatorio");
        }
        Item item = itemService.findById(request.getItem().getId()).orElse(null);
        if (item == null) {
            return ResponseEntity.badRequest().body("Item no encontrado");
        }
        permisos.exigirGestionarItem(yo.id(), item);

        // Préstamo nuevo (sin id): quien presta es el usuario autenticado y el origen sale del item
        Prestamo prestamo = new Prestamo();
        prestamo.setItem(item);
        prestamo.setPrestadoPor(permisos.usuario(yo.id()));
        if (request.getPrestadoAUsuario() != null) {
            prestamo.setPrestadoAUsuario(permisos.usuario(request.getPrestadoAUsuario()));
        }
        if (request.getPrestadoABanda() != null) {
            prestamo.setPrestadoABanda(permisos.banda(request.getPrestadoABanda()));
        }
        prestamo.setLocalOrigen(item.getLocalOriginal());
        prestamo.setLocalDestino(permisos.local(request.getLocalDestino()));
        prestamo.setFechaDevolucionEsperada(request.getFechaDevolucionEsperada());
        prestamo.setNotas(request.getNotas());

        try {
            Prestamo savedPrestamo = prestamoService.crearPrestamo(prestamo);
            return ResponseEntity.status(HttpStatus.CREATED).body(savedPrestamo);
        } catch (IllegalStateException | IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @PutMapping("/{id}")
    public ResponseEntity<Prestamo> updatePrestamo(@PathVariable Long id,
                                                   @RequestBody UpdatePrestamoRequest request,
                                                   @AuthenticationPrincipal AuthenticatedUser yo) {
        return prestamoService.findById(id)
                .map(existing -> {
                    permisos.exigirGestionarPrestamo(yo.id(), existing);
                    if (request.fechaDevolucionEsperada() == null && request.estado() == null
                            && request.notas() == null) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No hay nada que actualizar");
                    }
                    return ResponseEntity.ok(
                            prestamoService.actualizarPrestamo(existing, aplicar(existing, request)));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    /** Copia del préstamo con los cambios: item, partes y locales no se pueden modificar. */
    private static Prestamo aplicar(Prestamo existing, UpdatePrestamoRequest request) {
        Prestamo cambios = new Prestamo();
        cambios.setId(existing.getId());
        cambios.setItem(existing.getItem());
        cambios.setPrestadoPor(existing.getPrestadoPor());
        cambios.setPrestadoAUsuario(existing.getPrestadoAUsuario());
        cambios.setPrestadoABanda(existing.getPrestadoABanda());
        cambios.setLocalOrigen(existing.getLocalOrigen());
        cambios.setLocalDestino(existing.getLocalDestino());
        cambios.setFechaPrestamo(existing.getFechaPrestamo());
        cambios.setFechaDevolucionReal(existing.getFechaDevolucionReal());
        cambios.setFechaDevolucionEsperada(request.fechaDevolucionEsperada() != null
                ? request.fechaDevolucionEsperada() : existing.getFechaDevolucionEsperada());
        cambios.setEstado(request.estado() != null ? request.estado() : existing.getEstado());
        cambios.setNotas(request.notas() != null ? request.notas() : existing.getNotas());
        return cambios;
    }

    @PutMapping("/{id}/devolver")
    public ResponseEntity<?> devolverPrestamo(@PathVariable Long id,
                                              @AuthenticationPrincipal AuthenticatedUser yo) {
        prestamoService.findById(id)
                .ifPresent(prestamo -> permisos.exigirGestionarPrestamo(yo.id(), prestamo));
        try {
            Prestamo prestamo = prestamoService.devolverPrestamo(id);
            return ResponseEntity.ok(prestamo);
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    /** Quien tiene el item avisa de que ya lo ha devuelto; el préstamo no se cierra hasta que se confirme. */
    @PostMapping("/{id}/aviso-devolucion")
    public ResponseEntity<?> avisarDevolucion(@PathVariable Long id,
                                              @AuthenticationPrincipal AuthenticatedUser yo) {
        prestamoService.findById(id)
                .ifPresent(prestamo -> permisos.exigirAvisarDevolucion(yo.id(), prestamo));
        try {
            prestamoService.avisarDevolucion(id, yo.id());
            return ResponseEntity.noContent().build();
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    /** Solo actualiza los préstamos en los que participa quien lo pide. */
    @PutMapping("/actualizar-vencidos")
    public ResponseEntity<Void> actualizarPrestamosVencidos(@AuthenticationPrincipal AuthenticatedUser yo) {
        permisos.prestamosVisibles(yo.id(), prestamoService.findVencidos())
                .forEach(prestamo -> {
                    prestamo.setEstado(EstadoPrestamo.VENCIDO);
                    prestamoService.save(prestamo);
                });
        return ResponseEntity.ok().build();
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deletePrestamo(@PathVariable Long id,
                                               @AuthenticationPrincipal AuthenticatedUser yo) {
        return prestamoService.findById(id)
                .map(prestamo -> {
                    permisos.exigirGestionarPrestamo(yo.id(), prestamo);
                    prestamoService.deleteById(id);
                    return ResponseEntity.noContent().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }
}
