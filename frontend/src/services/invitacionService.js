import api from './api';

// Se emite cuando cambian las invitaciones recibidas, para actualizar los contadores
export const INVITACIONES_CHANGED_EVENT = 'local407:invitaciones-changed';

const responder = async (id, estado) => {
  const response = await api.put(`/invitaciones/${id}`, { estado });
  window.dispatchEvent(new Event(INVITACIONES_CHANGED_EVENT));
  return response.data;
};

const invitacionService = {
  getRecibidas: async (usuarioId) => {
    const response = await api.get(`/invitaciones/recibidas/${usuarioId}`);
    return response.data;
  },

  // Solo para el admin del local
  getByLocal: async (localId) => {
    const response = await api.get(`/invitaciones/local/${localId}`);
    return response.data;
  },

  // El remitente es siempre el usuario autenticado
  create: async (localId, usuarioId) => {
    const response = await api.post('/invitaciones', {
      local: { id: localId },
      a: { id: usuarioId },
    });
    return response.data;
  },

  aceptar: (id) => responder(id, 'ACEPTADA'),

  rechazar: (id) => responder(id, 'RECHAZADA'),

  delete: async (id) => {
    await api.delete(`/invitaciones/${id}`);
  },
};

export default invitacionService;
