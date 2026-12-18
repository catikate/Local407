import { describe, it, expect } from 'vitest';
import { nombrePrestador, tieneElItem } from './prestamos';

const ana = { id: 1, nombre: 'Ana', apellido: 'García' };
const bruno = { id: 2, nombre: 'Bruno', apellido: 'Martínez' };
const carla = { id: 3, nombre: 'Carla', apellido: 'López' };

const prestamo = (overrides) => ({
  estado: 'ACTIVO',
  prestadoPor: carla,
  prestadoAUsuario: bruno,
  ...overrides,
});

describe('prestamos utils', () => {
  it('nombrePrestador junta nombre y apellido, y cae en N/A si faltan', () => {
    expect(nombrePrestador(prestamo())).toBe('Carla López');
    expect(nombrePrestador(prestamo({ prestadoPor: { id: 3, nombre: 'Carla' } }))).toBe('Carla');
    expect(nombrePrestador(prestamo({ prestadoPor: null }))).toBe('N/A');
  });

  it('tieneElItem: lo tiene quien lo recibió mientras no esté devuelto', () => {
    expect(tieneElItem(prestamo(), bruno.id)).toBe(true);
    expect(tieneElItem(prestamo({ estado: 'VENCIDO' }), bruno.id)).toBe(true);
    expect(tieneElItem(prestamo({ estado: 'DEVUELTO' }), bruno.id)).toBe(false);
  });

  it('tieneElItem: no lo tiene quien lo presta ni quien no participa', () => {
    expect(tieneElItem(prestamo(), carla.id)).toBe(false);
    expect(tieneElItem(prestamo(), ana.id)).toBe(false);
  });

  it('tieneElItem: lo tiene cada miembro de la banda receptora', () => {
    const banda = { id: 9, nombre: 'Los Reverb', miembros: [ana, bruno] };
    const aBanda = prestamo({ prestadoAUsuario: null, prestadoABanda: banda });
    expect(tieneElItem(aBanda, ana.id)).toBe(true);
    expect(tieneElItem(aBanda, bruno.id)).toBe(true);
    expect(tieneElItem(aBanda, carla.id)).toBe(false);
  });
});
