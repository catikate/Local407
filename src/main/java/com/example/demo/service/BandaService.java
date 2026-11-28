package com.example.demo.service;

import com.example.demo.exception.ConflictException;
import com.example.demo.repository.ItemRepository;
import com.example.demo.model.Banda;
import com.example.demo.model.Usuario;
import com.example.demo.repository.BandaRepository;
import com.example.demo.repository.UsuarioRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class BandaService {

    @Autowired
    private BandaRepository bandaRepository;

    @Autowired
    private ItemRepository itemRepository;

    @Autowired
    private UsuarioRepository usuarioRepository;

    public List<Banda> findAll() {
        return bandaRepository.findAll();
    }

    public Optional<Banda> findById(Long id) {
        return bandaRepository.findById(id);
    }

    public List<Banda> findByLocalId(Long localId) {
        return bandaRepository.findByLocalId(localId);
    }

    public List<Banda> findByNombre(String nombre) {
        return bandaRepository.findByNombreContainingIgnoreCase(nombre);
    }

    public Banda save(Banda banda) {
        return bandaRepository.save(banda);
    }

    public void deleteById(Long id) {
        bandaRepository.deleteById(id);
    }

    /** Una banda con equipo no se borra: se borraría con ella. */
    public void eliminar(Long bandaId) {
        if (itemRepository.existsByPropietarioBandaId(bandaId)) {
            throw new ConflictException("La banda tiene equipo: sus miembros deben borrarlo antes");
        }
        ConflictException.siQuedanDatosVinculados(() -> bandaRepository.deleteById(bandaId),
                "La banda todavía tiene reservas o préstamos vinculados");
    }

    public Banda addMiembro(Long bandaId, Long usuarioId) {
        Optional<Banda> bandaOpt = bandaRepository.findById(bandaId);
        Optional<Usuario> usuarioOpt = usuarioRepository.findById(usuarioId);

        if (bandaOpt.isPresent() && usuarioOpt.isPresent()) {
            Banda banda = bandaOpt.get();
            Usuario usuario = usuarioOpt.get();
            banda.getMiembros().add(usuario);
            return bandaRepository.save(banda);
        }
        return null;
    }

    public Banda removeMiembro(Long bandaId, Long usuarioId) {
        Optional<Banda> bandaOpt = bandaRepository.findById(bandaId);
        Optional<Usuario> usuarioOpt = usuarioRepository.findById(usuarioId);

        if (bandaOpt.isPresent() && usuarioOpt.isPresent()) {
            Banda banda = bandaOpt.get();
            Usuario usuario = usuarioOpt.get();
            banda.getMiembros().remove(usuario);
            return bandaRepository.save(banda);
        }
        return null;
    }
}
