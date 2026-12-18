import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import Prestamos from './Prestamos';
import { AuthContext } from '../context/AuthContext';
import prestamoService from '../services/prestamoService';

vi.mock('../services/prestamoService');
vi.mock('../components/prestamos/PrestamoForm', () => ({ default: () => null }));

const bruno = { id: 2, nombre: 'Bruno', apellido: 'Martínez', email: 'bruno@test.com' };
const carla = { id: 3, nombre: 'Carla', apellido: 'López', email: 'carla@test.com' };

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
  puedeGestionar: false,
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

describe('Prestamos: quién presta', () => {
  beforeEach(() => {
    vi.resetAllMocks();
  });

  it('quien recibe el item ve el nombre de quien se lo prestó', async () => {
    prestamoService.getAll.mockResolvedValue([prestamoDelBajo()]);
    renderPrestamos(bruno);

    expect((await screen.findAllByText('Bajo Fender Precision')).length).toBeGreaterThan(0);
    // Table and card layouts are both in the DOM; CSS decides which one is shown
    expect(screen.getAllByText('Carla López').length).toBeGreaterThan(0);
    expect(screen.getAllByText('Prestado por').length).toBeGreaterThan(0);
  });

  it('quien presta el item también ve su nombre como prestador', async () => {
    prestamoService.getAll.mockResolvedValue([prestamoDelBajo({ puedeGestionar: true })]);
    renderPrestamos(carla);

    expect((await screen.findAllByText('Bajo Fender Precision')).length).toBeGreaterThan(0);
    expect(screen.getAllByText('Carla López').length).toBeGreaterThan(0);
    expect(screen.getAllByText('Bruno Martínez').length).toBeGreaterThan(0);
  });

  it('si falta el prestador muestra N/A en lugar de romper', async () => {
    prestamoService.getAll.mockResolvedValue([prestamoDelBajo({ prestadoPor: { id: 3 } })]);
    renderPrestamos({ ...carla });

    expect((await screen.findAllByText('Bajo Fender Precision')).length).toBeGreaterThan(0);
    expect(screen.getAllByText('N/A').length).toBeGreaterThan(0);
  });
});
