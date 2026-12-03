import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import Bandas from './Bandas';
import { AuthContext } from '../context/AuthContext';
import bandaService from '../services/bandaService';
import localService from '../services/localService';

vi.mock('../services/bandaService');
vi.mock('../services/localService');

const yo = { id: 1, nombre: 'Ana', apellido: 'Uno' };
const bea = { id: 2, nombre: 'Bea', apellido: 'Dos' };
const carla = { id: 3, nombre: 'Carla', apellido: 'Tres' };

const miembros = (...usuarios) => usuarios.map((usuario) => ({ usuario }));
const salaDeBea = { id: 10, nombre: 'Sala de Bea', admin: bea, usuarioLocales: miembros(bea, yo, carla) };
const miSala = { id: 11, nombre: 'Mi Sala', admin: yo, usuarioLocales: miembros(yo, bea) };
const salaAjena = { id: 12, nombre: 'Sala Ajena', admin: carla, usuarioLocales: miembros(carla) };

const miBanda = { id: 1, nombre: 'Mi Banda', color: '#abcdef', local: salaDeBea, miembros: [yo, bea] };
const otraBanda = { id: 2, nombre: 'Otra Banda', local: salaDeBea, miembros: [bea] };
const bandaEnMiSala = { id: 3, nombre: 'Banda en mi sala', local: miSala, miembros: [bea] };
const bandaAjena = { id: 4, nombre: 'Banda Ajena', local: salaAjena, miembros: [carla] };

const renderBandas = () =>
  render(
    <AuthContext.Provider value={{ user: yo, isAuthenticated: true, loading: false }}>
      <MemoryRouter>
        <Bandas />
      </MemoryRouter>
    </AuthContext.Provider>
  );

const tarjeta = async (nombre) => within(await screen.findByRole('listitem', { name: nombre }));

describe('Bandas', () => {
  beforeEach(() => {
    vi.resetAllMocks();
    vi.spyOn(window, 'confirm').mockReturnValue(true);
    vi.spyOn(console, 'error').mockImplementation(() => {});
    localService.getAll.mockResolvedValue({ data: [salaDeBea, miSala, salaAjena] });
    bandaService.getAll.mockResolvedValue({ data: [miBanda, otraBanda, bandaEnMiSala, bandaAjena] });
  });

  it('ofrece acciones según se sea miembro de la banda o admin de su local', async () => {
    renderBandas();

    const propia = await tarjeta('Mi Banda');
    expect(propia.getByRole('button', { name: 'Editar' })).toBeInTheDocument();
    expect(propia.getByRole('button', { name: 'Salir de la banda' })).toBeInTheDocument();

    const otra = await tarjeta('Otra Banda');
    expect(otra.queryByRole('button', { name: 'Editar' })).not.toBeInTheDocument();
    expect(otra.queryByRole('button', { name: 'Eliminar' })).not.toBeInTheDocument();
    expect(otra.queryByRole('button', { name: 'Salir de la banda' })).not.toBeInTheDocument();

    const comoAdmin = await tarjeta('Banda en mi sala');
    expect(comoAdmin.getByRole('button', { name: 'Editar' })).toBeInTheDocument();
    expect(comoAdmin.queryByRole('button', { name: 'Salir de la banda' })).not.toBeInTheDocument();

    expect(screen.queryByText('Banda Ajena')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Unirme/ })).not.toBeInTheDocument();
  });

  it('solo ofrece añadir miembros del local de la banda', async () => {
    const user = userEvent.setup();
    bandaService.addMiembro.mockResolvedValue({});
    renderBandas();

    await user.click((await tarjeta('Mi Banda')).getByRole('button', { name: 'Miembros' }));
    const dialogo = within(screen.getByRole('dialog', { name: 'Miembros de Mi Banda' }));
    const opciones = dialogo.getAllByRole('option').map((o) => o.textContent);
    expect(opciones).toEqual(['Selecciona un miembro', 'Carla Tres']);

    await user.selectOptions(dialogo.getByRole('combobox', { name: 'Miembro del local' }), '3');
    await user.click(dialogo.getByRole('button', { name: 'Añadir' }));

    expect(bandaService.addMiembro).toHaveBeenCalledWith(1, 3);
  });

  it('quien no gestiona la banda solo puede ver sus miembros', async () => {
    const user = userEvent.setup();
    renderBandas();

    await user.click((await tarjeta('Otra Banda')).getByRole('button', { name: 'Miembros' }));
    const dialogo = within(screen.getByRole('dialog', { name: 'Miembros de Otra Banda' }));

    expect(dialogo.getByText('Bea Dos')).toBeInTheDocument();
    expect(dialogo.queryByRole('button', { name: 'Quitar' })).not.toBeInTheDocument();
    expect(dialogo.queryByRole('button', { name: 'Añadir' })).not.toBeInTheDocument();
  });

  it('crea la banda sin llamadas posteriores y solo en un local propio', async () => {
    const user = userEvent.setup();
    bandaService.create.mockResolvedValue({ data: { id: 9 } });
    renderBandas();
    await tarjeta('Mi Banda');

    await user.click(screen.getByRole('button', { name: 'Nueva banda' }));
    const dialogo = within(screen.getByRole('dialog', { name: 'Nueva banda' }));
    expect(dialogo.queryByRole('option', { name: 'Sala Ajena' })).not.toBeInTheDocument();
    await user.type(dialogo.getByRole('textbox', { name: 'Nombre' }), 'Los Nuevos');
    await user.selectOptions(dialogo.getByRole('combobox', { name: 'Local' }), '10');
    await user.click(dialogo.getByRole('button', { name: 'Crear' }));

    expect(bandaService.create).toHaveBeenCalledWith({ nombre: 'Los Nuevos', descripcion: '', local: { id: 10 } });
    expect(bandaService.addMiembro).not.toHaveBeenCalled();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('solo permite mover la banda a un local que se administra y donde están todos sus miembros', async () => {
    const user = userEvent.setup();
    bandaService.update.mockResolvedValue({});
    renderBandas();

    await user.click((await tarjeta('Mi Banda')).getByRole('button', { name: 'Editar' }));
    const dialogo = within(screen.getByRole('dialog', { name: 'Editar banda' }));
    const opciones = dialogo.getAllByRole('option').map((o) => o.textContent);
    expect(opciones).toEqual(['Selecciona un local', 'Sala de Bea', 'Mi Sala']);

    await user.click(dialogo.getByRole('button', { name: 'Guardar' }));

    expect(bandaService.update).toHaveBeenCalledWith(1, {
      nombre: 'Mi Banda', descripcion: '', local: { id: 10 }, color: '#abcdef',
    });
  });

  it('muestra el motivo cuando no se puede eliminar una banda', async () => {
    const user = userEvent.setup();
    bandaService.delete.mockRejectedValue({
      response: { status: 409, data: { error: 'La banda tiene equipo' } },
    });
    renderBandas();

    await user.click((await tarjeta('Mi Banda')).getByRole('button', { name: 'Eliminar' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('La banda tiene equipo');
  });
});
