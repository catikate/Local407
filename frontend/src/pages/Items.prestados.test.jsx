import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, within } from '@testing-library/react';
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

const ana = { id: 1, nombre: 'Ana', apellido: 'García', email: 'ana@test.com' };
const carla = { id: 3, nombre: 'Carla', apellido: 'López' };
const local = { id: 1, nombre: 'Local 407' };

// The amp never left its space, so the server says prestado: false even while it is lent
const amplificador = { id: 5, descripcion: 'Amplificador Marshall 100W', cantidad: 1, prestado: false, localOriginal: local, localActual: local };
const pedal = { id: 6, descripcion: 'Pedal de distorsión', cantidad: 2, prestado: false, localOriginal: local, localActual: local };

const prestamoDelAmplificador = (overrides) => ({
  id: 1,
  item: { id: 5, descripcion: 'Amplificador Marshall 100W' },
  prestadoPor: ana,
  prestadoAUsuario: carla,
  estado: 'ACTIVO',
  ...overrides,
});

const renderItems = () =>
  render(
    <AuthContext.Provider value={{ user: ana, isAuthenticated: true, loading: false }}>
      <MemoryRouter initialEntries={['/items']}>
        <Routes>
          <Route path="/items" element={<Items />} />
          <Route path="/prestamos" element={<div>Página de préstamos</div>} />
        </Routes>
      </MemoryRouter>
    </AuthContext.Provider>
  );

const cardDe = async (descripcion) => (await screen.findByText(descripcion)).closest('.space-y-3');

describe('Items: lo prestado dentro del mismo local', () => {
  beforeEach(() => {
    vi.resetAllMocks();
    itemService.getByUsuario.mockResolvedValue([amplificador, pedal]);
  });

  it('un item con préstamo sin devolver sale como prestado, a quién y con Devolver', async () => {
    prestamoService.getAll.mockResolvedValue([prestamoDelAmplificador()]);
    renderItems();

    const card = await cardDe('Amplificador Marshall 100W');
    expect(within(card).getByText('Prestado')).toBeInTheDocument();
    expect(within(card).getByText('Carla López')).toBeInTheDocument();
    expect(within(card).getByRole('button', { name: 'Devolver' })).toBeInTheDocument();
    expect(within(card).queryByRole('button', { name: 'Prestar' })).not.toBeInTheDocument();

    // El otro item sigue disponible y se puede prestar
    const otra = await cardDe('Pedal de distorsión');
    expect(within(otra).getByText('Disponible')).toBeInTheDocument();
    expect(within(otra).getByRole('button', { name: 'Prestar' })).toBeInTheDocument();
  });

  it('los contadores y filtros cuentan los préstamos sin devolver', async () => {
    prestamoService.getAll.mockResolvedValue([prestamoDelAmplificador({ estado: 'VENCIDO' })]);
    const user = userEvent.setup();
    renderItems();

    await user.click(await screen.findByRole('button', { name: 'Prestados (1)' }));
    expect(screen.getByText('Amplificador Marshall 100W')).toBeInTheDocument();
    expect(screen.queryByText('Pedal de distorsión')).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Disponibles (1)' }));
    expect(screen.queryByText('Amplificador Marshall 100W')).not.toBeInTheDocument();
    expect(screen.getByText('Pedal de distorsión')).toBeInTheDocument();
  });

  it('un préstamo ya devuelto deja el item disponible', async () => {
    prestamoService.getAll.mockResolvedValue([prestamoDelAmplificador({ estado: 'DEVUELTO' })]);
    renderItems();

    const card = await cardDe('Amplificador Marshall 100W');
    expect(within(card).getByText('Disponible')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Prestados (0)' })).toBeInTheDocument();
  });

  it('si el préstamo es a una banda muestra el nombre de la banda', async () => {
    prestamoService.getAll.mockResolvedValue([
      prestamoDelAmplificador({ prestadoAUsuario: null, prestadoABanda: { id: 9, nombre: 'Los Reverb' } }),
    ]);
    renderItems();

    const card = await cardDe('Amplificador Marshall 100W');
    expect(within(card).getByText('Los Reverb')).toBeInTheDocument();
  });

  it('si no se pueden cargar los préstamos, los items se ven como antes', async () => {
    prestamoService.getAll.mockRejectedValue(new Error('network'));
    renderItems();

    const card = await cardDe('Amplificador Marshall 100W');
    expect(within(card).getByText('Disponible')).toBeInTheDocument();
  });
});
