import { useCallback, useEffect, useState } from 'react';
import { fetchCatalogo } from '../api/catalogoApi';
import { TIPOS_STOCK, labelTipoStock } from '../constants/tiposStock';
import { codigoCatalogoDesdeValor } from '../constants/ubicaciones';

const FALLBACK_TIPOS_STOCK = TIPOS_STOCK.map((codigo, i) => ({
  codigo,
  label: labelTipoStock(codigo),
  activo: true,
  orden: i + 1,
}));

export function useCatalogo(catalogoId, { incluirInactivos = false } = {}) {
  const [items, setItems] = useState([]);
  const [cargando, setCargando] = useState(true);
  const [error, setError] = useState(null);

  useEffect(() => {
    let cancelado = false;
    setCargando(true);
    setError(null);

    fetchCatalogo(catalogoId, incluirInactivos)
      .then(data => {
        if (!cancelado) setItems(data);
      })
      .catch(err => {
        if (!cancelado) {
          setError(err.message);
          if (catalogoId === 'tipos_stock') {
            setItems(FALLBACK_TIPOS_STOCK);
          }
        }
      })
      .finally(() => {
        if (!cancelado) setCargando(false);
      });

    return () => { cancelado = true; };
  }, [catalogoId, incluirInactivos]);

  return { items, cargando, error };
}

/**
 * Busca el label de un catálogo para un valor de enum Java (UPPERCASE).
 * Convierte a lowercase para matchear el codigo del catálogo.
 * Fallback: reemplaza _ por espacio.
 */
export function labelDeCatalogo(items, valor) {
  if (!valor) return '—';
  const codigo = codigoCatalogoDesdeValor(valor);
  const item = items.find(i => String(i.codigo).toLowerCase() === codigo);
  return item ? item.label : String(valor).replace(/_/g, ' ');
}

/** Catálogo ubicaciones_computadora + helper de label para pantallas de PC. */
export function useLabelUbicacionComputadora() {
  const { items, cargando, error } = useCatalogo('ubicaciones_computadora');
  const labelUbicacionPc = useCallback(
    valor => labelDeCatalogo(items, valor),
    [items],
  );
  return { items, cargando, error, labelUbicacion: labelUbicacionPc };
}

/**
 * Construye opciones {value, label} para selects de enums Java.
 * El value es el codigo en UPPERCASE (como lo almacena Firestore).
 */
export function opcionesEnumCatalogo(items) {
  return items.map(i => ({ value: i.codigo.toUpperCase(), label: i.label }));
}

/**
 * Construye un mapa {ENUM_KEY: 'Label', ...} desde items del catálogo.
 * Drop-in replacement para constantes tipo ESTADO_OPERATIVO_LABELS.
 */
export function labelsEnumCatalogo(items) {
  const map = {};
  for (const item of items) {
    map[item.codigo.toUpperCase()] = item.label;
  }
  return map;
}

/**
 * Opciones para catálogos de texto libre (sin enum Java).
 * El label es el value que se almacena en Firestore.
 */
export function opcionesTextoLibre(items) {
  return items.map(i => ({ value: i.label, label: i.label }));
}

/**
 * Resuelve un valor crudo (código, label o alias) al `codigo` del catálogo.
 * Si no hay match, devuelve el raw exacto (para opción legacy en el select).
 */
export function resolverCodigoCatalogo(items, raw) {
  if (raw == null || String(raw).trim() === '') return '';
  const rawTrim = String(raw).trim();
  const norm = (s) =>
    String(s)
      .normalize('NFD')
      .replace(/\p{M}/gu, '')
      .toLowerCase()
      .trim()
      .replace(/[\s-]+/g, '_');
  const rawNorm = norm(rawTrim);

  const lista = Array.isArray(items) ? items : [];
  for (const item of lista) {
    if (!item) continue;
    if (norm(item.codigo) === rawNorm || norm(item.label) === rawNorm) {
      return item.codigo;
    }
  }
  // Alias histórico DEPOSITO / Depósito → codigo deposito del catálogo
  if (rawNorm === 'deposito') {
    const dep = lista.find((i) => norm(i?.codigo) === 'deposito');
    if (dep) return dep.codigo;
  }
  return rawTrim;
}

/**
 * Opciones de catálogo; si el valor actual no está, agrega opción con codigo === raw exacto
 * (no lowercased) para que el select muestre el legacy sin caer en la primera opción.
 */
export function opcionesCatalogo(items, valorActual) {
  const actual = (valorActual ?? '').trim();
  if (!actual) return items;

  const existe = items.some(
    (it) => it.codigo === actual || String(it.codigo).toLowerCase() === actual.toLowerCase(),
  );
  if (existe) return items;

  return [
    ...items,
    { codigo: actual, label: actual, activo: false, orden: 9999 },
  ];
}
