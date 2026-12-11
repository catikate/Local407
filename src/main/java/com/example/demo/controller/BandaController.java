package com.example.demo.controller;

import com.example.demo.model.Banda;
import com.example.demo.model.Local;
import com.example.demo.service.BandaService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import com.example.demo.security.AuthenticatedUser;
import com.example.demo.service.PermisosService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

@RestController
@RequestMapping("/api/bandas")
public class BandaController {

    @Autowired
    private BandaService bandaService;

    @Autowired
    private PermisosService permisos;

    // Las consultas quedan abiertas a cualquier usuario autenticado: las usan los formularios.
    // Los miembros solo se incluyen si quien consulta pertenece al local de la banda.

    @GetMapping
    public ResponseEntity<List<Banda>> getAllBandas(@AuthenticationPrincipal AuthenticatedUser yo) {
        return ResponseEntity.ok(permisos.bandasVisibles(yo.id(), bandaService.findAll()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<Banda> getBandaById(@PathVariable Long id,
                                              @AuthenticationPrincipal AuthenticatedUser yo) {
        return bandaService.findById(id)
                .map(banda -> ResponseEntity.ok(permisos.bandaVisible(yo.id(), banda)))
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/local/{localId}")
    public ResponseEntity<List<Banda>> getBandasByLocalId(@PathVariable Long localId,
                                                          @AuthenticationPrincipal AuthenticatedUser yo) {
        return ResponseEntity.ok(permisos.bandasVisibles(yo.id(), bandaService.findByLocalId(localId)));
    }

    @GetMapping("/search")
    public ResponseEntity<List<Banda>> searchBandasByNombre(@RequestParam String nombre,
                                                            @AuthenticationPrincipal AuthenticatedUser yo) {
        return ResponseEntity.ok(permisos.bandasVisibles(yo.id(), bandaService.findByNombre(nombre)));
    }

    @PostMapping
    public ResponseEntity<Banda> createBanda(@RequestBody Banda request,
                                             @AuthenticationPrincipal AuthenticatedUser yo) {
        // Banda nueva (sin id) en un local propio. Su único miembro es quien la crea
        Banda banda = new Banda(request.getNombre(), request.getDescripcion(),
                permisos.localPropio(yo.id(), request.getLocal()));
        banda.getMiembros().add(permisos.usuario(yo.id()));
        if (request.getColor() != null) {
            banda.setColor(request.getColor());
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(permisos.bandaVisible(yo.id(), bandaService.save(banda)));
    }

    @PutMapping("/{id}")
    public ResponseEntity<Banda> updateBanda(@PathVariable Long id, @RequestBody Banda request,
                                             @AuthenticationPrincipal AuthenticatedUser yo) {
        return bandaService.findById(id)
                .map(banda -> {
                    permisos.exigirGestionarBanda(yo.id(), banda);
                    Local destino = destinoDeBanda(yo.id(), banda, request.getLocal());

                    banda.setNombre(request.getNombre());
                    banda.setDescripcion(request.getDescripcion());
                    banda.setColor(request.getColor());
                    banda.setLocal(destino);
                    return ResponseEntity.ok(permisos.bandaVisible(yo.id(), bandaService.save(banda)));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteBanda(@PathVariable Long id, @AuthenticationPrincipal AuthenticatedUser yo) {
        return bandaService.findById(id)
                .map(banda -> {
                    permisos.exigirGestionarBanda(yo.id(), banda);
                    bandaService.eliminar(id);
                    return ResponseEntity.noContent().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/{bandaId}/miembros/{usuarioId}")
    public ResponseEntity<Banda> addMiembro(@PathVariable Long bandaId, @PathVariable Long usuarioId,
                                            @AuthenticationPrincipal AuthenticatedUser yo) {
        bandaService.findById(bandaId).ifPresent(banda -> {
            permisos.exigirGestionarBanda(yo.id(), banda);
            // Una banda no da acceso a su local: solo entra quien ya pertenece a él
            permisos.exigirQueEsteEnLocal(usuarioId, banda.getLocal().getId());
        });
        return responder(yo, () -> bandaService.addMiembro(bandaId, usuarioId));
    }

    @DeleteMapping("/{bandaId}/miembros/{usuarioId}")
    public ResponseEntity<Banda> removeMiembro(@PathVariable Long bandaId, @PathVariable Long usuarioId,
                                               @AuthenticationPrincipal AuthenticatedUser yo) {
        // Cualquiera puede salir; para quitar a otros hay que gestionar la banda
        if (!yo.id().equals(usuarioId)) {
            bandaService.findById(bandaId).ifPresent(banda -> permisos.exigirGestionarBanda(yo.id(), banda));
        }
        return responder(yo, () -> bandaService.removeMiembro(bandaId, usuarioId));
    }

    /** Para mover una banda hay que ser admin del destino, y todos sus miembros deben estar ya en él. */
    private Local destinoDeBanda(Long yo, Banda banda, Local pedido) {
        if (pedido == null || Objects.equals(pedido.getId(), banda.getLocal().getId())) {
            return banda.getLocal();
        }
        Local destino = permisos.local(pedido);
        permisos.exigirAdminDeLocal(yo, destino.getId());
        banda.getMiembros().forEach(m -> permisos.exigirQueEsteEnLocal(m.getId(), destino.getId()));
        return destino;
    }

    private ResponseEntity<Banda> responder(AuthenticatedUser yo, Supplier<Banda> accion) {
        Banda banda = accion.get();
        return banda != null ? ResponseEntity.ok(permisos.bandaVisible(yo.id(), banda)) : ResponseEntity.notFound().build();
    }
}
