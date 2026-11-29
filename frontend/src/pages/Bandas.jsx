import { useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { Plus, Music } from 'lucide-react';
import bandaService from '../services/bandaService';
import localService from '../services/localService';
import { useAuth } from '../hooks/useAuth';
import { Button, Card, Badge, Input, Modal, Alerta } from '../components/ui';
import { mensajeDeError } from '../utils/errores';
import {
  esAdminDeLocal,
  esMiembroDeBanda,
  esMiembroDeLocal,
  localesDelMiembro,
  miembrosDeLocal,
  nombreCompleto,
} from '../utils/membresia';

/** Miembros de una banda. Solo puede entrar quien ya es miembro de su local. */
const MiembrosBanda = ({ banda, local, gestiona, userId, onClose, onCambio }) => {
  const [nuevoId, setNuevoId] = useState('');
  const [ocupado, setOcupado] = useState(false);
  const [error, setError] = useState('');

  const ejecutar = async (accion, mensajeFallo) => {
    try {
      setOcupado(true);
      setError('');
      await accion();
      await onCambio();
    } catch (err) {
      console.error(mensajeFallo, err);
      setError(mensajeDeError(err, mensajeFallo));
    } finally {
      setOcupado(false);
    }
  };

  const agregar = () =>
    ejecutar(async () => {
      await bandaService.addMiembro(banda.id, Number(nuevoId));
      setNuevoId('');
    }, 'Error al añadir al miembro');

  const quitar = (miembro) => {
    if (!window.confirm(`¿Quitar a ${nombreCompleto(miembro)} de la banda?`)) return;
    ejecutar(() => bandaService.removeMiembro(banda.id, miembro.id), 'Error al quitar al miembro');
  };

  const candidatos = miembrosDeLocal(local).filter((m) => !esMiembroDeBanda(banda, m.id));

  return (
    <Modal titulo={`Miembros de ${banda.nombre}`} onClose={onClose}>
      <Alerta>{error}</Alerta>

      {banda.miembros?.length > 0 ? (
        <ul className="divide-y divide-border">
          {banda.miembros.map((miembro) => (
            <li key={miembro.id} className="flex items-center justify-between gap-2 py-3">
              <div className="min-w-0">
                <p className="font-medium text-text-primary">{nombreCompleto(miembro)}</p>
                <p className="text-sm text-text-muted truncate">{miembro.email}</p>
              </div>
              {/* Para salir uno mismo está "Salir de la banda" */}
              {gestiona && miembro.id !== userId && (
                <Button size="sm" variant="ghost" onClick={() => quitar(miembro)} disabled={ocupado}>
                  Quitar
                </Button>
              )}
            </li>
          ))}
        </ul>
      ) : (
        <p className="text-sm text-text-muted">Esta banda no tiene miembros</p>
      )}

      {gestiona && (
        <section className="space-y-3">
          <h3 className="font-semibold text-text-primary">Añadir un miembro del local</h3>
          {candidatos.length > 0 ? (
            <>
              <Input
                type="select"
                aria-label="Miembro del local"
                placeholder="Selecciona un miembro"
                value={nuevoId}
                onChange={(e) => setNuevoId(e.target.value)}
                options={candidatos.map((m) => ({ value: m.id, label: nombreCompleto(m) }))}
              />
              <Button size="sm" onClick={agregar} disabled={!nuevoId || ocupado}>
                Añadir
              </Button>
            </>
          ) : (
            <p className="text-sm text-text-muted">
              Todos los miembros del local están ya en la banda
            </p>
          )}
        </section>
      )}
    </Modal>
  );
};

const FormularioBanda = ({ banda, locales, userId, onClose, onGuardado }) => {
  const [nombre, setNombre] = useState(banda?.nombre || '');
  const [descripcion, setDescripcion] = useState(banda?.descripcion || '');
  const [localId, setLocalId] = useState(banda?.local?.id || '');
  const [guardando, setGuardando] = useState(false);
  const [error, setError] = useState('');

  // Una banda nueva se crea en un local propio. Para moverla hay que ser admin del
  // destino, y todos sus miembros tienen que serlo ya del local
  const opciones = banda
    ? locales.filter(
        (local) =>
          local.id === banda.local?.id ||
          (esAdminDeLocal(local, userId) &&
            (banda.miembros || []).every((m) => esMiembroDeLocal(local, m.id)))
      )
    : locales;

  const guardar = async (e) => {
    e.preventDefault();
    const datos = { nombre, descripcion, local: { id: Number(localId) } };
    try {
      setGuardando(true);
      setError('');
      if (banda) {
        // El color se reenvía: el backend sustituye el que haya por el que reciba
        await bandaService.update(banda.id, { ...datos, color: banda.color });
      } else {
        await bandaService.create(datos);
      }
      await onGuardado();
    } catch (err) {
      console.error('Error saving banda:', err);
      setError(mensajeDeError(err, 'Error al guardar la banda'));
      setGuardando(false);
    }
  };

  return (
    <Modal titulo={banda ? 'Editar banda' : 'Nueva banda'} onClose={onClose}>
      <form onSubmit={guardar} className="space-y-4">
        <Alerta>{error}</Alerta>
        <Input
          label="Nombre"
          aria-label="Nombre"
          value={nombre}
          onChange={(e) => setNombre(e.target.value)}
          required
        />
        <Input
          label="Descripción"
          aria-label="Descripción"
          type="textarea"
          rows={3}
          value={descripcion}
          onChange={(e) => setDescripcion(e.target.value)}
        />
        <Input
          label="Local"
          aria-label="Local"
          type="select"
          placeholder="Selecciona un local"
          value={localId}
          onChange={(e) => setLocalId(e.target.value)}
          options={opciones.map((l) => ({ value: l.id, label: l.nombre }))}
          required
        />
        {!banda && (
          <p className="text-sm text-text-muted">Serás el primer miembro de la banda</p>
        )}
        <div className="flex gap-2">
          <Button variant="secondary" fullWidth onClick={onClose}>
            Cancelar
          </Button>
          <Button type="submit" fullWidth loading={guardando}>
            {banda ? 'Guardar' : 'Crear'}
          </Button>
        </div>
      </form>
    </Modal>
  );
};

const Bandas = () => {
  const { user } = useAuth();
  const navigate = useNavigate();
  const [bandas, setBandas] = useState([]);
  const [locales, setLocales] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [miembrosDeId, setMiembrosDeId] = useState(null);
  // null: formulario cerrado. { banda: null }: banda nueva
  const [formulario, setFormulario] = useState(null);

  useEffect(() => {
    if (user) {
      cargar();
    }
  }, [user]);

  const cargar = async () => {
    try {
      const [respuestaBandas, respuestaLocales] = await Promise.all([
        bandaService.getAll(),
        localService.getAll(),
      ]);
      const misLocales = localesDelMiembro(respuestaLocales.data, user.id);
      const idsDeMisLocales = new Set(misLocales.map((l) => l.id));
      setLocales(misLocales);
      setBandas((respuestaBandas.data || []).filter((b) => idsDeMisLocales.has(b.local?.id)));
    } catch (err) {
      console.error('Error loading bandas:', err);
      setError(mensajeDeError(err, 'Error al cargar las bandas'));
    } finally {
      setLoading(false);
    }
  };

  const localDe = (banda) => locales.find((l) => l.id === banda.local?.id);

  const puedeGestionar = (banda) =>
    esMiembroDeBanda(banda, user.id) || esAdminDeLocal(localDe(banda), user.id);

  const ejecutar = async (accion, mensajeFallo) => {
    try {
      setError('');
      await accion();
      await cargar();
    } catch (err) {
      console.error(mensajeFallo, err);
      setError(mensajeDeError(err, mensajeFallo));
    }
  };

  const eliminar = (banda) => {
    if (!window.confirm(`¿Eliminar la banda "${banda.nombre}"?`)) return;
    ejecutar(() => bandaService.delete(banda.id), 'Error al eliminar la banda');
  };

  const salir = (banda) => {
    if (!window.confirm(`¿Salir de la banda "${banda.nombre}"?`)) return;
    ejecutar(() => bandaService.removeMiembro(banda.id, user.id), 'Error al salir de la banda');
  };

  if (loading) {
    return (
      <div className="flex items-center justify-center min-h-[400px]">
        <div className="animate-spin rounded-full h-12 w-12 border-b-2 border-accent"></div>
      </div>
    );
  }

  const misBandas = bandas.filter((b) => esMiembroDeBanda(b, user.id));
  const otrasBandas = bandas.filter((b) => !esMiembroDeBanda(b, user.id));
  const bandaAbierta = bandas.find((b) => b.id === miembrosDeId);

  const tarjeta = (banda) => {
    const total = banda.miembros?.length || 0;
    return (
      <li key={banda.id} aria-label={banda.nombre}>
        <Card className="space-y-3 h-full">
          <div className="flex items-start justify-between gap-2">
            <h3 className="font-semibold text-text-primary">{banda.nombre}</h3>
            <Badge>{total} {total === 1 ? 'miembro' : 'miembros'}</Badge>
          </div>
          {banda.descripcion && (
            <p className="text-sm text-text-secondary">{banda.descripcion}</p>
          )}
          <p className="text-sm text-text-muted">Local: {banda.local?.nombre}</p>
          <div className="flex flex-wrap gap-2 pt-2 border-t border-border">
            <Button size="sm" onClick={() => setMiembrosDeId(banda.id)}>
              Miembros
            </Button>
            {puedeGestionar(banda) && (
              <>
                <Button size="sm" variant="secondary" onClick={() => setFormulario({ banda })}>
                  Editar
                </Button>
                <Button size="sm" variant="ghost" onClick={() => eliminar(banda)}>
                  Eliminar
                </Button>
              </>
            )}
            {esMiembroDeBanda(banda, user.id) && (
              <Button size="sm" variant="ghost" onClick={() => salir(banda)}>
                Salir de la banda
              </Button>
            )}
          </div>
        </Card>
      </li>
    );
  };

  return (
    <div className="p-6 max-w-5xl mx-auto space-y-6 animate-fade-in">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-3xl font-bold text-text-primary mb-2">Bandas</h1>
          <p className="text-text-secondary">Las bandas de tus locales</p>
        </div>
        <Button
          icon={Plus}
          onClick={() => setFormulario({ banda: null })}
          disabled={locales.length === 0}
        >
          Nueva banda
        </Button>
      </div>

      <Alerta>{error}</Alerta>

      {locales.length === 0 && (
        <div className="p-4 bg-card-bg border border-border rounded-lg text-text-secondary">
          Para tener una banda necesitas ser miembro de un local.{' '}
          <button type="button" onClick={() => navigate('/locales')} className="text-accent hover:underline">
            Ir a mis locales
          </button>
        </div>
      )}

      <section>
        <h2 className="text-xl font-semibold text-text-primary mb-3">Mis bandas</h2>
        {misBandas.length > 0 ? (
          <ul className="grid grid-cols-1 md:grid-cols-2 gap-4">{misBandas.map(tarjeta)}</ul>
        ) : (
          <div className="text-center py-8 px-4 bg-card-bg border border-border rounded-lg">
            <Music className="w-12 h-12 mx-auto mb-3 text-text-muted" />
            <p className="text-text-secondary">No estás en ninguna banda</p>
          </div>
        )}
      </section>

      {otrasBandas.length > 0 && (
        <section>
          <h2 className="text-xl font-semibold text-text-primary mb-3">
            Otras bandas de tus locales
          </h2>
          <ul className="grid grid-cols-1 md:grid-cols-2 gap-4">{otrasBandas.map(tarjeta)}</ul>
        </section>
      )}

      {formulario && (
        <FormularioBanda
          banda={formulario.banda}
          locales={locales}
          userId={user.id}
          onClose={() => setFormulario(null)}
          onGuardado={async () => {
            setFormulario(null);
            await cargar();
          }}
        />
      )}

      {bandaAbierta && (
        <MiembrosBanda
          banda={bandaAbierta}
          local={localDe(bandaAbierta)}
          gestiona={puedeGestionar(bandaAbierta)}
          userId={user.id}
          onClose={() => setMiembrosDeId(null)}
          onCambio={cargar}
        />
      )}
    </div>
  );
};

export default Bandas;
