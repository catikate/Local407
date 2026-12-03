/**
 * Texto que mostrar cuando falla una petición. Los rechazos de la API traen el motivo en
 * `error`. Las respuestas de error por defecto de Spring también tienen ese campo, pero en
 * inglés y genérico ("Forbidden"): se reconocen porque además traen `timestamp`.
 */
export const mensajeDeError = (error, porDefecto) => {
  const { status, data } = error?.response || {};
  if (data?.error && !data.timestamp) return data.error;
  if (status === 403) return 'No tienes permiso para realizar esta acción';
  return porDefecto;
};
