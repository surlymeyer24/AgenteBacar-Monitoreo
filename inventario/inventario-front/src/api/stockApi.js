import { API_ORIGIN } from './config';
import { apiFetch } from './http';

function mensajeErrorApi(errorText, fallback) {
  if (!errorText) return fallback;
  try {
    const parsed = JSON.parse(errorText);
    if (parsed?.error && typeof parsed.error === 'string') return parsed.error;
  } catch {
    /* texto plano */
  }
  return errorText;
}

export async function fetchUnidadesStock() {
  const res = await apiFetch(`${API_ORIGIN}/api/stock/unidades`);
  if (!res.ok) {
    throw new Error(`Error ${res.status}: no se pudieron cargar las unidades de stock`);
  }
  return res.json();
}

export async function fetchUnidadStock(codigo) {
  const res = await apiFetch(`${API_ORIGIN}/api/stock/unidades/${encodeURIComponent(codigo)}`);
  if (!res.ok) {
    throw new Error(`Error ${res.status}: no se encontró la unidad ${codigo}`);
  }
  return res.json();
}

export async function altaUnidadStock(data) {
  const res = await apiFetch(`${API_ORIGIN}/api/stock/unidades`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(data),
  });
  if (!res.ok) {
    const errorText = await res.text();
    throw new Error(mensajeErrorApi(errorText, `Error ${res.status}: no se pudo dar de alta la unidad`));
  }
  return res.json();
}

export async function modificarUnidadStock(codigo, data) {
  const res = await apiFetch(`${API_ORIGIN}/api/stock/unidades/${encodeURIComponent(codigo)}`, {
    method: 'PATCH',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(data),
  });
  if (!res.ok) {
    const errorText = await res.text();
    throw new Error(mensajeErrorApi(errorText, `Error ${res.status}: no se pudo modificar la unidad ${codigo}`));
  }
  return res.json();
}

export async function bajaUnidadStock(codigo, motivo) {
  const res = await apiFetch(`${API_ORIGIN}/api/stock/unidades/${encodeURIComponent(codigo)}/baja`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ motivo }),
  });
  if (!res.ok) {
    const errorText = await res.text();
    throw new Error(errorText || `Error ${res.status}: no se pudo dar de baja la unidad ${codigo}`);
  }
  return res.json();
}

export async function asignarUnidadStock(codigo, { asignacionTipo, responsable, area, motivo, cantidad }) {
  const res = await apiFetch(`${API_ORIGIN}/api/stock/unidades/${encodeURIComponent(codigo)}/asignar`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ asignacionTipo, responsable, area, motivo, cantidad }),
  });
  if (!res.ok) {
    const errorText = await res.text();
    throw new Error(errorText || `Error ${res.status}: no se pudo asignar la unidad ${codigo}`);
  }
  return res.json();
}

export async function devolverUnidadStock(codigo, { motivo, cantidad } = {}) {
  const res = await apiFetch(`${API_ORIGIN}/api/stock/unidades/${encodeURIComponent(codigo)}/devolver`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ motivo, cantidad }),
  });
  if (!res.ok) {
    const errorText = await res.text();
    throw new Error(errorText || `Error ${res.status}: no se pudo devolver la unidad ${codigo}`);
  }
  return res.json();
}

export async function reactivarUnidadStock(codigo) {
  const res = await apiFetch(`${API_ORIGIN}/api/stock/unidades/${encodeURIComponent(codigo)}/reactivar`, {
    method: 'POST',
  });
  if (!res.ok) {
    const errorText = await res.text();
    throw new Error(errorText || `Error ${res.status}: no se pudo reactivar la unidad ${codigo}`);
  }
  return res.json();
}

export async function fetchAsignacionesStock() {
  const res = await apiFetch(`${API_ORIGIN}/api/stock/asignaciones`);
  if (!res.ok) {
    throw new Error(`Error ${res.status}: no se pudieron cargar las asignaciones`);
  }
  return res.json();
}

export async function fetchHistorialMovimientos(codigo) {
  const res = await apiFetch(`${API_ORIGIN}/api/stock/asignaciones/${encodeURIComponent(codigo)}/historial`);
  if (!res.ok) {
    throw new Error(`Error ${res.status}: no se pudo cargar el historial de la unidad ${codigo}`);
  }
  return res.json();
}

/** PCs con agente que no están en ninguna ficha de stock («Detectadas sin ingresar»). */
export async function fetchPcsSinFicha() {
  const res = await apiFetch(`${API_ORIGIN}/api/stock/pcs-sin-ficha`);
  if (!res.ok) {
    const errorText = await res.text();
    throw new Error(mensajeErrorApi(errorText, `Error ${res.status}: no se pudieron cargar las PCs sin ficha`));
  }
  return res.json();
}

/** Da código y ficha de stock a una PC con agente. estado: EN_DEPOSITO | ASIGNADA. */
export async function registrarPcEnStock(uuid, estado) {
  const res = await apiFetch(`${API_ORIGIN}/api/stock/pcs/${encodeURIComponent(uuid)}/registrar`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ estado }),
  });
  if (!res.ok) {
    const errorText = await res.text();
    throw new Error(mensajeErrorApi(errorText, `Error ${res.status}: no se pudo registrar la PC en stock`));
  }
  return res.json();
}

/** La PC detectada es un registro viejo de la máquina que ya tiene la ficha `codigo` (no copia datos). */
export async function marcarRegistroViejo(uuid, codigo) {
  const res = await apiFetch(`${API_ORIGIN}/api/stock/pcs/${encodeURIComponent(uuid)}/registro-viejo`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ codigo }),
  });
  if (!res.ok) {
    const errorText = await res.text();
    throw new Error(mensajeErrorApi(errorText, `Error ${res.status}: no se pudo marcar el registro viejo`));
  }
  return res.json();
}
