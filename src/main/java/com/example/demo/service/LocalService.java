package com.example.demo.service;

import com.example.demo.exception.ConflictException;
import com.example.demo.model.Item;
import com.example.demo.repository.ItemRepository;
import com.example.demo.model.Local;
import com.example.demo.model.Usuario;
import com.example.demo.model.UsuarioLocal;
import com.example.demo.repository.LocalRepository;
import com.example.demo.repository.UsuarioRepository;
import com.example.demo.repository.UsuarioLocalRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
public class LocalService {

    @Autowired
    private LocalRepository localRepository;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private UsuarioLocalRepository usuarioLocalRepository;

    @Autowired
    private ItemRepository itemRepository;

    public List<Local> findAll() {
        return localRepository.findAll();
    }

    public Optional<Local> findById(Long id) {
        return localRepository.findById(id);
    }

    public List<Local> findByAdminId(Long adminId) {
        return localRepository.findByAdminId(adminId);
    }

    /** Un local nuevo tiene como primer miembro a su admin. */
    @Transactional
    public Local crear(Local local) {
        Local creado = localRepository.save(local);
        usuarioLocalRepository.save(new UsuarioLocal(creado.getAdmin(), creado));
        return creado;
    }

    public Local save(Local local) {
        return localRepository.save(local);
    }

    public void deleteById(Long id) {
        localRepository.deleteById(id);
    }

    /**
     * No se borra un local con equipo de otros miembros o de bandas. El equipo personal del
     * admin que está en él se borra con el local.
     */
    public void eliminar(Long localId, Long adminId) {
        boolean hayEquipoAjeno = itemRepository.findByLocalActualIdInOrLocalOriginalIdIn(List.of(localId))
                .stream()
                .anyMatch(item -> !esEquipoPersonalDe(item, adminId));
        if (hayEquipoAjeno) {
            throw new ConflictException("El local tiene equipo de otros miembros o de bandas: "
                    + "hay que moverlo antes de borrarlo");
        }
        ConflictException.siQuedanDatosVinculados(() -> localRepository.deleteById(localId),
                "El local todavía tiene bandas, reservas, préstamos o equipo vinculado");
    }

    private static boolean esEquipoPersonalDe(Item item, Long usuarioId) {
        if (item.getPropietarioBanda() != null) {
            return false;
        }
        // Los datos antiguos solo tienen el campo deprecated "usuario"
        Usuario propietario = item.getPropietarioUsuario() != null ? item.getPropietarioUsuario() : item.getUsuario();
        return propietario != null && propietario.getId().equals(usuarioId);
    }

    /** Cambia el admin. El anterior y el nuevo quedan como miembros. */
    @Transactional
    public Local traspasarAdmin(Local local, Usuario nuevo) {
        usuarioLocalRepository.save(new UsuarioLocal(local.getAdmin(), local));
        usuarioLocalRepository.save(new UsuarioLocal(nuevo, local));
        local.setAdmin(nuevo);
        return localRepository.save(local);
    }

    public Local addUsuario(Long localId, Long usuarioId) {
        Optional<Local> localOpt = localRepository.findById(localId);
        Optional<Usuario> usuarioOpt = usuarioRepository.findById(usuarioId);

        if (localOpt.isPresent() && usuarioOpt.isPresent()) {
            Local local = localOpt.get();
            Usuario usuario = usuarioOpt.get();

            UsuarioLocal usuarioLocal = new UsuarioLocal(usuario, local);
            usuarioLocalRepository.save(usuarioLocal);

            return localRepository.findById(localId).orElse(null);
        }
        return null;
    }
}
