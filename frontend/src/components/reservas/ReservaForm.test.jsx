import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor, within, fireEvent } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import ReservaForm from './ReservaForm';
import { AuthContext } from '../../context/AuthContext';
import { LocalizationProvider } from '@mui/x-date-pickers/LocalizationProvider';
import { AdapterDateFns } from '@mui/x-date-pickers/AdapterDateFns';
import { es } from 'date-fns/locale';
import localService from '../../services/localService';
import bandaService from '../../services/bandaService';

// Mock services
vi.mock('../../services/localService');
vi.mock('../../services/bandaService');

const mockUser = {
  id: 1,
  nombre: 'Test',
  apellido: 'User',
  email: 'test@example.com'
};

const mockLocales = [
  { id: 1, nombre: 'Local 1', admin: mockUser, usuarioLocales: [] },
  { id: 2, nombre: 'Local 2', admin: { id: 9 }, usuarioLocales: [{ usuario: mockUser }] },
  { id: 3, nombre: 'Local Ajeno', admin: { id: 9 }, usuarioLocales: [] }
];

const mockBandas = [
  {
    id: 1,
    nombre: 'Banda 1',
    miembros: [{ id: 1, nombre: 'Test' }]
  },
  {
    id: 2,
    nombre: 'Banda 2',
    miembros: [{ id: 1, nombre: 'Test' }]
  }
];

const mockReserva = {
  id: 1,
  tipoEvento: 'ENSAYO',
  local: { id: 1, nombre: 'Local 1' },
  banda: null,
  fechaInicio: '2025-01-15T10:00:00',
  fechaFin: '2025-01-15T12:00:00',
  esReservaDiaCompleto: false,
  notas: 'Test notes'
};

const TestWrapper = ({ children }) => (
  <AuthContext.Provider value={{ user: mockUser, isAuthenticated: true, loading: false }}>
    <LocalizationProvider dateAdapter={AdapterDateFns} adapterLocale={es}>
      {children}
    </LocalizationProvider>
  </AuthContext.Provider>
);

// Los InputLabel del formulario no están asociados al Select (no hay labelId),
// así que getByLabelText no funciona: buscamos el combobox dentro del FormControl de la etiqueta.
const getSelect = (labelText) => {
  const label = screen.getByText(labelText, { selector: 'label' });
  return within(label.closest('.MuiFormControl-root')).getByRole('combobox');
};

describe('ReservaForm', () => {
  beforeEach(() => {
    localService.getAll.mockResolvedValue({ data: mockLocales });
    bandaService.getAll.mockResolvedValue({ data: mockBandas });
  });

  it('renders form with default values for new reserva', async () => {
    render(
      <TestWrapper>
        <ReservaForm
          open={true}
          onClose={vi.fn()}
          onSubmit={vi.fn()}
          reserva={null}
          loading={false}
        />
      </TestWrapper>
    );

    await waitFor(() => {
      expect(screen.getByText('Nueva Reserva')).toBeInTheDocument();
    });

    expect(getSelect('Tipo de Evento')).toBeInTheDocument();
  });

  it('renders form with existing reserva data for editing', async () => {
    render(
      <TestWrapper>
        <ReservaForm
          open={true}
          onClose={vi.fn()}
          onSubmit={vi.fn()}
          reserva={mockReserva}
          loading={false}
        />
      </TestWrapper>
    );

    await waitFor(() => {
      expect(screen.getByText('Editar Reserva')).toBeInTheDocument();
    });
  });

  it('shows local as required for ENSAYO', async () => {
    render(
      <TestWrapper>
        <ReservaForm
          open={true}
          onClose={vi.fn()}
          onSubmit={vi.fn()}
          reserva={null}
          loading={false}
        />
      </TestWrapper>
    );

    await waitFor(() => {
      const localField = getSelect('Local');
      expect(localField).toBeInTheDocument();
    });
  });

  it('solo ofrece los locales de los que se es miembro', async () => {
    const user = userEvent.setup();
    render(
      <TestWrapper>
        <ReservaForm open={true} onClose={vi.fn()} onSubmit={vi.fn()} reserva={null} loading={false} />
      </TestWrapper>
    );

    await waitFor(() => expect(getSelect('Local')).not.toHaveAttribute('aria-disabled', 'true'));
    await user.click(getSelect('Local'));

    const opciones = (await screen.findAllByRole('option')).map((o) => o.textContent);
    expect(opciones).toEqual(['Local 1', 'Local 2']);
  });

  // Los campos opcionales vacíos no pueden bloquear el envío
  it.each([
    ['un ensayo sin banda', null, { localId: 'Local 1' }, { local: { id: 1 } }],
    ['un show personal sin local ni banda', 'Show Personal', {}, {}],
  ])('permite enviar %s', async (_, tipo, seleccion, esperado) => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();
    render(
      <TestWrapper>
        <ReservaForm open={true} onClose={vi.fn()} onSubmit={onSubmit} reserva={null} loading={false} />
      </TestWrapper>
    );

    if (tipo) {
      await user.click(getSelect('Tipo de Evento'));
      await user.click(await screen.findByRole('option', { name: tipo }));
    }
    if (seleccion.localId) {
      await waitFor(() => expect(getSelect('Local')).not.toHaveAttribute('aria-disabled', 'true'));
      await user.click(getSelect('Local'));
      await user.click(await screen.findByRole('option', { name: seleccion.localId }));
    }
    fireEvent.change(screen.getByLabelText(/Fecha y hora de inicio/), { target: { value: '2030-07-02T10:00' } });
    fireEvent.change(screen.getByLabelText(/Fecha y hora de fin/), { target: { value: '2030-07-02T12:30' } });
    await user.click(screen.getByRole('button', { name: 'Crear Reserva' }));

    await waitFor(() => expect(onSubmit).toHaveBeenCalled());
    const enviado = onSubmit.mock.calls[0][0];
    expect(enviado.local).toEqual(esperado.local);
    expect(enviado).not.toHaveProperty('banda');
  });

  // El backend guarda la hora local sin zona: convertirla a UTC la desplazaría
  it('al guardar sin cambios conserva las horas de la reserva', async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();
    render(
      <TestWrapper>
        <ReservaForm open={true} onClose={vi.fn()} onSubmit={onSubmit} reserva={mockReserva} loading={false} />
      </TestWrapper>
    );

    await user.click(await screen.findByRole('button', { name: 'Actualizar' }));

    await waitFor(() => expect(onSubmit).toHaveBeenCalled());
    expect(onSubmit.mock.calls[0][0]).toMatchObject({
      fechaInicio: '2025-01-15T10:00:00',
      fechaFin: '2025-01-15T12:00:00',
    });
  });

  it('envía las horas tal como se escriben', async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();
    render(
      <TestWrapper>
        <ReservaForm open={true} onClose={vi.fn()} onSubmit={onSubmit} reserva={null} loading={false} />
      </TestWrapper>
    );

    // Un show personal no exige local ni banda
    await user.click(getSelect('Tipo de Evento'));
    await user.click(await screen.findByRole('option', { name: 'Show Personal' }));
    // En verano, para que una conversión a UTC se note también en Europa
    fireEvent.change(screen.getByLabelText(/Fecha y hora de inicio/), { target: { value: '2030-07-02T10:00' } });
    fireEvent.change(screen.getByLabelText(/Fecha y hora de fin/), { target: { value: '2030-07-02T12:30' } });
    await user.click(screen.getByRole('button', { name: 'Crear Reserva' }));

    await waitFor(() => expect(onSubmit).toHaveBeenCalled());
    expect(onSubmit.mock.calls[0][0]).toMatchObject({
      fechaInicio: '2030-07-02T10:00:00',
      fechaFin: '2030-07-02T12:30:00',
    });
  });

  it('shows banda as required for SHOW', async () => {
    const user = userEvent.setup();
    render(
      <TestWrapper>
        <ReservaForm
          open={true}
          onClose={vi.fn()}
          onSubmit={vi.fn()}
          reserva={null}
          loading={false}
        />
      </TestWrapper>
    );

    await waitFor(() => {
      expect(getSelect('Tipo de Evento')).toBeInTheDocument();
    });

    const tipoSelect = getSelect('Tipo de Evento');
    await user.click(tipoSelect);

    const showOption = await screen.findByText('Show de Banda');
    await user.click(showOption);

    await waitFor(() => {
      expect(screen.getByText(/Los shows se confirman automáticamente/i)).toBeInTheDocument();
    });
  });

  it('shows dia completo checkbox only for ENSAYO', async () => {
    const user = userEvent.setup();
    render(
      <TestWrapper>
        <ReservaForm
          open={true}
          onClose={vi.fn()}
          onSubmit={vi.fn()}
          reserva={null}
          loading={false}
        />
      </TestWrapper>
    );

    await waitFor(() => {
      expect(screen.getByText(/Reserva de día completo/i)).toBeInTheDocument();
    });

    const tipoSelect = getSelect('Tipo de Evento');
    await user.click(tipoSelect);

    const showOption = await screen.findByText('Show de Banda');
    await user.click(showOption);

    await waitFor(() => {
      expect(screen.queryByText(/Reserva de día completo/i)).not.toBeInTheDocument();
    });
  });

  it('calls onClose when cancel button is clicked', async () => {
    const user = userEvent.setup();
    const onClose = vi.fn();

    render(
      <TestWrapper>
        <ReservaForm
          open={true}
          onClose={onClose}
          onSubmit={vi.fn()}
          reserva={null}
          loading={false}
        />
      </TestWrapper>
    );

    await waitFor(() => {
      expect(screen.getByText('Cancelar')).toBeInTheDocument();
    });

    const cancelButton = screen.getByText('Cancelar');
    await user.click(cancelButton);

    expect(onClose).toHaveBeenCalledTimes(1);
  });

  it('loads locales and bandas when form opens', async () => {
    render(
      <TestWrapper>
        <ReservaForm
          open={true}
          onClose={vi.fn()}
          onSubmit={vi.fn()}
          reserva={null}
          loading={false}
        />
      </TestWrapper>
    );

    await waitFor(() => {
      expect(localService.getAll).toHaveBeenCalled();
      expect(bandaService.getAll).toHaveBeenCalled();
    });
  });

  it('disables tipo evento field when editing', async () => {
    render(
      <TestWrapper>
        <ReservaForm
          open={true}
          onClose={vi.fn()}
          onSubmit={vi.fn()}
          reserva={mockReserva}
          loading={false}
        />
      </TestWrapper>
    );

    await waitFor(() => {
      const tipoSelect = getSelect('Tipo de Evento');
      expect(tipoSelect).toHaveAttribute('aria-disabled', 'true');
    });
  });

  it('shows contextual alert for ENSAYO dia completo', async () => {
    const user = userEvent.setup();
    render(
      <TestWrapper>
        <ReservaForm
          open={true}
          onClose={vi.fn()}
          onSubmit={vi.fn()}
          reserva={null}
          loading={false}
        />
      </TestWrapper>
    );

    await waitFor(() => {
      expect(screen.getByLabelText(/Reserva de día completo/i)).toBeInTheDocument();
    });

    const checkbox = screen.getByLabelText(/Reserva de día completo/i);
    await user.click(checkbox);

    await waitFor(() => {
      expect(screen.getByText(/requieren la aprobación de todos los miembros del local/i)).toBeInTheDocument();
    });
  });

  it('shows success alert for SHOW tipo', async () => {
    const user = userEvent.setup();
    render(
      <TestWrapper>
        <ReservaForm
          open={true}
          onClose={vi.fn()}
          onSubmit={vi.fn()}
          reserva={null}
          loading={false}
        />
      </TestWrapper>
    );

    await waitFor(() => {
      expect(getSelect('Tipo de Evento')).toBeInTheDocument();
    });

    const tipoSelect = getSelect('Tipo de Evento');
    await user.click(tipoSelect);

    const showOption = await screen.findByText('Show de Banda');
    await user.click(showOption);

    await waitFor(() => {
      expect(screen.getByText(/Los shows se confirman automáticamente/i)).toBeInTheDocument();
    });
  });

  it('shows success alert for SHOW_PERSONAL tipo', async () => {
    const user = userEvent.setup();
    render(
      <TestWrapper>
        <ReservaForm
          open={true}
          onClose={vi.fn()}
          onSubmit={vi.fn()}
          reserva={null}
          loading={false}
        />
      </TestWrapper>
    );

    await waitFor(() => {
      expect(getSelect('Tipo de Evento')).toBeInTheDocument();
    });

    const tipoSelect = getSelect('Tipo de Evento');
    await user.click(tipoSelect);

    const showPersonalOption = await screen.findByText('Show Personal');
    await user.click(showPersonalOption);

    await waitFor(() => {
      expect(screen.getByText(/Los shows personales se confirman automáticamente/i)).toBeInTheDocument();
    });
  });
});
