import { useEffect, useState } from 'react';
import invitacionService, { INVITACIONES_CHANGED_EVENT } from '../services/invitacionService';

const INTERVALO_MS = 30000;

/** Número de invitaciones recibidas sin responder. */
export const useInvitacionesPendientes = (usuarioId) => {
  const [count, setCount] = useState(0);

  useEffect(() => {
    if (!usuarioId) return undefined;

    const cargar = async () => {
      try {
        const recibidas = await invitacionService.getRecibidas(usuarioId);
        setCount((recibidas || []).filter((i) => i.estado === 'PENDIENTE').length);
      } catch (error) {
        // Se conserva el último valor
        console.error('Error loading invitaciones:', error);
      }
    };

    cargar();
    const intervalo = setInterval(cargar, INTERVALO_MS);
    window.addEventListener(INVITACIONES_CHANGED_EVENT, cargar);
    return () => {
      clearInterval(intervalo);
      window.removeEventListener(INVITACIONES_CHANGED_EVENT, cargar);
    };
  }, [usuarioId]);

  return count;
};
