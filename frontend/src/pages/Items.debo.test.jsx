import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Routes, Route } from 'react-router-dom';
import Items from './Items';
import { AuthContext } from '../context/AuthContext';
import itemService from '../services/itemService';
import prestamoService from '../services/prestamoService';

vi.mock('../services/itemService');
vi.mock('../services/localService');
vi.mock('../services/bandaService');
vi.mock('../services/usuarioService');
vi.mock('../services/prestamoService');

const bruno = { id: 2, nombre: 'Bruno', apellido: 'Martínez', email: 'bruno@test.com' };
const carla = { id: 3, nombre: 'Carla', apellido: 'López' };
const local = { id: 1, nombre: 'Local 407' };

const batería = { id: 5, descripcion: 'Batería Pearl', cantidad: 1, prestado: false, localOriginal: local, localActual: local };

// Carla lent her bass to Bruno
const prestamoDelBajo = (overrides) => ({
  id: 1,
  item: { id: 7, descripcion: 'Bajo Fender Precision' },
  prestadoPor: carla,
  prestadoAUsuario: bruno,
  fechaDevolucionEsperada: '2026-12-25T10:00:00',
  estado: 'ACTIVO',
  ...overrides,
});

const renderItems = () =>
  render(
    <AuthContext.Provider value={{ user: bruno, isAuthenticated: true, loading: false }}>
      <MemoryRouter initialEntries={['/items']}>
        <Routes>
          <Route path="/items" element={<Items />} />
          <Route path="/prestamos" element={<div>Página de préstamos</div>} />
        </Routes>
      </MemoryRouter>
    </AuthContext.Provider>
  );

describe('Items: Debo devolver', () => {
  beforeEach(() => {
    vi.resetAllMocks();
    itemService.getByUsuario.mockResolvedValue([batería]);
  });

  it('cuenta y muestra lo que me han prestado, con a quién devolverlo y cuándo', async () => {
    prestamoService.getAll.mockResolvedValue([prestamoDelBajo()]);
    const user = userEvent.setup();
    renderItems();

    await user.click(await screen.findByRole('button', { name: 'Debo devolver (1)' }));

    expect(screen.getByText('Bajo Fender Precision')).toBeInTheDocument();
    expect(screen.getByText('Prestado a ti')).toBeInTheDocument();
    expect(screen.getByText('Carla López')).toBeInTheDocument();
    expect(screen.getByText('25 dic 2026')).toBeInTheDocument();
    // Mi equipamiento propio no se mezcla con lo prestado
    expect(screen.queryByText('Batería Pearl')).not.toBeInTheDocument();
  });

  it('marca como vencido lo que ya debería haber devuelto', async () => {
    prestamoService.getAll.mockResolvedValue([prestamoDelBajo({ estado: 'VENCIDO' })]);
    const user = userEvent.setup();
    renderItems();

    await user.click(await screen.findByRole('button', { name: 'Debo devolver (1)' }));

    expect(screen.getByText('Vencido')).toBeInTheDocument();
  });

  it('no cuenta lo ya devuelto ni lo que presto yo, y lo explica en el estado vacío', async () => {
    prestamoService.getAll.mockResolvedValue([
      prestamoDelBajo({ estado: 'DEVUELTO' }),
      prestamoDelBajo({ id: 2, prestadoPor: bruno, prestadoAUsuario: carla }),
    ]);
    const user = userEvent.setup();
    renderItems();

    await user.click(await screen.findByRole('button', { name: 'Debo devolver (0)' }));

    expect(screen.getByText('No tienes nada pendiente de devolver')).toBeInTheDocument();
  });

  it('si no se pueden cargar los préstamos, el equipamiento propio se ve igual', async () => {
    prestamoService.getAll.mockRejectedValue(new Error('network'));
    renderItems();

    expect(await screen.findByText('Batería Pearl')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Debo devolver (0)' })).toBeInTheDocument();
  });

  it('Ver préstamo lleva a la página de préstamos', async () => {
    prestamoService.getAll.mockResolvedValue([prestamoDelBajo()]);
    const user = userEvent.setup();
    renderItems();

    await user.click(await screen.findByRole('button', { name: 'Debo devolver (1)' }));
    await user.click(screen.getByRole('button', { name: 'Ver préstamo' }));

    expect(await screen.findByText('Página de préstamos')).toBeInTheDocument();
  });
});
