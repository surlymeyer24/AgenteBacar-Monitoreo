import { esSyncActivo } from './syncActividad';

export const ZONA_HORARIO_DEFAULT = 'America/Argentina/Buenos_Aires';

export const DIAS_SEMANA = [
  { value: 1, label: 'Lun' },
  { value: 2, label: 'Mar' },
  { value: 3, label: 'Mié' },
  { value: 4, label: 'Jue' },
  { value: 5, label: 'Vie' },
  { value: 6, label: 'Sáb' },
  { value: 7, label: 'Dom' },
];

const WEEKDAY_TO_ISO = {
  Mon: 1,
  Tue: 2,
  Wed: 3,
  Thu: 4,
  Fri: 5,
  Sat: 6,
  Sun: 7,
};

function partesEnZona(date, zona) {
  const z = zona && String(zona).trim() ? String(zona).trim() : ZONA_HORARIO_DEFAULT;
  try {
    const parts = new Intl.DateTimeFormat('en-US', {
      timeZone: z,
      weekday: 'short',
      hour: '2-digit',
      minute: '2-digit',
      hourCycle: 'h23',
    }).formatToParts(date);
    const get = type => parts.find(p => p.type === type)?.value;
    const weekday = get('weekday');
    const hour = Number(get('hour'));
    const minute = Number(get('minute'));
    const dia = WEEKDAY_TO_ISO[weekday] ?? null;
    if (dia == null || !Number.isFinite(hour) || !Number.isFinite(minute)) return null;
    return { dia, minutos: hour * 60 + minute };
  } catch {
    return null;
  }
}

function parseHhMmToMinutes(raw) {
  if (raw == null || String(raw).trim() === '') return null;
  const m = String(raw).trim().match(/^([01]\d|2[0-3]):([0-5]\d)$/);
  if (!m) return null;
  return Number(m[1]) * 60 + Number(m[2]);
}

function normalizarModo(modo) {
  const m = String(modo ?? '').trim().toLowerCase();
  if (m === 'franja') return 'personalizado';
  return m;
}

function horaInicioDe(config) {
  return config?.horaInicio ?? config?.hora_inicio ?? config?.desde ?? null;
}

function horaFinDe(config) {
  return config?.horaFin ?? config?.hora_fin ?? config?.hasta ?? null;
}

/**
 * true si `ahora` cae en un día permitido y dentro de [horaInicio, horaFin).
 * Modo 24h / sin config / config inválida → true (nunca “fuera”).
 */
export function estaDentroDeHorario(config, ahora = new Date()) {
  if (!config || typeof config !== 'object') return true;
  const modo = normalizarModo(config.modo);
  if (modo === '24h' || modo === '') return true;
  if (modo !== 'personalizado') return true;

  const dias = Array.isArray(config.dias)
    ? config.dias.map(Number).filter(d => d >= 1 && d <= 7)
    : [];
  if (dias.length === 0) return true;

  const desdeMin = parseHhMmToMinutes(horaInicioDe(config));
  const hastaMin = parseHhMmToMinutes(horaFinDe(config));
  if (desdeMin == null || hastaMin == null) return true;
  if (desdeMin >= hastaMin) return true;

  const partes = partesEnZona(ahora instanceof Date ? ahora : new Date(ahora), config.zona);
  if (!partes) return true;
  if (!dias.includes(partes.dia)) return false;

  return partes.minutos >= desdeMin && partes.minutos < hastaMin;
}

/**
 * Alerta en vivo: prendida (sync activo) + modo personalizado + fuera de franja.
 * Sin config / 24h / sync no activo → false.
 */
export function estaFueraDeHorarioPrendida(pc, ahora = new Date()) {
  if (!pc) return false;
  if (!esSyncActivo(pc)) return false;
  const config = pc.horarioUso ?? pc.horario_uso;
  if (!config) return false;
  const modo = normalizarModo(config.modo);
  if (modo === '24h') return false;
  if (modo !== 'personalizado') return false;
  return !estaDentroDeHorario(config, ahora);
}

export function resumenHorarioUso(config) {
  if (!config) return 'Sin horario (trata como 24h)';
  const modo = normalizarModo(config.modo);
  if (modo === '24h') return '24 h (sin alerta por horario)';
  if (modo !== 'personalizado') return 'Sin horario (trata como 24h)';
  const dias = Array.isArray(config.dias) ? config.dias.map(Number) : [];
  const labels = DIAS_SEMANA.filter(d => dias.includes(d.value)).map(d => d.label);
  const diasTxt = labels.length ? labels.join('–') : '—';
  const ini = horaInicioDe(config) || '??';
  const fin = horaFinDe(config) || '??';
  return `${diasTxt} ${ini}–${fin}`;
}

/** PCs del listado con alerta en vivo (recalculable en cada render/refetch). */
export function filtrarFueraDeHorarioPrendidas(pcs, ahora = new Date()) {
  if (!Array.isArray(pcs)) return [];
  return pcs.filter(pc => estaFueraDeHorarioPrendida(pc, ahora));
}
