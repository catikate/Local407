import { useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { Mail } from 'lucide-react';
import { useAuth } from '../hooks/useAuth';
import invitacionService from '../services/invitacionService';
import { Button, Card, Badge, Alerta } from '../components/ui';
import { mensajeDeError } from '../utils/errores';
import { nombreCompleto } from '../utils/membresia';

const Invitaciones = () => {
  const { user } = useAuth();
  const navigate = useNavigate();
  const [invitaciones, setInvitaciones] = useState([]);
  const [loading, setLoading] = useState(true);
  const [respondiendo, setRespondiendo] = useState(null);
  const [error, setError] = useState('');
  const [aceptada, setAceptada] = useState(null);

  useEffect(() => {
    if (user) {
      cargar();
    }
  }, [user]);

  const cargar = async () => {
    try {
      setInvitaciones((await invitacionService.getRecibidas(user.id)) || []);
    } catch (err) {
      console.error('Error loading invitaciones:', err);
      setError(mensajeDeError(err, 'Error al cargar las invitaciones'));
    } finally {
      setLoading(false);
    }
  };

  const responder = async (invitacion, aceptar) => {
    try {
      setRespondiendo(invitacion.id);
      setError('');
      setAceptada(null);
      if (aceptar) {
        await invitacionService.aceptar(invitacion.id);
        setAceptada(invitacion.local.nombre);
      } else {
        await invitacionService.rechazar(invitacion.id);
      }
    } catch (err) {
      console.error('Error answering invitacion:', err);
      setError(mensajeDeError(err, 'Error al responder la invitación'));
    } finally {
      // También tras un error: la invitación puede haber cambiado
      await cargar();
      setRespondiendo(null);
    }
  };

  if (loading) {
    return (
      <div className="flex items-center justify-center min-h-[400px]">
        <div className="animate-spin rounded-full h-12 w-12 border-b-2 border-accent"></div>
      </div>
    );
  }

  const pendientes = invitaciones.filter((i) => i.estado === 'PENDIENTE');
  const respondidas = invitaciones.filter((i) => i.estado !== 'PENDIENTE');

  return (
    <div className="p-6 max-w-3xl mx-auto space-y-6 animate-fade-in">
      <div>
        <h1 className="text-3xl font-bold text-text-primary mb-2">Invitaciones</h1>
        <p className="text-text-secondary">
          Al aceptar una invitación pasas a ser miembro del local
        </p>
      </div>

      <Alerta>{error}</Alerta>
      {aceptada && (
        <Alerta tipo="success">
          Ya eres miembro de {aceptada}.{' '}
          <button type="button" onClick={() => navigate('/locales')} className="underline">
            Ver mis locales
          </button>
        </Alerta>
      )}

      {pendientes.length > 0 ? (
        <ul className="space-y-3">
          {pendientes.map((invitacion) => (
            <li key={invitacion.id}>
              <Card className="space-y-3">
                <div>
                  <h2 className="font-semibold text-text-primary">{invitacion.local?.nombre}</h2>
                  <p className="text-sm text-text-secondary">
                    Te invita {nombreCompleto(invitacion.de)}
                  </p>
                </div>
                <div className="flex gap-2">
                  <Button
                    size="sm"
                    onClick={() => responder(invitacion, true)}
                    disabled={respondiendo !== null}
                    loading={respondiendo === invitacion.id}
                  >
                    Aceptar
                  </Button>
                  <Button
                    size="sm"
                    variant="secondary"
                    onClick={() => responder(invitacion, false)}
                    disabled={respondiendo !== null}
                  >
                    Rechazar
                  </Button>
                </div>
              </Card>
            </li>
          ))}
        </ul>
      ) : (
        <div className="text-center py-12 px-4 bg-card-bg border border-border rounded-lg">
          <Mail className="w-12 h-12 mx-auto mb-3 text-text-muted" />
          <p className="text-text-secondary">No tienes invitaciones pendientes</p>
        </div>
      )}

      {respondidas.length > 0 && (
        <div>
          <h2 className="text-lg font-semibold text-text-primary mb-3">Respondidas</h2>
          <ul className="space-y-2">
            {respondidas.map((invitacion) => (
              <li
                key={invitacion.id}
                className="flex items-center justify-between gap-3 p-3 bg-card-bg border border-border rounded-lg"
              >
                <span className="text-text-primary">{invitacion.local?.nombre}</span>
                <Badge variant={invitacion.estado === 'ACEPTADA' ? 'success' : 'neutral'}>
                  {invitacion.estado === 'ACEPTADA' ? 'Aceptada' : 'Rechazada'}
                </Badge>
              </li>
            ))}
          </ul>
        </div>
      )}
    </div>
  );
};

export default Invitaciones;
