package com.example.demo.service;

import com.example.demo.model.*;
import com.example.demo.repository.BandaRepository;
import com.example.demo.repository.LocalRepository;
import com.example.demo.repository.UsuarioLocalRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Un préstamo vencido de un item de banda lo ve y lo gestiona toda la banda, no solo quien lo
 * prestó; quien lo recibió lo ve pero no lo gestiona.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PrestamoPuedeGestionarTest {

    @Mock
    private LocalRepository localRepository;

    @Mock
    private UsuarioLocalRepository usuarioLocalRepository;

    @Mock
    private BandaRepository bandaRepository;

    @InjectMocks
    private PermisosService permisos;

    private final Usuario ana = usuario(1L);       // miembro de la banda, no prestó
    private final Usuario bruno = usuario(2L);     // miembro de la banda, prestó
    private final Usuario carla = usuario(3L);     // recibió el préstamo, no es de la banda
    private final Usuario ajena = usuario(4L);     // sin relación
    private Prestamo prestamo;

    @BeforeEach
    void preparar() {
        Local local = new Local("Sala", ana);
        local.setId(50L);
        Banda banda = new Banda("Los Reverb", local);
        banda.setId(20L);
        banda.setMiembros(Set.of(ana, bruno));
        Item micro = new Item(banda, "Micrófono", 1, local);

        prestamo = new Prestamo(micro, bruno, LocalDateTime.now().minusDays(2));
        prestamo.setPrestadoAUsuario(carla);
        prestamo.setEstado(EstadoPrestamo.VENCIDO);

        for (Usuario u : List.of(ana, bruno, carla, ajena)) {
            when(localRepository.findByAdminId(u.getId())).thenReturn(List.of());
            when(usuarioLocalRepository.findByUsuarioId(u.getId()))
                    .thenReturn(u == ajena ? List.of() : List.of(new UsuarioLocal(u, local)));
            when(bandaRepository.findByMiembrosId(u.getId()))
                    .thenReturn(u == ana || u == bruno ? List.of(banda) : List.of());
        }
    }

    @Test
    void quienPrestoPuedeGestionar() {
        assertThat(permisos.prestamosVisibles(bruno.getId(), List.of(prestamo)))
                .singleElement().satisfies(p -> assertThat(p.isPuedeGestionar()).isTrue());
    }

    @Test
    void otroMiembroDeLaBandaDuenaLoVeYPuedeGestionarlo() {
        assertThat(permisos.prestamosVisibles(ana.getId(), List.of(prestamo)))
                .singleElement().satisfies(p -> assertThat(p.isPuedeGestionar()).isTrue());
    }

    @Test
    void quienLoRecibioLoVePeroNoPuedeGestionarlo() {
        assertThat(permisos.prestamosVisibles(carla.getId(), List.of(prestamo)))
                .singleElement().satisfies(p -> assertThat(p.isPuedeGestionar()).isFalse());
    }

    @Test
    void quienNoParticipaNoLoVe() {
        assertThat(permisos.prestamosVisibles(ajena.getId(), List.of(prestamo))).isEmpty();
    }

    @Test
    void elPrestamoIndividualTambienSeMarca() {
        assertThat(permisos.marcarGestionable(ana.getId(), prestamo).isPuedeGestionar()).isTrue();
        assertThat(permisos.marcarGestionable(carla.getId(), prestamo).isPuedeGestionar()).isFalse();
    }

    private static Usuario usuario(Long id) {
        Usuario u = new Usuario("U" + id, "Test", "u" + id + "@test.com", "x");
        u.setId(id);
        return u;
    }
}
