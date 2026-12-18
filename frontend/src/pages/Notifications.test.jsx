import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Routes, Route } from 'react-router-dom';
import Notifications from './Notifications';
import notificationService from '../services/notificationService';

vi.mock('../services/notificationService');

const aviso = (overrides) => ({
  id: 10,
  type: 'ITEM_OVERDUE',
  title: '⚠️ Item No Devuelto',
  message: "El item 'Micrófono Shure SM58' prestado a Carla López NO ha sido devuelto",
  actionUrl: '/prestamos/3',
  priority: 'URGENT',
  isRead: false,
  createdAt: new Date().toISOString(),
  ...overrides,
});

const renderNotifications = () =>
  render(
    <MemoryRouter initialEntries={['/notifications']}>
      <Routes>
        <Route path="/notifications" element={<Notifications />} />
        <Route path="/prestamos" element={<div>Página de préstamos</div>} />
        <Route path="/reservas" element={<div>Página de reservas</div>} />
      </Routes>
    </MemoryRouter>
  );

describe('Notifications', () => {
  beforeEach(() => {
    vi.resetAllMocks();
    localStorage.setItem('local407_user', JSON.stringify({ id: 1 }));
    notificationService.markAsRead.mockResolvedValue();
  });

  it('al pulsar un aviso de préstamo lo marca como leído y abre la página de préstamos', async () => {
    const user = userEvent.setup();
    notificationService.getAll.mockResolvedValue([aviso()]);
    renderNotifications();

    await user.click(await screen.findByText('⚠️ Item No Devuelto'));

    expect(notificationService.markAsRead).toHaveBeenCalledWith(10, 1);
    expect(await screen.findByText('Página de préstamos')).toBeInTheDocument();
  });

  it('un enlace a una reserva lleva a la página de reservas', async () => {
    const user = userEvent.setup();
    notificationService.getAll.mockResolvedValue([
      aviso({ id: 11, title: 'Ensayo mañana', actionUrl: '/reservas/5', isRead: true }),
    ]);
    renderNotifications();

    await user.click(await screen.findByText('Ensayo mañana'));

    expect(await screen.findByText('Página de reservas')).toBeInTheDocument();
    // Ya estaba leído: no se vuelve a marcar
    expect(notificationService.markAsRead).not.toHaveBeenCalled();
  });

  it('un enlace sin página (como /pagos) solo marca el aviso como leído', async () => {
    const user = userEvent.setup();
    notificationService.getAll.mockResolvedValue([
      aviso({ id: 12, title: 'Pago de la cuota', actionUrl: '/pagos' }),
    ]);
    renderNotifications();

    await user.click(await screen.findByText('Pago de la cuota'));

    await waitFor(() => expect(notificationService.markAsRead).toHaveBeenCalledWith(12, 1));
    expect(screen.getByText('Pago de la cuota')).toBeInTheDocument();
  });

  it('borrar un aviso no lo abre', async () => {
    const user = userEvent.setup();
    notificationService.getAll.mockResolvedValue([aviso({ isRead: true })]);
    notificationService.delete.mockResolvedValue();
    renderNotifications();

    await screen.findByText('⚠️ Item No Devuelto');
    await user.click(screen.getByTitle('Eliminar'));

    await waitFor(() => expect(notificationService.delete).toHaveBeenCalledWith(10, 1));
    expect(screen.queryByText('Página de préstamos')).not.toBeInTheDocument();
  });
});
