package com.example.demo.service;

import com.example.demo.model.*;
import com.example.demo.repository.BandaRepository;
import com.example.demo.repository.LocalRepository;
import com.example.demo.repository.UsuarioLocalRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/** Quién recibe el aviso de un item vencido: las mismas personas que pueden gestionarlo. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class GestoresDeItemTest {

    @Mock
    private LocalRepository localRepository;

    @Mock
    private UsuarioLocalRepository usuarioLocalRepository;

    @Mock
    private BandaRepository bandaRepository;

    @InjectMocks
    private PermisosService permisos;

    @Test
    void elDuenioPersonalEsElUnicoGestor() {
        Usuario duenio = usuario(1L);
        Item item = new Item(duenio, "Pedal", 1, null);

        assertThat(permisos.gestoresDeItem(item)).containsExactly(duenio);
    }

    @Test
    void deUnItemDeBandaSoloGestionanLosMiembrosQueEstanEnSuLocal() {
        Usuario admin = usuario(9L);
        Local local = new Local("Sala", admin);
        local.setId(50L);
        Usuario enElLocal = usuario(1L);
        Usuario fueraDelLocal = usuario(2L);
        Banda banda = new Banda("Banda", local);
        banda.setId(20L);
        banda.setMiembros(Set.of(enElLocal, fueraDelLocal));
        Item item = new Item(banda, "Batería", 1, local);

        when(localRepository.findByAdminId(1L)).thenReturn(List.of());
        when(localRepository.findByAdminId(2L)).thenReturn(List.of());
        when(usuarioLocalRepository.findByUsuarioId(1L)).thenReturn(List.of(new UsuarioLocal(enElLocal, local)));
        when(usuarioLocalRepository.findByUsuarioId(2L)).thenReturn(List.of());
        when(bandaRepository.findByMiembrosId(1L)).thenReturn(List.of(banda));
        when(bandaRepository.findByMiembrosId(2L)).thenReturn(List.of(banda));

        assertThat(permisos.gestoresDeItem(item)).containsExactly(enElLocal);
    }

    @Test
    void unItemSinDuenioNoTieneGestores() {
        assertThat(permisos.gestoresDeItem(new Item())).isEmpty();
    }

    private static Usuario usuario(Long id) {
        Usuario u = new Usuario("U" + id, "Test", "u" + id + "@test.com", "x");
        u.setId(id);
        return u;
    }
}
