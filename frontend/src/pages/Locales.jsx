import { useState, useEffect } from 'react';
import { Plus, Home } from 'lucide-react';
import localService from '../services/localService';
import bandaService from '../services/bandaService';
import usuarioService from '../services/usuarioService';
import invitacionService from '../services/invitacionService';
import { useAuth } from '../hooks/useAuth';
import { Button, Card, Badge, Input, Modal, Alerta } from '../components/ui';
import { mensajeDeError } from '../utils/errores';
import {
  esAdminDeLocal,
  localesDelMiembro,
  miembrosDeLocal,
  nombreCompleto,
} from '../utils/membresia';

/** Miembros, bandas y, para el admin, invitaciones y traspaso de un local. */
const DetalleLocal = ({ local, bandas, userId, onClose, onCambio }) => {
  const soyAdmin = esAdminDeLocal(local, userId);
  const miembros = miembrosDeLocal(local);
  const bandasDelLocal = bandas.filter((b) => b.local?.id === local.id);

  const [pendientes, setPendientes] = useState([]);
  const [correo, setCorreo] = useState('');
  const [encontrado, setEncontrado] = useState(null);
  const [ocupado, setOcupado] = useState(false);
  const [error, setError] = useState('');
  const [aviso, setAviso] = useState('');

  const cargarInvitaciones = async () => {
    const delLocal = await invitacionService.getByLocal(local.id);
    setPendientes((delLocal || []).filter((i) => i.estado === 'PENDIENTE'));
  };

  useEffect(() => {
    if (!soyAdmin) return;
    const cargar = async () => {
      try {
        await cargarInvitaciones();
      } catch (err) {
        console.error('Error loading invitation data:', err);
        setError(mensajeDeError(err, 'Error al cargar las invitaciones'));
      }
    };
    cargar();
  }, [local.id, soyAdmin]);

  const ejecutar = async (accion, mensajeFallo, mensajeExito = '') => {
    try {
      setOcupado(true);
      setError('');
      setAviso('');
      await accion();
      setAviso(mensajeExito);
    } catch (err) {
      console.error(mensajeFallo, err);
      setError(mensajeDeError(err, mensajeFallo));
    } finally {
      setOcupado(false);
    }
  };

  // A quien aún no comparte local con el admin solo se le encuentra por su correo exacto
  const buscar = async () => {
    setEncontrado(null);
    setError('');
    setAviso('');
    try {
      setOcupado(true);
      const respuesta = await usuarioService.getByEmail(correo.trim());
      setEncontrado(respuesta.data);
    } catch (err) {
      if (err?.response?.status === 404) {
        setError('No hay ninguna cuenta con ese correo');
      } else {
        console.error('Error al buscar a la persona', err);
        setError(mensajeDeError(err, 'Error al buscar a la persona'));
      }
    } finally {
      setOcupado(false);
    }
  };

  const invitar = () =>
    ejecutar(
      async () => {
        await invitacionService.create(local.id, encontrado.id);
        setEncontrado(null);
        setCorreo('');
        await cargarInvitaciones();
      },
      'Error al enviar la invitación',
      'Invitación enviada'
    );

  const cancelarInvitacion = (invitacion) =>
    ejecutar(async () => {
      await invitacionService.delete(invitacion.id);
      await cargarInvitaciones();
    }, 'Error al cancelar la invitación');

  const quitar = (miembro) => {
    const pregunta = `¿Quitar a ${nombreCompleto(miembro)} del local? Saldrá de sus bandas aquí y se cancelarán sus reservas personales futuras.`;
    if (!window.confirm(pregunta)) return;
    ejecutar(async () => {
      await localService.removeUsuario(local.id, miembro.id);
      await onCambio();
    }, 'Error al quitar al miembro');
  };

  const traspasar = (miembro) => {
    const pregunta = `¿Traspasar la función de admin a ${nombreCompleto(miembro)}? Tú seguirás siendo miembro, pero dejarás de administrar el local.`;
    if (!window.confirm(pregunta)) return;
    ejecutar(
      async () => {
        await localService.traspasarAdmin(local.id, miembro.id);
        await onCambio();
      },
      'Error al traspasar la función de admin',
      `${nombreCompleto(miembro)} es ahora admin del local`
    );
  };

  // No se invita a quien ya es miembro o tiene una invitación sin responder
  const motivoParaNoInvitar = !encontrado
    ? ''
    : miembros.some((m) => m.id === encontrado.id)
      ? 'Ya es miembro de este local'
      : pendientes.some((i) => i.a?.id === encontrado.id)
        ? 'Ya tiene una invitación pendiente'
        : '';

  return (
    <Modal titulo={local.nombre} onClose={onClose}>
      <Alerta>{error}</Alerta>
      <Alerta tipo="success">{aviso}</Alerta>

      <section>
        <h3 className="font-semibold text-text-primary mb-2">Miembros</h3>
        <ul className="divide-y divide-border">
          {miembros.map((miembro) => (
            <li key={miembro.id} className="flex flex-wrap items-center justify-between gap-2 py-3">
              <div className="min-w-0">
                <p className="font-medium text-text-primary">
                  {nombreCompleto(miembro)}{' '}
                  {esAdminDeLocal(local, miembro.id) && <Badge variant="accent">Admin</Badge>}
                </p>
                <p className="text-sm text-text-muted truncate">{miembro.email}</p>
              </div>
              {soyAdmin && miembro.id !== userId && (
                <div className="flex gap-2">
                  <Button size="sm" variant="secondary" onClick={() => traspasar(miembro)} disabled={ocupado}>
                    Hacer admin
                  </Button>
                  <Button size="sm" variant="ghost" onClick={() => quitar(miembro)} disabled={ocupado}>
                    Quitar
                  </Button>
                </div>
              )}
            </li>
          ))}
        </ul>
        {soyAdmin && (
          <p className="text-sm text-text-muted mt-2">
            Para salir del local, antes tienes que traspasar la función de admin.
          </p>
        )}
      </section>

      {soyAdmin && (
        <section className="space-y-3">
          <h3 className="font-semibold text-text-primary">Invitar a un miembro</h3>
          <div className="flex gap-2">
            <Input
              type="email"
              aria-label="Correo de la persona a invitar"
              placeholder="Correo exacto de la persona"
              value={correo}
              onChange={(e) => {
                setCorreo(e.target.value);
                setEncontrado(null);
              }}
            />
            <Button size="sm" variant="secondary" onClick={buscar} disabled={!correo.trim() || ocupado}>
              Buscar
            </Button>
          </div>
          {encontrado && (
            <p className="text-sm text-text-primary">
              {nombreCompleto(encontrado)} ({encontrado.email})
              {motivoParaNoInvitar && <span className="text-text-muted"> · {motivoParaNoInvitar}</span>}
            </p>
          )}
          <Button size="sm" onClick={invitar} disabled={!encontrado || !!motivoParaNoInvitar || ocupado}>
            Enviar invitación
          </Button>

          {pendientes.length > 0 && (
            <div>
              <h4 className="text-sm font-medium text-text-secondary mb-1">Pendientes de respuesta</h4>
              <ul className="divide-y divide-border">
                {pendientes.map((invitacion) => (
                  <li key={invitacion.id} className="flex items-center justify-between gap-2 py-2">
                    <span className="text-text-primary">{nombreCompleto(invitacion.a)}</span>
                    <Button
                      size="sm"
                      variant="ghost"
                      onClick={() => cancelarInvitacion(invitacion)}
                      disabled={ocupado}
                    >
                      Cancelar invitación
                    </Button>
                  </li>
                ))}
              </ul>
            </div>
          )}
        </section>
      )}

      <section>
        <h3 className="font-semibold text-text-primary mb-2">Bandas</h3>
        {bandasDelLocal.length > 0 ? (
          <ul className="space-y-1">
            {bandasDelLocal.map((banda) => (
              <li key={banda.id} className="text-text-primary">{banda.nombre}</li>
            ))}
          </ul>
        ) : (
          <p className="text-sm text-text-muted">No hay bandas en este local</p>
        )}
      </section>
    </Modal>
  );
};

const Locales = () => {
  const { user } = useAuth();
  const [locales, setLocales] = useState([]);
  const [bandas, setBandas] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [detalleId, setDetalleId] = useState(null);
  // null: formulario cerrado. { local: null }: local nuevo
  const [formulario, setFormulario] = useState(null);
  const [nombre, setNombre] = useState('');
  const [errorFormulario, setErrorFormulario] = useState('');
  const [guardando, setGuardando] = useState(false);

  useEffect(() => {
    if (user) {
      cargar();
    }
  }, [user]);

  const cargar = async () => {
    try {
      const [respuestaLocales, respuestaBandas] = await Promise.all([
        localService.getAll(),
        bandaService.getAll(),
      ]);
      setLocales(localesDelMiembro(respuestaLocales.data, user.id));
      setBandas(respuestaBandas.data || []);
    } catch (err) {
      console.error('Error loading locales:', err);
      setError(mensajeDeError(err, 'Error al cargar los locales'));
    } finally {
      setLoading(false);
    }
  };

  const abrirFormulario = (local = null) => {
    setFormulario({ local });
    setNombre(local?.nombre || '');
    setErrorFormulario('');
  };

  const guardar = async (e) => {
    e.preventDefault();
    try {
      setGuardando(true);
      setErrorFormulario('');
      if (formulario.local) {
        // El color se reenvía: el backend sustituye el que haya por el que reciba
        await localService.update(formulario.local.id, { nombre, color: formulario.local.color });
      } else {
        await localService.create({ nombre });
      }
      setFormulario(null);
      await cargar();
    } catch (err) {
      console.error('Error saving local:', err);
      setErrorFormulario(mensajeDeError(err, 'Error al guardar el local'));
    } finally {
      setGuardando(false);
    }
  };

  const eliminar = async (local) => {
    const pregunta = `¿Eliminar el local "${local.nombre}"? También se borrará tu equipo que esté en él.`;
    if (!window.confirm(pregunta)) return;
    try {
      setError('');
      await localService.delete(local.id);
      await cargar();
    } catch (err) {
      console.error('Error deleting local:', err);
      setError(mensajeDeError(err, 'Error al eliminar el local'));
    }
  };

  const salir = async (local) => {
    const pregunta = `¿Salir del local "${local.nombre}"? Saldrás de sus bandas y se cancelarán tus reservas personales futuras en él.`;
    if (!window.confirm(pregunta)) return;
    try {
      setError('');
      await localService.removeUsuario(local.id, user.id);
      await cargar();
    } catch (err) {
      console.error('Error leaving local:', err);
      setError(mensajeDeError(err, 'Error al salir del local'));
    }
  };

  if (loading) {
    return (
      <div className="flex items-center justify-center min-h-[400px]">
        <div className="animate-spin rounded-full h-12 w-12 border-b-2 border-accent"></div>
      </div>
    );
  }

  const detalle = locales.find((l) => l.id === detalleId);

  return (
    <div className="p-6 max-w-5xl mx-auto space-y-6 animate-fade-in">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-3xl font-bold text-text-primary mb-2">Mis locales</h1>
          <p className="text-text-secondary">Los locales de los que eres miembro</p>
        </div>
        <Button icon={Plus} onClick={() => abrirFormulario()}>
          Nuevo local
        </Button>
      </div>

      <Alerta>{error}</Alerta>

      {locales.length > 0 ? (
        <ul className="grid grid-cols-1 md:grid-cols-2 gap-4">
          {locales.map((local) => {
            const soyAdmin = esAdminDeLocal(local, user.id);
            const total = miembrosDeLocal(local).length;
            return (
              <li key={local.id} aria-label={local.nombre}>
                <Card className="space-y-3 h-full">
                  <div className="flex items-start justify-between gap-2">
                    <h2 className="font-semibold text-text-primary">{local.nombre}</h2>
                    {soyAdmin && <Badge variant="accent">Eres admin</Badge>}
                  </div>
                  <p className="text-sm text-text-secondary">
                    Admin: {nombreCompleto(local.admin)} · {total}{' '}
                    {total === 1 ? 'miembro' : 'miembros'}
                  </p>
                  <div className="flex flex-wrap gap-2 pt-2 border-t border-border">
                    <Button size="sm" onClick={() => setDetalleId(local.id)}>
                      Miembros
                    </Button>
                    {soyAdmin ? (
                      <>
                        <Button size="sm" variant="secondary" onClick={() => abrirFormulario(local)}>
                          Editar
                        </Button>
                        <Button size="sm" variant="ghost" onClick={() => eliminar(local)}>
                          Eliminar
                        </Button>
                      </>
                    ) : (
                      <Button size="sm" variant="ghost" onClick={() => salir(local)}>
                        Salir del local
                      </Button>
                    )}
                  </div>
                </Card>
              </li>
            );
          })}
        </ul>
      ) : (
        <div className="text-center py-12 px-4 bg-card-bg border border-border rounded-lg">
          <Home className="w-12 h-12 mx-auto mb-3 text-text-muted" />
          <p className="text-text-secondary">
            Todavía no eres miembro de ningún local. Crea uno o espera la invitación de su admin.
          </p>
        </div>
      )}

      {formulario && (
        <Modal
          titulo={formulario.local ? 'Editar local' : 'Nuevo local'}
          onClose={() => setFormulario(null)}
        >
          <form onSubmit={guardar} className="space-y-4">
            <Alerta>{errorFormulario}</Alerta>
            <Input
              label="Nombre"
              aria-label="Nombre"
              value={nombre}
              onChange={(e) => setNombre(e.target.value)}
              required
            />
            <div className="flex gap-2">
              <Button variant="secondary" fullWidth onClick={() => setFormulario(null)}>
                Cancelar
              </Button>
              <Button type="submit" fullWidth loading={guardando}>
                {formulario.local ? 'Guardar' : 'Crear'}
              </Button>
            </div>
          </form>
        </Modal>
      )}

      {detalle && (
        <DetalleLocal
          local={detalle}
          bandas={bandas}
          userId={user.id}
          onClose={() => setDetalleId(null)}
          onCambio={cargar}
        />
      )}
    </div>
  );
};

export default Locales;
