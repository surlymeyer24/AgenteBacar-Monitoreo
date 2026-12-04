import { API_ORIGIN } from './config.js';
import { apiFetch } from './http.js';

const CONCILIACIONES_URL = `${API_ORIGIN}/api/conciliaciones`;

export async function fetchConciliaciones(params = {}) {
  const qs = new URLSearchParams();
  if (params.decision) qs.set('decision', params.decision);
  if (params.historicoCompleto) qs.set('historicoCompleto', 'true');
  if (params.limit != null) qs.set('limit', String(params.limit));
  if (params.offset != null) qs.set('offset', String(params.offset));
  const suffix = qs.toString() ? `?${qs}` : '';
  return apiFetch(`${CONCILIACIONES_URL}${suffix}`).then(res => {
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return res.json();
  });
}

export async function fetchConciliacionPendientesCount() {
  return apiFetch(`${CONCILIACIONES_URL}/pendientes/count`).then(res => {
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return res.json();
  });
}

export async function fetchConciliacion(id) {
  return apiFetch(`${CONCILIACIONES_URL}/${encodeURIComponent(id)}`).then(res => {
    if (res.status === 404) return null;
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return res.json();
  });
}

export async function confirmarConciliacion(id, body = {}) {
  return apiFetch(`${CONCILIACIONES_URL}/${encodeURIComponent(id)}/confirmar`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  }).then(res => {
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return res.json();
  });
}

export async function rechazarConciliacion(id, body = {}) {
  return apiFetch(`${CONCILIACIONES_URL}/${encodeURIComponent(id)}/rechazar`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  }).then(res => {
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return res.json();
  });
}

export async function posponerConciliacion(id) {
  return apiFetch(`${CONCILIACIONES_URL}/${encodeURIComponent(id)}/posponer`, {
    method: 'POST',
  }).then(res => {
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return res.json();
  });
}

export async function fetchStockSinAgente() {
  return apiFetch(`${CONCILIACIONES_URL}/stock-sin-agente`).then(res => {
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return res.json();
  });
}

export async function reprocesarMatchingAdmin(uuid) {
  return apiFetch(`${API_ORIGIN}/api/admin/migracion/conciliaciones/reprocesar/${encodeURIComponent(uuid)}`, {
    method: 'POST',
  }).then(res => {
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return res.json();
  });
}

async function errorDe(res, porDefecto) {
  const texto = await res.text().catch(() => '');
  try {
    const json = JSON.parse(texto);
    return new Error(json.error || json.message || porDefecto);
  } catch {
    return new Error(texto || porDefecto);
  }
}

/** Vincula el agente de una sugerencia «Sin vincular» a la ficha PC/NB elegida. */
export async function vincularConciliacion(id, codigo) {
  const res = await apiFetch(`${CONCILIACIONES_URL}/${encodeURIComponent(id)}/vincular`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ codigo }),
  });
  if (!res.ok) throw await errorDe(res, `HTTP ${res.status}`);
  return res.json();
}

/** Fichas PC/NB de stock_fichas activas y sin agente vinculado. */
export async function fetchFichasPcSinAgente() {
  const res = await apiFetch(`${API_ORIGIN}/api/stock/fichas-pc-sin-agente`);
  if (!res.ok) throw await errorDe(res, `HTTP ${res.status}`);
  return res.json();
}
