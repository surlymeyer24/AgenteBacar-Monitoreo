import { useEffect, useState } from 'react';
import { Eye, EyeOff, Lock } from 'lucide-react';

const OCULTAR_TRAS_MS = 15000;

/**
 * Contraseña enmascarada. La API nunca la envía en los listados/detalle: solo informa `tienePassword`.
 * `onRevelar` (async, devuelve la contraseña) se pasa únicamente si el usuario es administrador;
 * sin él no hay botón de revelar. Al revelar se oculta sola a los 15 s.
 */
export function CredentialsDisplay({ label = 'Contraseña', tienePassword, onRevelar }) {
  const [valor, setValor] = useState(null);
  const [cargando, setCargando] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    if (valor == null) return undefined;
    const t = setTimeout(() => setValor(null), OCULTAR_TRAS_MS);
    return () => clearTimeout(t);
  }, [valor]);

  const alternar = async () => {
    if (valor != null) {
      setValor(null);
      return;
    }
    setError('');
    setCargando(true);
    try {
      const cred = await onRevelar();
      if (cred?.descifrable === false) {
        setError('No se pudo descifrar: la clave de cifrado cambió o el dato está dañado');
        return;
      }
      setValor(cred?.password ?? '');
    } catch (e) {
      setError(e?.message || 'No se pudo obtener la contraseña');
    } finally {
      setCargando(false);
    }
  };

  return (
    <div className="space-y-1">
      <dt className="flex items-center gap-1.5 text-slate-500 text-sm">
        <Lock className="w-3.5 h-3.5" />
        {label}
      </dt>
      <dd className="flex items-center gap-2">
        {tienePassword ? (
          <>
            <span className="font-mono text-sm text-slate-800">
              {valor != null ? valor : '••••••••'}
            </span>
            {onRevelar && (
              <button
                type="button"
                onClick={alternar}
                disabled={cargando}
                className="p-1 rounded hover:bg-slate-100 text-slate-500 disabled:opacity-50"
                title={valor != null ? 'Ocultar' : 'Revelar (solo administrador)'}
              >
                {valor != null ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
              </button>
            )}
            {error && <span className="text-xs text-red-600">{error}</span>}
          </>
        ) : (
          <span className="text-slate-400">—</span>
        )}
      </dd>
    </div>
  );
}

/** Input de credencial para formularios. */
export function CredentialsInput({ id, name, label, value, onChange, placeholder }) {
  const [visible, setVisible] = useState(false);

  return (
    <div className="space-y-1">
      <label htmlFor={id} className="flex items-center gap-1.5 text-slate-600 uppercase text-xs tracking-wider font-bold">
        <Lock className="w-3 h-3" />
        {label}
      </label>
      <div className="relative">
        <input
          id={id}
          name={name}
          type={visible ? 'text' : 'password'}
          value={value || ''}
          onChange={onChange}
          placeholder={placeholder}
          autoComplete="off"
          className="w-full p-2.5 pr-10 border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-blue-600 bg-slate-50 text-slate-800 font-semibold text-sm"
        />
        <button
          type="button"
          onClick={() => setVisible(v => !v)}
          className="absolute right-2 top-1/2 -translate-y-1/2 p-1 text-slate-400 hover:text-slate-600"
          tabIndex={-1}
        >
          {visible ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
        </button>
      </div>
    </div>
  );
}
