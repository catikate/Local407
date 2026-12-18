import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import Prestamos from './Prestamos';
import { AuthContext } from '../context/AuthContext';
import prestamoService from '../services/prestamoService';

vi.mock('../services/prestamoService');
vi.mock('../components/prestamos/PrestamoForm', () => ({ default: () => null }));

const bruno = { id: 2, nombre: 'Bruno', apellido: 'Martínez', email: 'bruno@test.com' };
const carla = { id: 3, nombre: 'Carla', apellido: 'López', email: 'carla@test.com' };
const ana = { id: 1, nombre: 'Ana', apellido: 'García', email: 'ana@test.com' };

// Carla lent her bass to Bruno
const prestamoDelBajo = (overrides) => ({
  id: 1,
  item: { id: 7, descripcion: 'Bajo Fender Precision' },
  prestadoPor: carla,
  prestadoAUsuario: bruno,
  localOrigen: { nombre: 'Local 407' },
  localDestino: { nombre: 'Local 407' },
  fechaPrestamo: '2026-12-18T10:00:00',
  fechaDevolucionEsperada: '2026-12-25T10:00:00',
  estado: 'ACTIVO',
  puedeGestionar: false, // the server sets it to true for the lender and the item's managers
  ...overrides,
});

const renderPrestamos = (user) =>
  render(
    <AuthContext.Provider value={{ user, isAuthenticated: true, loading: false }}>
      <MemoryRouter>
        <Prestamos />
      </MemoryRouter>
    </AuthContext.Provider>
  );

// Table and card layouts are both in the DOM; CSS decides which one is shown
const avisarButtons = () => screen.queryAllByRole('button', { name: /ya lo he devuelto/i });
const devolverButtons = () => screen.queryAllByRole('button', { name: /^devolver$/i });

describe('Prestamos: avisar de la devolución', () => {
  beforeEach(() => {
    vi.resetAllMocks();
  });

  it('quien tiene el item ve "Ya lo he devuelto" y no puede cerrar el préstamo', async () => {
    prestamoService.getAll.mockResolvedValue([prestamoDelBajo()]);
    renderPrestamos(bruno);

    await screen.findAllByText('Bajo Fender Precision');
    expect(avisarButtons().length).toBeGreaterThan(0);
    expect(devolverButtons()).toHaveLength(0);
  });

  it('quien lo presta ve Devolver y no el aviso', async () => {
    prestamoService.getAll.mockResolvedValue([prestamoDelBajo({ puedeGestionar: true })]);
    renderPrestamos(carla);

    await screen.findAllByText('Bajo Fender Precision');
    expect(devolverButtons().length).toBeGreaterThan(0);
    expect(avisarButtons()).toHaveLength(0);
  });

  it('al pulsarlo avisa sin cerrar el préstamo y no se puede repetir', async () => {
    prestamoService.getAll.mockResolvedValue([prestamoDelBajo()]);
    prestamoService.avisarDevolucion.mockResolvedValue();
    renderPrestamos(bruno);
    await screen.findAllByText('Bajo Fender Precision');

    await userEvent.click(avisarButtons()[0]);

    await waitFor(() => expect(prestamoService.avisarDevolucion).toHaveBeenCalledWith(1));
    expect(prestamoService.devolver).not.toHaveBeenCalled();
    expect(await screen.findByText(/se ha avisado a carla lópez/i)).toBeInTheDocument();
    expect(avisarButtons()).toHaveLength(0);
    screen.getAllByRole('button', { name: /aviso enviado/i }).forEach((b) => expect(b).toBeDisabled());
  });

  it('no ofrece el aviso si el préstamo ya está devuelto', async () => {
    prestamoService.getAll.mockResolvedValue([prestamoDelBajo({ estado: 'DEVUELTO' })]);
    renderPrestamos(bruno);

    await screen.findAllByText('Bajo Fender Precision');
    expect(avisarButtons()).toHaveLength(0);
  });

  it('un miembro de la banda receptora también puede avisar', async () => {
    const banda = { id: 9, nombre: 'Los Reverb', miembros: [ana, bruno] };
    prestamoService.getAll.mockResolvedValue([
      prestamoDelBajo({ prestadoAUsuario: null, prestadoABanda: banda }),
    ]);
    renderPrestamos(ana);

    await screen.findAllByText('Bajo Fender Precision');
    expect(avisarButtons().length).toBeGreaterThan(0);
  });

  it('si el servidor lo rechaza muestra el error y deja volver a intentarlo', async () => {
    prestamoService.getAll.mockResolvedValue([prestamoDelBajo()]);
    prestamoService.avisarDevolucion.mockRejectedValue({ response: { data: 'El préstamo ya fue devuelto' } });
    renderPrestamos(bruno);
    await screen.findAllByText('Bajo Fender Precision');

    await userEvent.click(avisarButtons()[0]);

    expect(await screen.findByText('El préstamo ya fue devuelto')).toBeInTheDocument();
    expect(avisarButtons().length).toBeGreaterThan(0);
  });
});
