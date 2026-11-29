import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import Locales from './Locales';
import { AuthContext } from '../context/AuthContext';
import localService from '../services/localService';
import bandaService from '../services/bandaService';
import usuarioService from '../services/usuarioService';
import invitacionService from '../services/invitacionService';

vi.mock('../services/localService');
vi.mock('../services/bandaService');
vi.mock('../services/usuarioService');
vi.mock('../services/invitacionService');

const yo = { id: 1, nombre: 'Ana', apellido: 'Admin', email: 'ana@example.com' };
const bea = { id: 2, nombre: 'Bea', apellido: 'Miembro', email: 'bea@example.com' };
const carla = { id: 3, nombre: 'Carla', apellido: 'Nueva', email: 'carla@example.com' };
const dani = { id: 4, nombre: 'Dani', apellido: 'Invitado', email: 'dani@example.com' };

const miembros = (...usuarios) => usuarios.map((usuario) => ({ usuario }));
const localPropio = { id: 10, nombre: 'Sala Propia', color: '#123456', admin: yo, usuarioLocales: miembros(yo, bea) };
const localCompartido = { id: 11, nombre: 'Sala Compartida', admin: bea, usuarioLocales: miembros(bea, yo) };
const localAjeno = { id: 12, nombre: 'Sala Ajena', admin: bea, usuarioLocales: miembros(bea) };

const rechazo = (error) => ({ response: { status: 409, data: { error } } });

const renderLocales = () =>
  render(
    <AuthContext.Provider value={{ user: yo, isAuthenticated: true, loading: false }}>
      <MemoryRouter>
        <Locales />
      </MemoryRouter>
    </AuthContext.Provider>
  );

const tarjeta = async (nombre) => within(await screen.findByRole('listitem', { name: nombre }));

const abrirMiembros = async (user, nombre) => {
  await user.click((await tarjeta(nombre)).getByRole('button', { name: 'Miembros' }));
  return within(screen.getByRole('dialog', { name: nombre }));
};

describe('Locales', () => {
  beforeEach(() => {
    vi.resetAllMocks();
    vi.spyOn(window, 'confirm').mockReturnValue(true);
    vi.spyOn(console, 'error').mockImplementation(() => {});
    localService.getAll.mockResolvedValue({ data: [localPropio, localCompartido, localAjeno] });
    bandaService.getAll.mockResolvedValue({ data: [] });
    usuarioService.getAll.mockResolvedValue({ data: [yo, bea, carla, dani] });
    invitacionService.getByLocal.mockResolvedValue([{ id: 5, estado: 'PENDIENTE', a: dani }]);
  });

  it('muestra solo los locales propios y ofrece acciones según el rol', async () => {
    renderLocales();

    const propio = await tarjeta('Sala Propia');
    expect(propio.getByRole('button', { name: 'Editar' })).toBeInTheDocument();
    expect(propio.getByRole('button', { name: 'Eliminar' })).toBeInTheDocument();
    expect(propio.queryByRole('button', { name: 'Salir del local' })).not.toBeInTheDocument();

    const compartido = await tarjeta('Sala Compartida');
    expect(compartido.getByRole('button', { name: 'Salir del local' })).toBeInTheDocument();
    expect(compartido.queryByRole('button', { name: 'Editar' })).not.toBeInTheDocument();
    expect(compartido.queryByRole('button', { name: 'Eliminar' })).not.toBeInTheDocument();

    expect(screen.queryByText('Sala Ajena')).not.toBeInTheDocument();
  });

  it('quien no es admin no puede invitar, quitar ni traspasar', async () => {
    const user = userEvent.setup();
    renderLocales();

    const dialogo = await abrirMiembros(user, 'Sala Compartida');

    expect(dialogo.queryByRole('button', { name: 'Hacer admin' })).not.toBeInTheDocument();
    expect(dialogo.queryByRole('button', { name: 'Quitar' })).not.toBeInTheDocument();
    expect(dialogo.queryByRole('button', { name: 'Enviar invitación' })).not.toBeInTheDocument();
    expect(invitacionService.getByLocal).not.toHaveBeenCalled();
  });

  it('el admin invita a quien no es miembro ni tiene una invitación pendiente', async () => {
    const user = userEvent.setup();
    invitacionService.create.mockResolvedValue({});
    renderLocales();

    const dialogo = await abrirMiembros(user, 'Sala Propia');
    await dialogo.findByRole('option', { name: /Carla Nueva/ });
    const opciones = dialogo.getAllByRole('option').map((o) => o.textContent);
    expect(opciones).toEqual(['Selecciona una persona', 'Carla Nueva (carla@example.com)']);

    await user.selectOptions(dialogo.getByRole('combobox', { name: 'Persona a invitar' }), '3');
    await user.click(dialogo.getByRole('button', { name: 'Enviar invitación' }));

    expect(invitacionService.create).toHaveBeenCalledWith(10, 3);
    expect(await dialogo.findByText('Invitación enviada')).toBeInTheDocument();
  });

  it('el admin traspasa su función y deja de ver las acciones de admin', async () => {
    const user = userEvent.setup();
    localService.traspasarAdmin.mockImplementation(async () => {
      localService.getAll.mockResolvedValue({ data: [{ ...localPropio, admin: bea }] });
    });
    renderLocales();

    const dialogo = await abrirMiembros(user, 'Sala Propia');
    await user.click(dialogo.getByRole('button', { name: 'Hacer admin' }));

    expect(localService.traspasarAdmin).toHaveBeenCalledWith(10, 2);
    expect(await dialogo.findByText('Bea Miembro es ahora admin del local')).toBeInTheDocument();
    expect(dialogo.queryByRole('button', { name: 'Hacer admin' })).not.toBeInTheDocument();
    expect(dialogo.queryByRole('button', { name: 'Enviar invitación' })).not.toBeInTheDocument();
  });

  it('muestra el motivo cuando no se puede eliminar un local', async () => {
    const user = userEvent.setup();
    localService.delete.mockRejectedValue(rechazo('El local tiene equipo de otras personas'));
    renderLocales();

    await user.click((await tarjeta('Sala Propia')).getByRole('button', { name: 'Eliminar' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('El local tiene equipo de otras personas');
  });

  it('salir del local usa el id propio', async () => {
    const user = userEvent.setup();
    localService.removeUsuario.mockResolvedValue({});
    renderLocales();

    await user.click((await tarjeta('Sala Compartida')).getByRole('button', { name: 'Salir del local' }));

    expect(localService.removeUsuario).toHaveBeenCalledWith(11, 1);
  });

  it('al renombrar conserva el color', async () => {
    const user = userEvent.setup();
    localService.update.mockResolvedValue({});
    renderLocales();

    await user.click((await tarjeta('Sala Propia')).getByRole('button', { name: 'Editar' }));
    const dialogo = within(screen.getByRole('dialog', { name: 'Editar local' }));
    await user.clear(dialogo.getByRole('textbox', { name: 'Nombre' }));
    await user.type(dialogo.getByRole('textbox', { name: 'Nombre' }), 'Sala Nueva');
    await user.click(dialogo.getByRole('button', { name: 'Guardar' }));

    expect(localService.update).toHaveBeenCalledWith(10, { nombre: 'Sala Nueva', color: '#123456' });
  });
});
