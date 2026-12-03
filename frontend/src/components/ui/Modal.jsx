import { X } from 'lucide-react';

const Modal = ({ titulo, onClose, children }) => (
  <div className="fixed inset-0 z-[60] overflow-y-auto">
    <div className="fixed inset-0 bg-black/50" onClick={onClose} />

    <div className="flex min-h-full items-center justify-center p-4">
      <div
        role="dialog"
        aria-modal="true"
        aria-label={titulo}
        className="relative w-full max-w-lg bg-card-bg rounded-xl shadow-xl animate-fade-in"
      >
        <div className="flex items-center justify-between gap-4 p-6 border-b border-border">
          <h2 className="text-xl font-semibold text-text-primary">{titulo}</h2>
          <button
            type="button"
            onClick={onClose}
            aria-label="Cerrar"
            className="p-2 hover:bg-hover rounded-lg transition-colors"
          >
            <X className="w-5 h-5 text-text-secondary" />
          </button>
        </div>
        <div className="p-6 space-y-6">{children}</div>
      </div>
    </div>
  </div>
);

export default Modal;
