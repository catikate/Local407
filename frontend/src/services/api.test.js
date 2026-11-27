import { describe, it, expect, beforeEach } from 'vitest';
import api from './api';
import { TOKEN_KEY } from '../utils/constants';

const failWith = (status) => () =>
  Promise.reject({ response: { status } });

describe('api: respuestas de error', () => {
  beforeEach(() => {
    window.history.pushState({}, '', '/login'); // evita la redirección en jsdom
    localStorage.setItem(TOKEN_KEY, 'token');
  });

  it('cierra la sesión con un 401', async () => {
    await expect(api.get('/x', { adapter: failWith(401) })).rejects.toBeDefined();

    expect(localStorage.getItem(TOKEN_KEY)).toBeFalsy();
  });

  it('mantiene la sesión con un 403', async () => {
    await expect(api.get('/x', { adapter: failWith(403) })).rejects.toBeDefined();

    expect(localStorage.getItem(TOKEN_KEY)).toBe('token');
  });
});
