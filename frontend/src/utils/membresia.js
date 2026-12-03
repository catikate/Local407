// Quién es qué en un local o una banda. Son las reglas de docs/PERMISSIONS.md; quien
// decide es el backend, esto solo sirve para no ofrecer acciones que va a rechazar.

export const esAdminDeLocal = (local, usuarioId) => local?.admin?.id === usuarioId;

/** Miembros directos del local. Su admin siempre cuenta como miembro. */
export const miembrosDeLocal = (local) => {
  const miembros = new Map();
  if (local?.admin) miembros.set(local.admin.id, local.admin);
  (local?.usuarioLocales || []).forEach(({ usuario }) => {
    if (usuario) miembros.set(usuario.id, usuario);
  });
  return [...miembros.values()];
};

export const esMiembroDeLocal = (local, usuarioId) =>
  miembrosDeLocal(local).some((m) => m.id === usuarioId);

export const localesDelMiembro = (locales, usuarioId) =>
  (locales || []).filter((local) => esMiembroDeLocal(local, usuarioId));

export const esMiembroDeBanda = (banda, usuarioId) =>
  (banda?.miembros || []).some((m) => m.id === usuarioId);

export const nombreCompleto = (miembro) =>
  `${miembro?.nombre || ''} ${miembro?.apellido || ''}`.trim();
