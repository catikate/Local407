import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import Prestamos from './Prestamos';
import { AuthContext } from '../context/AuthContext';
import prestamoService from '../services/prestamoService';

vi.mock('../services/prestamoService');
vi.mock('../components/prestamos/PrestamoForm', () => ({ default: () => null }));

// Ana did not lend the microphone, but her band owns it, so the server marks it as hers to manage
const ana = { id: 1, nombre: 'Ana', apellido: 'García', email: 'ana@test.com' };
const bruno = { id: 2, nombre: 'Bruno', apellido: 'Martínez' };
const carla = { id: 3, nombre: 'Carla', apellido: 'López' };

const prestamo = (overrides) => ({
  id: 1,
  item: { id: 5, descripcion: 'Micrófono Shure SM58' },
  prestadoPor: bruno,
  prestadoAUsuario: carla,
  localOrigen: { nombre: 'Local 407' },
  localDestino: { nombre: 'Local 407' },
  fechaPrestamo: '2026-12-10T10:00:00',
  fechaDevolucionEsperada: '2026-12-15T10:00:00',
  estado: 'VENCIDO',
  puedeGestionar: false,
  ...overrides,
});

const renderPrestamos = (user = ana) =>
  render(
    <AuthContext.Provider value={{ user, isAuthenticated: true, loading: false }}>
      <MemoryRouter>
        <Prestamos />
      </MemoryRouter>
    </AuthContext.Provider>
  );

// The page renders both the table and the card layout; CSS decides which one is shown
const devolverButtons = () => screen.queryAllByRole('button', { name: /devolver/i });

describe('Prestamos', () => {
  beforeEach(() => {
    vi.resetAllMocks();
  });

  it('muestra a quien gestiona el item un préstamo que no prestó él, con Devolver', async () => {
    prestamoService.getAll.mockResolvedValue([prestamo({ puedeGestionar: true })]);
    renderPrestamos();

    expect((await screen.findAllByText('Micrófono Shure SM58')).length).toBeGreaterThan(0);
    expect(devolverButtons().length).toBeGreaterThan(0);
  });

  it('quien recibió el préstamo lo ve pero no puede devolverlo ni borrarlo', async () => {
    prestamoService.getAll.mockResolvedValue([prestamo({ puedeGestionar: false })]);
    renderPrestamos({ ...carla, email: 'carla@test.com' });

    expect((await screen.findAllByText('Micrófono Shure SM58')).length).toBeGreaterThan(0);
    expect(devolverButtons()).toHaveLength(0);
    expect(screen.queryAllByRole('button', { name: /eliminar/i })).toHaveLength(0);
  });

  it('un préstamo ya devuelto no ofrece Devolver', async () => {
    prestamoService.getAll.mockResolvedValue([prestamo({ estado: 'DEVUELTO', puedeGestionar: true })]);
    renderPrestamos();

    await screen.findAllByText('Micrófono Shure SM58');
    expect(devolverButtons()).toHaveLength(0);
  });

  it('devuelve el préstamo vencido con el id correcto', async () => {
    const user = userEvent.setup();
    prestamoService.getAll.mockResolvedValue([prestamo({ id: 42, puedeGestionar: true })]);
    prestamoService.devolver.mockResolvedValue({});
    renderPrestamos();

    await screen.findAllByText('Micrófono Shure SM58');
    // Both layouts are in the DOM; either button does the same thing
    await user.click(devolverButtons()[0]);

    expect(prestamoService.devolver).toHaveBeenCalledWith(42);
  });
});
