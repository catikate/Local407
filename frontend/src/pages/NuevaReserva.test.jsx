import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import NuevaReserva from './NuevaReserva';
import { AuthContext } from '../context/AuthContext';
import reservaService from '../services/reservaService';
import bandaService from '../services/bandaService';
import localService from '../services/localService';

vi.mock('../services/reservaService');
vi.mock('../services/bandaService');
vi.mock('../services/localService');

const yo = { id: 1, nombre: 'Test' };
const miLocal = { id: 10, nombre: 'Mi Sala', admin: yo, usuarioLocales: [] };
const localAjeno = { id: 12, nombre: 'Sala Ajena', admin: { id: 2 }, usuarioLocales: [] };

const renderNuevaReserva = () =>
  render(
    <AuthContext.Provider value={{ user: yo, isAuthenticated: true, loading: false }}>
      <MemoryRouter>
        <NuevaReserva />
      </MemoryRouter>
    </AuthContext.Provider>
  );

// Las etiquetas de Input no están asociadas a su campo: se busca por el atributo name
const campo = (container, name) => container.querySelector(`[name="${name}"]`);

const rellenar = async () => {
  const vista = renderNuevaReserva();
  await screen.findByRole('button', { name: 'Crear Reserva' });
  fireEvent.change(campo(vista.container, 'fecha'), { target: { value: '2030-05-20' } });
  fireEvent.change(campo(vista.container, 'horaInicio'), { target: { value: '10:00' } });
  fireEvent.change(campo(vista.container, 'horaFin'), { target: { value: '12:30' } });
  return vista;
};

describe('NuevaReserva', () => {
  beforeEach(() => {
    vi.resetAllMocks();
    vi.spyOn(console, 'error').mockImplementation(() => {});
    bandaService.getAll.mockResolvedValue({ data: [{ id: 5, nombre: 'Mi Banda', miembros: [yo] }] });
    localService.getAll.mockResolvedValue({ data: [localAjeno, miLocal] });
  });

  it('solo ofrece los locales de los que se es miembro', async () => {
    renderNuevaReserva();

    expect(await screen.findByRole('option', { name: 'Mi Sala' })).toBeInTheDocument();
    expect(screen.queryByRole('option', { name: 'Sala Ajena' })).not.toBeInTheDocument();
  });

  it('envía local y banda como objetos y la hora tal como se escribió', async () => {
    const user = userEvent.setup();
    reservaService.create.mockResolvedValue({});
    await rellenar();

    await user.click(screen.getByRole('button', { name: 'Crear Reserva' }));

    await waitFor(() => expect(reservaService.create).toHaveBeenCalled());
    expect(reservaService.create).toHaveBeenCalledWith({
      banda: { id: 5 },
      local: { id: 10 },
      fechaInicio: '2030-05-20T10:00:00',
      fechaFin: '2030-05-20T12:30:00',
      tipoEvento: 'ENSAYO',
      esReservaDiaCompleto: false,
      notas: null,
    });
  });

  it('muestra el motivo cuando el backend rechaza la reserva', async () => {
    const user = userEvent.setup();
    reservaService.create.mockRejectedValue({
      response: { status: 400, data: { error: 'Ya existe una reserva en ese horario en el local' } },
    });
    await rellenar();

    await user.click(screen.getByRole('button', { name: 'Crear Reserva' }));

    expect(await screen.findByText('Ya existe una reserva en ese horario en el local')).toBeInTheDocument();
  });
});
