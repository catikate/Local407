import { describe, it, expect } from 'vitest';
import { mensajeDeError } from './errores';

const fallo = (status, data) => ({ response: { status, data } });

describe('mensajeDeError', () => {
  it('usa el motivo que da la API', () => {
    expect(mensajeDeError(fallo(409, { error: 'La invitación ya tiene respuesta' }), 'x'))
      .toBe('La invitación ya tiene respuesta');
  });

  it('no muestra el texto genérico en inglés de Spring', () => {
    const porDefecto = { timestamp: '2030-01-01T00:00:00Z', status: 400, error: 'Bad Request' };
    expect(mensajeDeError(fallo(400, porDefecto), 'Error al guardar')).toBe('Error al guardar');
  });

  it('explica un 403', () => {
    expect(mensajeDeError(fallo(403, ''), 'x')).toBe('No tienes permiso para realizar esta acción');
  });

  it('usa el texto por defecto sin respuesta del servidor', () => {
    expect(mensajeDeError(new Error('network'), 'Error de red')).toBe('Error de red');
  });
});
