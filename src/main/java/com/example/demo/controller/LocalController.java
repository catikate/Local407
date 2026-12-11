package com.example.demo.controller;

import com.example.demo.model.Usuario;
import com.example.demo.service.MembresiaService;
import com.example.demo.model.Local;
import com.example.demo.service.LocalService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import com.example.demo.security.AuthenticatedUser;
import com.example.demo.service.PermisosService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

@RestController
@RequestMapping("/api/locales")
public class LocalController {

    @Autowired
    private LocalService localService;

    @Autowired
    private PermisosService permisos;

    @Autowired
    private MembresiaService membresias;

    // La lista y el detalle quedan abiertos a cualquier usuario autenticado: los usan los formularios.
    // Los miembros (con su correo) solo se incluyen si quien consulta pertenece al local.

    @GetMapping
    public ResponseEntity<List<Local>> getAllLocales(@AuthenticationPrincipal AuthenticatedUser yo) {
        return ResponseEntity.ok(permisos.localesVisibles(yo.id(), localService.findAll()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<Local> getLocalById(@PathVariable Long id,
                                              @AuthenticationPrincipal AuthenticatedUser yo) {
        return localService.findById(id)
                .map(local -> ResponseEntity.ok(permisos.localVisible(yo.id(), local)))
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/admin/{adminId}")
    public ResponseEntity<List<Local>> getLocalesByAdminId(@PathVariable Long adminId,
                                                           @AuthenticationPrincipal AuthenticatedUser yo) {
        permisos.exigirSoyYo(yo.id(), adminId);
        return ResponseEntity.ok(permisos.localesVisibles(yo.id(), localService.findByAdminId(adminId)));
    }

    @PostMapping
    public ResponseEntity<Local> createLocal(@RequestBody Local request,
                                             @AuthenticationPrincipal AuthenticatedUser yo) {
        // Local nuevo (sin id ni relaciones) administrado por quien lo crea
        Local local = new Local(request.getNombre(), permisos.usuario(yo.id()));
        if (request.getColor() != null) {
            local.setColor(request.getColor());
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(permisos.localVisible(yo.id(), localService.crear(local)));
    }

    @PutMapping("/{id}")
    public ResponseEntity<Local> updateLocal(@PathVariable Long id, @RequestBody Local request,
                                             @AuthenticationPrincipal AuthenticatedUser yo) {
        return localService.findById(id)
                .map(local -> {
                    permisos.exigirAdminDeLocal(yo.id(), id);
                    // El admin solo cambia con el traspaso
                    local.setNombre(request.getNombre());
                    local.setColor(request.getColor());
                    return ResponseEntity.ok(permisos.localVisible(yo.id(), localService.save(local)));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteLocal(@PathVariable Long id, @AuthenticationPrincipal AuthenticatedUser yo) {
        if (localService.findById(id).isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        permisos.exigirAdminDeLocal(yo.id(), id);
        localService.eliminar(id, yo.id());
        return ResponseEntity.noContent().build();
    }

    /** El admin traspasa su función a otro miembro y sigue siendo miembro. */
    @PutMapping("/{localId}/admin/{usuarioId}")
    public ResponseEntity<Local> traspasarAdmin(@PathVariable Long localId, @PathVariable Long usuarioId,
                                                @AuthenticationPrincipal AuthenticatedUser yo) {
        Local local = localService.findById(localId).orElse(null);
        if (local == null) {
            return ResponseEntity.notFound().build();
        }
        permisos.exigirAdminDeLocal(yo.id(), localId);
        Usuario nuevo = permisos.usuario(usuarioId);
        if (nuevo == null) {
            return ResponseEntity.notFound().build();
        }
        permisos.exigirQueEsteEnLocal(usuarioId, localId);
        return ResponseEntity.ok(permisos.localVisible(yo.id(), localService.traspasarAdmin(local, nuevo)));
    }

    @PostMapping("/{localId}/usuarios/{usuarioId}")
    public ResponseEntity<Local> addUsuario(@PathVariable Long localId, @PathVariable Long usuarioId,
                                            @AuthenticationPrincipal AuthenticatedUser yo) {
        permisos.exigirAdminDeLocal(yo.id(), localId);
        Local local = localService.addUsuario(localId, usuarioId);
        if (local != null) {
            return ResponseEntity.ok(permisos.localVisible(yo.id(), local));
        }
        return ResponseEntity.notFound().build();
    }

    @DeleteMapping("/{localId}/usuarios/{usuarioId}")
    public ResponseEntity<Local> removeUsuario(@PathVariable Long localId, @PathVariable Long usuarioId,
                                               @AuthenticationPrincipal AuthenticatedUser yo) {
        permisos.exigirSalirOAdminDeLocal(yo.id(), usuarioId, localId);
        Local local = localService.findById(localId).orElse(null);
        if (local == null) {
            return ResponseEntity.notFound().build();
        }
        membresias.salir(usuarioId, local);
        return ResponseEntity.of(localService.findById(localId).map(l -> permisos.localVisible(yo.id(), l)));
    }
}
