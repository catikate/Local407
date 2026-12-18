import { useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../hooks/useAuth';
import itemService from '../services/itemService';
import prestamoService from '../services/prestamoService';
import { nombrePrestador, tieneElItem } from '../utils/prestamos';
import { Button, Card, Badge } from '../components/ui';
import ItemForm from '../components/items/ItemForm';
import ItemDetailModal from '../components/items/ItemDetailModal';
import PrestamoForm from '../components/prestamos/PrestamoForm';
import { Plus, Package } from 'lucide-react';

const Items = () => {
  const { user } = useAuth();
  const navigate = useNavigate();
  const [items, setItems] = useState([]);
  const [loading, setLoading] = useState(true);
  const [debo, setDebo] = useState([]); // préstamos de items ajenos que aún tengo que devolver
  const [activos, setActivos] = useState([]); // préstamos sin devolver en los que participo
  const [filter, setFilter] = useState('TODOS'); // TODOS, DISPONIBLE, PRESTADO, DEBO
  const [openItemForm, setOpenItemForm] = useState(false);
  const [savingItem, setSavingItem] = useState(false);
  const [detailItem, setDetailItem] = useState(null);
  const [prestamoItemId, setPrestamoItemId] = useState(null);
  const [error, setError] = useState('');
  const [success, setSuccess] = useState('');

  useEffect(() => {
    if (user) {
      loadItems();
    }
  }, [user]);

  const loadItems = async () => {
    try {
      setLoading(true);
      const data = await itemService.getByUsuario(user.id);
      setItems(data || []);
    } catch (error) {
      console.error('Error loading items:', error);
    }

    // Lo prestado a mí es opcional: si falla, el equipamiento propio se muestra igual
    try {
      const prestamos = await prestamoService.getAll();
      setDebo((prestamos || []).filter(p => tieneElItem(p, user.id)));
      setActivos((prestamos || []).filter(p => p.estado !== 'DEVUELTO'));
    } catch (error) {
      console.error('Error loading borrowed items:', error);
      setDebo([]);
      setActivos([]);
    } finally {
      setLoading(false);
    }
  };

  const formatFecha = (fecha) =>
    fecha
      ? new Date(fecha).toLocaleDateString('es-ES', { day: '2-digit', month: 'short', year: 'numeric' })
      : 'N/A';

  // Un item está prestado si tiene un préstamo sin devolver, aunque siga en su local: el campo
  // `prestado` del servidor solo dice que está en un local distinto al de origen
  const prestamoActivo = (item) => activos.find(p => p.item?.id === item.id);
  const estaPrestado = (item) => Boolean(item.prestado) || Boolean(prestamoActivo(item));
  const receptorDe = (prestamo) =>
    prestamo.prestadoAUsuario
      ? [prestamo.prestadoAUsuario.nombre, prestamo.prestadoAUsuario.apellido].filter(Boolean).join(' ')
      : prestamo.prestadoABanda?.nombre;

  const showSuccess = (message) => {
    setSuccess(message);
    setTimeout(() => setSuccess(''), 3000);
  };

  const handleCreateItem = async (itemData) => {
    try {
      setSavingItem(true);
      setError('');
      await itemService.create(itemData);
      setOpenItemForm(false);
      showSuccess('Item creado correctamente');
      await loadItems();
    } catch (err) {
      console.error('Error creating item:', err);
      setOpenItemForm(false);
      setError(err.response?.data?.message || 'Error al crear el item');
    } finally {
      setSavingItem(false);
    }
  };

  const handlePrestamoClose = (created = false) => {
    setPrestamoItemId(null);
    if (created) {
      showSuccess('Préstamo creado correctamente');
      loadItems();
    }
  };

  const getFilteredItems = () => {
    if (filter === 'TODOS') return items;
    if (filter === 'DISPONIBLE') {
      return items.filter(item => !estaPrestado(item));
    }
    if (filter === 'PRESTADO') {
      return items.filter(item => estaPrestado(item));
    }
    return items;
  };

  const filteredItems = getFilteredItems();

  if (loading) {
    return (
      <div className="flex items-center justify-center min-h-[400px]">
        <div className="animate-spin rounded-full h-12 w-12 border-b-2 border-accent"></div>
      </div>
    );
  }

  return (
    <div className="p-6 max-w-7xl mx-auto animate-fade-in">
      {/* Header */}
      <div className="flex items-center justify-between mb-6">
        <div>
          <h1 className="text-3xl font-bold text-text-primary mb-2">Mi Equipamiento</h1>
          <p className="text-text-secondary">
            Gestiona tu backline y equipamiento musical
          </p>
        </div>
        <Button
          variant="primary"
          icon={Plus}
          onClick={() => setOpenItemForm(true)}
        >
          Añadir
        </Button>
      </div>

      {/* Alerts */}
      {error && (
        <div className="mb-4 p-4 bg-error/10 border border-error/20 rounded-lg text-error flex items-center justify-between">
          <span>{error}</span>
          <button onClick={() => setError('')} className="text-error hover:text-error/80">
            &times;
          </button>
        </div>
      )}
      {success && (
        <div className="mb-4 p-4 bg-success/10 border border-success/20 rounded-lg text-success">
          {success}
        </div>
      )}

      {/* Filtros */}
      <div className="flex flex-wrap gap-2 mb-6">
        <Button
          variant={filter === 'TODOS' ? 'primary' : 'secondary'}
          size="sm"
          onClick={() => setFilter('TODOS')}
        >
          Todos ({items.length})
        </Button>
        <Button
          variant={filter === 'DISPONIBLE' ? 'primary' : 'secondary'}
          size="sm"
          onClick={() => setFilter('DISPONIBLE')}
        >
          Disponibles ({items.filter(i => !estaPrestado(i)).length})
        </Button>
        <Button
          variant={filter === 'PRESTADO' ? 'primary' : 'secondary'}
          size="sm"
          onClick={() => setFilter('PRESTADO')}
        >
          Prestados ({items.filter(i => estaPrestado(i)).length})
        </Button>
        <Button
          variant={filter === 'DEBO' ? 'primary' : 'secondary'}
          size="sm"
          onClick={() => setFilter('DEBO')}
        >
          Debo devolver ({debo.length})
        </Button>
      </div>

      {/* Items ajenos que tengo prestados */}
      {filter === 'DEBO' && (debo.length > 0 ? (
        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
          {debo.map((prestamo) => (
            <Card key={prestamo.id} hover>
              <div className="space-y-3">
                <div className="flex items-start justify-between gap-2">
                  <div className="flex-1 min-w-0">
                    <h3 className="font-semibold text-text-primary truncate">
                      {prestamo.item?.descripcion || 'Sin descripción'}
                    </h3>
                    {prestamo.item?.categoria && (
                      <p className="text-sm text-text-muted capitalize">{prestamo.item.categoria}</p>
                    )}
                  </div>
                  <Badge variant={prestamo.estado === 'VENCIDO' ? 'error' : 'accent'}>
                    {prestamo.estado === 'VENCIDO'
                      ? 'Vencido'
                      : prestamo.prestadoAUsuario?.id === user.id
                        ? 'Prestado a ti'
                        : `Prestado a ${prestamo.prestadoABanda?.nombre}`}
                  </Badge>
                </div>

                <div className="text-sm text-text-secondary p-2 bg-warning/5 rounded border border-warning/20 space-y-1">
                  <p>Devolver a: <span className="font-medium">{nombrePrestador(prestamo)}</span></p>
                  <p>Antes del: <span className="font-medium">{formatFecha(prestamo.fechaDevolucionEsperada)}</span></p>
                </div>

                <div className="flex gap-2 pt-2 border-t border-border">
                  <Button size="sm" variant="secondary" fullWidth onClick={() => navigate('/prestamos')}>
                    Ver préstamo
                  </Button>
                </div>
              </div>
            </Card>
          ))}
        </div>
      ) : (
        <div className="text-center py-16 px-4">
          <div className="flex justify-center mb-4">
            <div className="p-4 bg-accent/10 rounded-full">
              <Package className="w-12 h-12 text-accent" />
            </div>
          </div>
          <h3 className="text-xl font-semibold text-text-primary mb-2">
            No tienes nada pendiente de devolver
          </h3>
          <p className="text-text-secondary">
            Aquí aparecerán los items de otras personas que te hayan prestado
          </p>
        </div>
      ))}

      {/* Grid de items */}
      {filter !== 'DEBO' && (filteredItems.length > 0 ? (
        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
          {filteredItems.map((item) => (
            <Card key={item.id} hover>
              <div className="space-y-3">
                {/* Header del item */}
                <div className="flex items-start justify-between gap-2">
                  <div className="flex-1 min-w-0">
                    <h3 className="font-semibold text-text-primary truncate">
                      {item.descripcion || 'Sin descripción'}
                    </h3>
                    {item.categoria && (
                      <p className="text-sm text-text-muted capitalize">
                        {item.categoria}
                      </p>
                    )}
                  </div>
                  <Badge variant={estaPrestado(item) ? 'warning' : 'success'}>
                    {estaPrestado(item) ? 'Prestado' : 'Disponible'}
                  </Badge>
                </div>

                {/* Detalles */}
                {item.cantidad && (
                  <div className="text-sm text-text-secondary">
                    Cantidad: {item.cantidad}
                  </div>
                )}

                {/* Información de préstamo si está prestado */}
                {prestamoActivo(item) && receptorDe(prestamoActivo(item)) && (
                  <div className="text-sm text-text-secondary p-2 bg-warning/5 rounded border border-warning/20">
                    Prestado a: <span className="font-medium">{receptorDe(prestamoActivo(item))}</span>
                  </div>
                )}

                {/* Botones de acción */}
                <div className="flex gap-2 pt-2 border-t border-border">
                  <Button
                    size="sm"
                    variant="secondary"
                    fullWidth
                    onClick={() => setDetailItem({ ...item, prestado: estaPrestado(item) })}
                  >
                    Ver
                  </Button>
                  <Button
                    size="sm"
                    variant={estaPrestado(item) ? 'ghost' : 'primary'}
                    fullWidth
                    onClick={() =>
                      estaPrestado(item) ? navigate('/prestamos') : setPrestamoItemId(item.id)
                    }
                  >
                    {estaPrestado(item) ? 'Devolver' : 'Prestar'}
                  </Button>
                </div>
              </div>
            </Card>
          ))}
        </div>
      ) : (
        // Empty state
        <div className="text-center py-16 px-4">
          <div className="flex justify-center mb-4">
            <div className="p-4 bg-accent/10 rounded-full">
              <Package className="w-12 h-12 text-accent" />
            </div>
          </div>
          <h3 className="text-xl font-semibold text-text-primary mb-2">
            {filter === 'TODOS'
              ? 'No tienes equipamiento'
              : filter === 'DISPONIBLE'
                ? 'No tienes equipamiento disponible'
                : 'No tienes equipamiento prestado'
            }
          </h3>
          <p className="text-text-secondary mb-6">
            Comienza agregando tu primer item de backline
          </p>
          <Button
            variant="primary"
            icon={Plus}
            onClick={() => setOpenItemForm(true)}
          >
            Añadir Item
          </Button>
        </div>
      ))}

      <ItemForm
        open={openItemForm}
        onClose={() => setOpenItemForm(false)}
        onSubmit={handleCreateItem}
        item={null}
        loading={savingItem}
      />

      <ItemDetailModal item={detailItem} onClose={() => setDetailItem(null)} />

      {prestamoItemId != null && (
        <PrestamoForm
          open
          onClose={handlePrestamoClose}
          initialItemId={prestamoItemId}
        />
      )}
    </div>
  );
};

export default Items;