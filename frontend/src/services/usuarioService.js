import api from './api';

const usuarioService = {
  getAll: () => {
    return api.get('/usuarios');
  },

  getById: (id) => {
    return api.get(`/usuarios/${id}`);
  },

  // Solo así se encuentra a alguien que no comparte local con quien busca
  getByEmail: (email) => {
    return api.get(`/usuarios/email/${encodeURIComponent(email)}`);
  },

  update: (id, data) => {
    return api.put(`/usuarios/${id}`, data);
  },

  delete: (id) => {
    return api.delete(`/usuarios/${id}`);
  },
};

export default usuarioService;