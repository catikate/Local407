package com.example.demo.controller;

import com.example.demo.model.Banda;
import com.example.demo.model.Item;
import com.example.demo.model.Local;
import com.example.demo.service.ItemService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Objects;
import com.example.demo.security.AuthenticatedUser;
import com.example.demo.service.PermisosService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

@RestController
@RequestMapping("/api/items")
public class ItemController {

    @Autowired
    private ItemService itemService;

    @Autowired
    private PermisosService permisos;

    @GetMapping
    public ResponseEntity<List<Item>> getAllItems(@AuthenticationPrincipal AuthenticatedUser yo) {
        return ResponseEntity.ok(permisos.itemsVisibles(yo.id(), itemService.findAll()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<Item> getItemById(@PathVariable Long id, @AuthenticationPrincipal AuthenticatedUser yo) {
        return itemService.findById(id)
                .map(item -> {
                    permisos.exigirVerItem(yo.id(), item);
                    return ResponseEntity.ok(item);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/usuario/{usuarioId}")
    public ResponseEntity<List<Item>> getItemsByUsuarioId(@PathVariable Long usuarioId,
                                                          @AuthenticationPrincipal AuthenticatedUser yo) {
        permisos.exigirSoyYo(yo.id(), usuarioId);
        return ResponseEntity.ok(itemService.findByUsuarioId(usuarioId));
    }

    @GetMapping("/local/{localId}")
    public ResponseEntity<List<Item>> getItemsByLocalId(@PathVariable Long localId,
                                                        @AuthenticationPrincipal AuthenticatedUser yo) {
        permisos.exigirPerteneceALocal(yo.id(), localId);
        return ResponseEntity.ok(itemService.findByLocalId(localId));
    }

    @GetMapping("/prestado/{prestadoAId}")
    public ResponseEntity<List<Item>> getItemsByPrestadoAId(@PathVariable Long prestadoAId,
                                                            @AuthenticationPrincipal AuthenticatedUser yo) {
        permisos.exigirSoyYo(yo.id(), prestadoAId);
        return ResponseEntity.ok(itemService.findByPrestadoAId(prestadoAId));
    }

    @GetMapping("/usuario/{usuarioId}/locales")
    public ResponseEntity<List<Item>> getItemsByUsuarioLocales(@PathVariable Long usuarioId,
                                                               @AuthenticationPrincipal AuthenticatedUser yo) {
        permisos.exigirSoyYo(yo.id(), usuarioId);
        return ResponseEntity.ok(itemService.findByUsuarioLocales(usuarioId));
    }

    @PostMapping
    public ResponseEntity<Item> createItem(@RequestBody Item request,
                                           @AuthenticationPrincipal AuthenticatedUser yo) {
        boolean deUsuario = request.getPropietarioUsuario() != null;
        if (deUsuario == (request.getPropietarioBanda() != null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El item debe tener un propietario: un usuario o una banda");
        }

        // Entidad nueva: del cuerpo solo se copian los campos permitidos (nunca el id)
        Item item = new Item();
        item.setDescripcion(request.getDescripcion());
        item.setCantidad(request.getCantidad());
        if (deUsuario) {
            permisos.exigirSoyYo(yo.id(), request.getPropietarioUsuario().getId());
            item.setPropietarioUsuario(permisos.usuario(request.getPropietarioUsuario()));
        } else {
            Banda banda = permisos.bandaPropia(yo.id(), request.getPropietarioBanda());
            item.setPropietarioBanda(banda);
        }
        item.setLocalOriginal(permisos.localPropio(yo.id(), request.getLocalOriginal()));
        item.setLocalActual(permisos.localPropio(yo.id(), request.getLocalActual()));

        return ResponseEntity.status(HttpStatus.CREATED).body(itemService.save(item));
    }

    @PutMapping("/{id}")
    public ResponseEntity<Item> updateItem(@PathVariable Long id, @RequestBody Item request,
                                           @AuthenticationPrincipal AuthenticatedUser yo) {
        return itemService.findById(id)
                .map(item -> {
                    permisos.exigirGestionarItem(yo.id(), item);

                    // Primero se comprueba todo; el propietario no se puede cambiar
                    Local original = nuevoLocal(yo.id(), item.getLocalOriginal(), request.getLocalOriginal());
                    Local actual = nuevoLocal(yo.id(), item.getLocalActual(), request.getLocalActual());

                    item.setDescripcion(request.getDescripcion());
                    item.setCantidad(request.getCantidad());
                    item.setLocalOriginal(original);
                    item.setLocalActual(actual);
                    return ResponseEntity.ok(itemService.save(item));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteItem(@PathVariable Long id, @AuthenticationPrincipal AuthenticatedUser yo) {
        return itemService.findById(id)
                .map(item -> {
                    permisos.exigirGestionarItem(yo.id(), item);
                    itemService.deleteById(id);
                    return ResponseEntity.noContent().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }

    /** Solo se exige pertenecer al local cuando cambia (un item prestado puede estar en otro). */
    private Local nuevoLocal(Long yo, Local actual, Local pedido) {
        if (pedido == null || Objects.equals(pedido.getId(), actual.getId())) {
            return actual;
        }
        return permisos.localPropio(yo, pedido);
    }
}
