package com.example.demo.controller;

import com.example.demo.model.Invitacion;
import com.example.demo.model.InvitacionEstado;
import com.example.demo.service.InvitacionService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import com.example.demo.security.AuthenticatedUser;
import com.example.demo.service.PermisosService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

@RestController
@RequestMapping("/api/invitaciones")
public class InvitacionController {

    @Autowired
    private InvitacionService invitacionService;

    @Autowired
    private PermisosService permisos;

    @GetMapping
    public ResponseEntity<List<Invitacion>> getAllInvitaciones(@AuthenticationPrincipal AuthenticatedUser yo) {
        return ResponseEntity.ok(permisos.invitacionesPropias(yo.id(), invitacionService.findAll()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<Invitacion> getInvitacionById(@PathVariable Long id,
                                                        @AuthenticationPrincipal AuthenticatedUser yo) {
        return invitacionService.findById(id)
                .map(invitacion -> {
                    permisos.exigirVerInvitacion(yo.id(), invitacion);
                    return ResponseEntity.ok(invitacion);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/enviadas/{deId}")
    public ResponseEntity<List<Invitacion>> getInvitacionesEnviadas(@PathVariable Long deId,
                                                                    @AuthenticationPrincipal AuthenticatedUser yo) {
        permisos.exigirSoyYo(yo.id(), deId);
        return ResponseEntity.ok(invitacionService.findByDeId(deId));
    }

    @GetMapping("/recibidas/{aId}")
    public ResponseEntity<List<Invitacion>> getInvitacionesRecibidas(@PathVariable Long aId,
                                                                     @AuthenticationPrincipal AuthenticatedUser yo) {
        permisos.exigirSoyYo(yo.id(), aId);
        return ResponseEntity.ok(invitacionService.findByAId(aId));
    }

    @GetMapping("/local/{localId}")
    public ResponseEntity<List<Invitacion>> getInvitacionesByLocalId(@PathVariable Long localId,
                                                                     @AuthenticationPrincipal AuthenticatedUser yo) {
        permisos.exigirAdminDeLocal(yo.id(), localId);
        return ResponseEntity.ok(invitacionService.findByLocalId(localId));
    }

    @GetMapping("/estado/{estado}")
    public ResponseEntity<List<Invitacion>> getInvitacionesByEstado(@PathVariable InvitacionEstado estado,
                                                                    @AuthenticationPrincipal AuthenticatedUser yo) {
        return ResponseEntity.ok(permisos.invitacionesPropias(yo.id(), invitacionService.findByEstado(estado)));
    }

    @PostMapping
    public ResponseEntity<Invitacion> createInvitacion(@RequestBody Invitacion request,
                                                       @AuthenticationPrincipal AuthenticatedUser yo) {
        // Invitación nueva (sin id), pendiente y enviada por el usuario autenticado
        Invitacion invitacion = new Invitacion(
                permisos.usuario(yo.id()),
                permisos.usuario(request.getA()),
                permisos.localPropio(yo.id(), request.getLocal()));
        return ResponseEntity.status(HttpStatus.CREATED).body(invitacionService.save(invitacion));
    }

    /** El destinatario responde a la invitación; solo cambia el estado. */
    @PutMapping("/{id}")
    public ResponseEntity<Invitacion> updateInvitacion(@PathVariable Long id, @RequestBody Invitacion request,
                                                       @AuthenticationPrincipal AuthenticatedUser yo) {
        return invitacionService.findById(id)
                .map(invitacion -> {
                    permisos.exigirSoyYo(yo.id(), invitacion.getA().getId());
                    invitacion.setEstado(request.getEstado());
                    return ResponseEntity.ok(invitacionService.save(invitacion));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteInvitacion(@PathVariable Long id,
                                                 @AuthenticationPrincipal AuthenticatedUser yo) {
        return invitacionService.findById(id)
                .map(invitacion -> {
                    permisos.exigirBorrarInvitacion(yo.id(), invitacion);
                    invitacionService.deleteById(id);
                    return ResponseEntity.noContent().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }
}
