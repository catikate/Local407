package com.example.demo.controller;

import com.example.demo.service.MembresiaService;
import com.example.demo.dto.UsuarioLocalRequest;
import com.example.demo.model.Local;
import com.example.demo.model.Usuario;
import com.example.demo.model.UsuarioLocal;
import com.example.demo.model.UsuarioLocal.UsuarioLocalId;
import com.example.demo.service.UsuarioLocalService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import com.example.demo.security.AuthenticatedUser;
import com.example.demo.service.PermisosService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

@RestController
@RequestMapping("/api/usuario-locales")
public class UsuarioLocalController {

    @Autowired
    private UsuarioLocalService usuarioLocalService;

    @Autowired
    private PermisosService permisos;

    @Autowired
    private MembresiaService membresias;

    @GetMapping
    public ResponseEntity<List<UsuarioLocal>> getAllUsuarioLocales(@AuthenticationPrincipal AuthenticatedUser yo) {
        return ResponseEntity.ok(permisos.membresiasVisibles(yo.id(), usuarioLocalService.findAll()));
    }

    @GetMapping("/usuario/{usuarioId}")
    public ResponseEntity<List<UsuarioLocal>> getUsuarioLocalesByUsuarioId(@PathVariable Long usuarioId,
                                                                           @AuthenticationPrincipal AuthenticatedUser yo) {
        permisos.exigirSoyYo(yo.id(), usuarioId);
        return ResponseEntity.ok(usuarioLocalService.findByUsuarioId(usuarioId));
    }

    @GetMapping("/local/{localId}")
    public ResponseEntity<List<UsuarioLocal>> getUsuarioLocalesByLocalId(@PathVariable Long localId,
                                                                         @AuthenticationPrincipal AuthenticatedUser yo) {
        permisos.exigirPerteneceALocal(yo.id(), localId);
        return ResponseEntity.ok(usuarioLocalService.findByLocalId(localId));
    }

    @PostMapping
    public ResponseEntity<UsuarioLocal> createUsuarioLocal(@RequestBody UsuarioLocalRequest request,
                                                           @AuthenticationPrincipal AuthenticatedUser yo) {
        Local local = permisos.local(request.local());
        permisos.exigirAdminDeLocal(yo.id(), local.getId());
        Usuario usuario = permisos.usuario(request.usuario());
        UsuarioLocal savedUsuarioLocal = usuarioLocalService.save(new UsuarioLocal(usuario, local));
        return ResponseEntity.status(HttpStatus.CREATED).body(savedUsuarioLocal);
    }

    @DeleteMapping("/usuario/{usuarioId}/local/{localId}")
    public ResponseEntity<Void> deleteUsuarioLocal(@PathVariable Long usuarioId, @PathVariable Long localId,
                                                   @AuthenticationPrincipal AuthenticatedUser yo) {
        permisos.exigirSalirOAdminDeLocal(yo.id(), usuarioId, localId);
        UsuarioLocalId id = new UsuarioLocalId(usuarioId, localId);
        return usuarioLocalService.findById(id)
                .map(membresia -> {
                    membresias.salir(usuarioId, membresia.getLocal());
                    return ResponseEntity.noContent().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }
}
