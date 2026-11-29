const estilos = {
  error: 'bg-error/10 border-error/20 text-error',
  success: 'bg-success/10 border-success/20 text-success',
};

const Alerta = ({ tipo = 'error', children }) => {
  if (!children) return null;

  return (
    <div
      role={tipo === 'error' ? 'alert' : 'status'}
      className={`p-4 border rounded-lg text-sm ${estilos[tipo]}`}
    >
      {children}
    </div>
  );
};

export default Alerta;
