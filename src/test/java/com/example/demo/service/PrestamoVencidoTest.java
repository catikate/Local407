package com.example.demo.service;

import com.example.demo.model.*;
import com.example.demo.repository.ItemRepository;
import com.example.demo.repository.PrestamoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Préstamos vencidos: se marcan una vez, se avisa a quien gestiona el item y se pueden devolver. */
@ExtendWith(MockitoExtension.class)
class PrestamoVencidoTest {

    @Mock
    private PrestamoRepository prestamoRepository;

    @Mock
    private ItemRepository itemRepository;

    @Mock
    private NotificacionService notificationService;

    @Mock
    private PermisosService permisos;

    @InjectMocks
    private PrestamoService prestamoService;

    private Usuario duenio;
    private Usuario receptor;
    private Item item;
    private Prestamo prestamo;

    @BeforeEach
    void setUp() {
        duenio = usuario(1L, "Ana");
        receptor = usuario(2L, "Beto");
        item = new Item(duenio, "Amplificador", 1, null);
        item.setId(10L);
        prestamo = new Prestamo(item, duenio, LocalDateTime.now().minusDays(2));
        prestamo.setId(100L);
        prestamo.setPrestadoAUsuario(receptor);
    }

    @Test
    void marcaComoVencidoYAvisaAQuienGestionaElItem() {
        when(prestamoRepository.findVencidos(eq(EstadoPrestamo.ACTIVO), any())).thenReturn(List.of(prestamo));
        when(permisos.gestoresDeItem(item)).thenReturn(List.of(duenio));

        List<Prestamo> marcados = prestamoService.procesarPrestamosVencidos();

        assertThat(marcados).containsExactly(prestamo);
        assertThat(prestamo.getEstado()).isEqualTo(EstadoPrestamo.VENCIDO);
        assertThat(prestamo.isVencido()).isTrue();
        verify(prestamoRepository).save(prestamo);
        verify(notificationService).notificarItemVencido(prestamo, duenio);
    }

    @Test
    void avisaATodosLosMiembrosDeLaBandaDuenia() {
        Usuario otro = usuario(3L, "Caro");
        when(prestamoRepository.findVencidos(eq(EstadoPrestamo.ACTIVO), any())).thenReturn(List.of(prestamo));
        when(permisos.gestoresDeItem(item)).thenReturn(List.of(duenio, otro));

        prestamoService.procesarPrestamosVencidos();

        verify(notificationService).notificarItemVencido(prestamo, duenio);
        verify(notificationService).notificarItemVencido(prestamo, otro);
    }

    @Test
    void sinPrestamosVencidosNoAvisaANadie() {
        when(prestamoRepository.findVencidos(eq(EstadoPrestamo.ACTIVO), any())).thenReturn(List.of());

        assertThat(prestamoService.procesarPrestamosVencidos()).isEmpty();

        verifyNoInteractions(notificationService);
    }

    @Test
    void soloBuscaPrestamosActivosParaNoAvisarDosVeces() {
        when(prestamoRepository.findVencidos(eq(EstadoPrestamo.ACTIVO), any())).thenReturn(List.of());

        prestamoService.procesarPrestamosVencidos();

        verify(prestamoRepository, never()).findVencidos(eq(EstadoPrestamo.VENCIDO), any());
    }

    @Test
    void unPrestamoVencidoSePuedeDevolver() {
        prestamo.setEstado(EstadoPrestamo.VENCIDO);
        when(prestamoRepository.findById(100L)).thenReturn(Optional.of(prestamo));
        when(prestamoRepository.save(prestamo)).thenReturn(prestamo);

        Prestamo devuelto = prestamoService.devolverPrestamo(100L);

        assertThat(devuelto.getEstado()).isEqualTo(EstadoPrestamo.DEVUELTO);
        assertThat(devuelto.getFechaDevolucionReal()).isNotNull();
    }

    @Test
    void unPrestamoDevueltoNoSeDevuelveOtraVez() {
        prestamo.setEstado(EstadoPrestamo.DEVUELTO);
        when(prestamoRepository.findById(100L)).thenReturn(Optional.of(prestamo));

        assertThatThrownBy(() -> prestamoService.devolverPrestamo(100L))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void unItemConUnPrestamoVencidoNoSePuedePrestarOtraVez() {
        prestamo.setEstado(EstadoPrestamo.VENCIDO);
        when(itemRepository.findById(10L)).thenReturn(Optional.of(item));
        when(prestamoRepository.findByItemId(10L)).thenReturn(List.of(prestamo));

        Prestamo nuevo = new Prestamo(item, duenio, LocalDateTime.now().plusDays(3));
        nuevo.setPrestadoAUsuario(receptor);

        assertThatThrownBy(() -> prestamoService.crearPrestamo(nuevo))
                .isInstanceOf(IllegalStateException.class);
        verify(prestamoRepository, never()).save(any());
    }

    private static Usuario usuario(Long id, String nombre) {
        Usuario u = new Usuario(nombre, "Test", nombre.toLowerCase() + "@test.com", "x");
        u.setId(id);
        return u;
    }
}
