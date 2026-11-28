package com.example.demo.service;

import com.example.demo.exception.ConflictException;
import com.example.demo.model.InvitacionEstado;
import com.example.demo.model.Local;
import com.example.demo.model.UsuarioLocal.UsuarioLocalId;
import com.example.demo.repository.BandaRepository;
import com.example.demo.repository.InvitacionRepository;
import com.example.demo.repository.UsuarioLocalRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MembresiaService {

    @Autowired
    private UsuarioLocalRepository usuarioLocalRepository;

    @Autowired
    private BandaRepository bandaRepository;

    @Autowired
    private InvitacionRepository invitacionRepository;

    @Autowired
    private ReservaService reservaService;

    /**
     * Salida de un local, voluntaria o por decisión del admin: deja sus bandas, se cancelan
     * sus reservas personales futuras y se retiran sus aprobaciones e invitaciones
     * pendientes. Las reservas de banda y los préstamos se mantienen. Su equipo sigue
     * registrado en el local, y sigue siendo suyo, hasta que lo mueva o lo borre.
     */
    @Transactional
    public void salir(Long usuarioId, Local local) {
        if (local.getAdmin().getId().equals(usuarioId)) {
            throw new ConflictException(
                    "El admin no puede salir del local: antes tiene que traspasar su función");
        }
        bandaRepository.findByMiembrosId(usuarioId).stream()
                .filter(banda -> banda.getLocal().getId().equals(local.getId()))
                .forEach(banda -> {
                    banda.getMiembros().removeIf(miembro -> miembro.getId().equals(usuarioId));
                    bandaRepository.save(banda);
                });
        reservaService.alSalirDelLocal(usuarioId, local.getId());
        invitacionRepository.findByAId(usuarioId).stream()
                .filter(i -> i.getEstado() == InvitacionEstado.PENDIENTE
                        && i.getLocal().getId().equals(local.getId()))
                .forEach(invitacionRepository::delete);
        usuarioLocalRepository.findById(new UsuarioLocalId(usuarioId, local.getId()))
                .ifPresent(usuarioLocalRepository::delete);
    }
}
