// Quien presta el item; el servidor siempre lo incluye, así quien lo recibe sabe a quién devolverlo
export const nombrePrestador = (prestamo) =>
  [prestamo.prestadoPor?.nombre, prestamo.prestadoPor?.apellido].filter(Boolean).join(' ') || 'N/A';

// Quien tiene el item ahora mismo y aún debe devolverlo: lo recibió él o su banda, y no es quien lo presta
export const tieneElItem = (prestamo, userId) =>
  prestamo.estado !== 'DEVUELTO' &&
  prestamo.prestadoPor?.id !== userId &&
  (prestamo.prestadoAUsuario?.id === userId ||
    Boolean(prestamo.prestadoABanda?.miembros?.some(m => m.id === userId)));
