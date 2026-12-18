import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import Prestamos from './Prestamos';
import { AuthContext } from '../context/AuthContext';
import prestamoService from '../services/prestamoService';

vi.mock('../services/prestamoService');
vi.mock('../components/prestamos/PrestamoForm', () => ({ default: () => null }));

const ana = { id: 1, nombre: 'Ana', apellido: 'García', email: 'ana@test.com' };
const carla = { id: 3, nombre: 'Carla', apellido: 'López' };

const prestamo = (overrides) => ({
  id: 1,
  item: { id: 7, descripcion: 'Amplificador Marshall 100W' },
  prestadoPor: ana,
  prestadoAUsuario: carla,
  localOrigen: { nombre: 'Local 407' },
  localDestino: { nombre: 'Local 407' },
  fechaPrestamo: '2026-12-18T10:00:00',
  fechaDevolucionEsperada: '2026-12-25T10:00:00',
  estado: 'ACTIVO',
  puedeGestionar: true,
  ...overrides,
});

const renderPrestamos = () =>
  render(
    <AuthContext.Provider value={{ user: ana, isAuthenticated: true, loading: false }}>
      <MemoryRouter>
        <Prestamos />
      </MemoryRouter>
    </AuthContext.Provider>
  );

describe('Prestamos: origen y destino', () => {
  beforeEach(() => {
    vi.resetAllMocks();
  });

  it('si el item no sale de su local muestra el nombre una sola vez, sin flecha', async () => {
    prestamoService.getAll.mockResolvedValue([prestamo()]);
    const { container } = renderPrestamos();

    await screen.findAllByText('Amplificador Marshall 100W');
    // Una vez en la tabla y otra en la tarjeta; el CSS decide cuál se ve
    expect(screen.getAllByText('Local 407')).toHaveLength(2);
    expect(container.querySelector('svg.lucide-arrow-right')).toBeNull();
  });

  it('si el item cambia de local muestra los dos nombres con una flecha', async () => {
    prestamoService.getAll.mockResolvedValue([
      prestamo({ localDestino: { nombre: 'Sala B' } }),
    ]);
    const { container } = renderPrestamos();

    await screen.findAllByText('Amplificador Marshall 100W');
    expect(screen.getAllByText('Local 407')).toHaveLength(2);
    expect(screen.getAllByText('Sala B')).toHaveLength(2);
    expect(container.querySelectorAll('svg.lucide-arrow-right').length).toBeGreaterThan(0);
  });
});
