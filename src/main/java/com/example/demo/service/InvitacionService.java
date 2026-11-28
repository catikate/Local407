package com.example.demo.service;

import org.springframework.transaction.annotation.Transactional;
import com.example.demo.repository.UsuarioLocalRepository;
import com.example.demo.model.UsuarioLocal;
import com.example.demo.model.Invitacion;
import com.example.demo.model.InvitacionEstado;
import com.example.demo.repository.InvitacionRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class InvitacionService {

    @Autowired
    private InvitacionRepository invitacionRepository;

    @Autowired
    private UsuarioLocalRepository usuarioLocalRepository;

    public List<Invitacion> findAll() {
        return invitacionRepository.findAll();
    }

    public Optional<Invitacion> findById(Long id) {
        return invitacionRepository.findById(id);
    }

    public List<Invitacion> findByDeId(Long deId) {
        return invitacionRepository.findByDeId(deId);
    }

    public List<Invitacion> findByAId(Long aId) {
        return invitacionRepository.findByAId(aId);
    }

    public List<Invitacion> findByLocalId(Long localId) {
        return invitacionRepository.findByLocalId(localId);
    }

    public List<Invitacion> findByEstado(InvitacionEstado estado) {
        return invitacionRepository.findByEstado(estado);
    }

    @Transactional
    public Invitacion responder(Invitacion invitacion, InvitacionEstado respuesta) {
        invitacion.setEstado(respuesta);
        if (respuesta == InvitacionEstado.ACEPTADA) {
            usuarioLocalRepository.save(new UsuarioLocal(invitacion.getA(), invitacion.getLocal()));
        }
        return invitacionRepository.save(invitacion);
    }

    public Invitacion save(Invitacion invitacion) {
        return invitacionRepository.save(invitacion);
    }

    public void deleteById(Long id) {
        invitacionRepository.deleteById(id);
    }
}