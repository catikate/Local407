import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import Invitaciones from './Invitaciones';
import { AuthContext } from '../context/AuthContext';
import api from '../services/api';

// Se simula solo HTTP, para comprobar también las peticiones del servicio
const yo = { id: 7, nombre: 'Test' };
const pendiente = {
  id: 3,
  estado: 'PENDIENTE',
  de: { nombre: 'Ana', apellido: 'Admin' },
  local: { id: 10, nombre: 'Sala Uno' },
};

const renderInvitaciones = () =>
  render(
    <AuthContext.Provider value={{ user: yo, isAuthenticated: true, loading: false }}>
      <MemoryRouter>
        <Invitaciones />
      </MemoryRouter>
    </AuthContext.Provider>
  );

describe('Invitaciones', () => {
  let get;
  let put;

  beforeEach(() => {
    vi.spyOn(console, 'error').mockImplementation(() => {});
    get = vi.spyOn(api, 'get').mockResolvedValue({ data: [pendiente] });
    put = vi.spyOn(api, 'put').mockResolvedValue({ data: {} });
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it.each([
    ['Aceptar', 'ACEPTADA'],
    ['Rechazar', 'RECHAZADA'],
  ])('%s envía el estado %s con PUT', async (boton, estado) => {
    const user = userEvent.setup();
    renderInvitaciones();

    const accion = await screen.findByRole('button', { name: boton });
    get.mockResolvedValue({ data: [{ ...pendiente, estado }] });
    await user.click(accion);

    expect(get).toHaveBeenCalledWith('/invitaciones/recibidas/7');
    expect(put).toHaveBeenCalledWith('/invitaciones/3', { estado });
    expect(await screen.findByText('No tienes invitaciones pendientes')).toBeInTheDocument();
  });

  it('muestra el motivo cuando la invitación ya no es válida', async () => {
    const user = userEvent.setup();
    put.mockRejectedValue({
      response: { status: 409, data: { error: 'La invitación ya no es válida' } },
    });
    renderInvitaciones();

    await user.click(await screen.findByRole('button', { name: 'Aceptar' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('La invitación ya no es válida');
    expect(screen.queryByText(/Ya eres miembro/)).not.toBeInTheDocument();
  });
});
