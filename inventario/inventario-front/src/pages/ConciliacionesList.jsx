import { useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import {
  fetchConciliaciones,
  fetchStockSinAgente,
  confirmarConciliacion,
  rechazarConciliacion,
  posponerConciliacion,
  vincularConciliacion,
  fetchFichasPcSinAgente,
} from '../api/conciliacionApi';
import { fetchPcsSinFicha, registrarPcEnStock, marcarRegistroViejo } from '../api/stockApi';
import { useStockUnidades } from '../hooks/useQueries';
import {
  StudioLoading,
  StudioError,
} from '../components/studio/StudioUi';
import { ModuleHeader, TabsCard } from '../components/layout';
import FriendlySelect from '../components/FriendlySelect';
import { GitCompare, Monitor, Package, Check, X, Clock, Link2, PlusCircle, History } from 'lucide-react';

const SCORE_BADGE = (score) => {
  if (score >= 70) return 'bg-emerald-100 text-emerald-800 border-emerald-200';
  if (score >= 40) return 'bg-amber-100 text-amber-800 border-amber-200';
  return 'bg-slate-100 text-slate-600 border-slate-200';
};

function fmtFecha(iso) {
  if (!iso) return '—';
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? iso : d.toLocaleString('es-AR', { dateStyle: 'short', timeStyle: 'short' });
}

function etiquetaCandidato(item) {
  return item.stockHostname || item.candidatoStockUuid || 'ficha';
}

function tituloSugerencia(item) {
  if (item.origen === 'IDENTIDAD_DUDOSA') {
    return `¿Unir a ${etiquetaCandidato(item)}?`;
  }
  return '¿Es la misma máquina?';
}

function SugerenciaCard({ item, onAccion, procesando }) {
  const esIdentidad = item.origen === 'IDENTIDAD_DUDOSA';
  return (
    <div className="bg-white border border-slate-200 rounded-xl shadow-sm overflow-hidden">
      <div className="px-4 py-3 border-b border-slate-100 bg-slate-50 flex items-center justify-between gap-3">
        <div className="flex items-center gap-2 min-w-0">
          <GitCompare className="w-4 h-4 text-indigo-600 shrink-0" />
          <span className="font-bold text-sm text-slate-900 truncate">{tituloSugerencia(item)}</span>
        </div>
        <span className={`px-2 py-0.5 rounded-full text-xs font-bold border ${SCORE_BADGE(item.score)}`}>
          {esIdentidad ? 'Identidad' : `Score ${item.score}`}
        </span>
      </div>

      <div className="grid md:grid-cols-2 divide-y md:divide-y-0 md:divide-x divide-slate-100">
        <div className="p-4 space-y-2">
          <div className="text-[10px] font-bold uppercase tracking-wide text-slate-500">Agente reportó</div>
          <div className="font-semibold text-slate-900">{item.agenteHostname || item.agenteUuid}</div>
          <div className="text-sm text-slate-600">{item.agenteResumen || '—'}</div>
        </div>
        <div className="p-4 space-y-2">
          <div className="text-[10px] font-bold uppercase tracking-wide text-slate-500">
            {esIdentidad ? '¿Unir a esta ficha?' : 'Stock declarado'}
          </div>
          <div className="font-semibold text-slate-900">{etiquetaCandidato(item)}</div>
          <div className="text-sm text-slate-600">{item.stockResumen || '—'}</div>
        </div>
      </div>

      {(item.camposCoincidentes?.length > 0 || item.notasMatch?.length > 0) && (
        <div className="px-4 py-2 bg-slate-50 border-t border-slate-100 text-xs text-slate-600 space-y-1">
          {item.camposCoincidentes?.length > 0 && (
            <div>Coinciden: {item.camposCoincidentes.join(', ')}</div>
          )}
          {item.notasMatch?.map((n, i) => (
            <div key={i} className="text-amber-700 italic">{n}</div>
          ))}
        </div>
      )}

      <div className="px-4 py-3 border-t border-slate-100 flex flex-wrap gap-2 items-center justify-between">
        <span className="text-xs text-slate-400">{fmtFecha(item.fecha)}</span>
        <div className="flex flex-wrap gap-2">
          <button
            type="button"
            disabled={procesando}
            onClick={() => onAccion('confirmar', item.id)}
            className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-bold disabled:opacity-50"
          >
            <Check className="w-3.5 h-3.5" /> {esIdentidad ? 'Unir' : 'Confirmar'}
          </button>
          <button
            type="button"
            disabled={procesando}
            onClick={() => onAccion('rechazar', item.id)}
            className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg bg-red-600 hover:bg-red-700 text-white text-xs font-bold disabled:opacity-50"
          >
            <X className="w-3.5 h-3.5" /> Rechazar
          </button>
          <button
            type="button"
            disabled={procesando}
            onClick={() => onAccion('posponer', item.id)}
            className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg bg-slate-200 hover:bg-slate-300 text-slate-800 text-xs font-bold disabled:opacity-50"
          >
            <Clock className="w-3.5 h-3.5" /> Posponer
          </button>
        </div>
      </div>
    </div>
  );
}

function SinVincularCard({ item, fichas, onVincular, onRechazar, procesando }) {
  const [codigo, setCodigo] = useState('');
  return (
    <div className="bg-white border border-slate-200 rounded-xl shadow-sm overflow-hidden">
      <div className="px-4 py-3 border-b border-slate-100 bg-slate-50 flex items-center gap-2">
        <Link2 className="w-4 h-4 text-indigo-600 shrink-0" />
        <span className="font-bold text-sm text-slate-900 truncate">
          Agente nuevo: {item.agenteHostname || item.agenteUuid}
        </span>
      </div>
      <div className="p-4 space-y-3">
        <div className="text-sm text-slate-600">{item.agenteResumen || '—'}</div>
        <label className="block text-[10px] font-bold uppercase tracking-wide text-slate-500">
          Ficha de stock (PC/NB sin agente)
        </label>
        <select
          value={codigo}
          onChange={(e) => setCodigo(e.target.value)}
          disabled={procesando}
          className="w-full md:w-2/3 border border-slate-300 rounded-lg px-3 py-2 text-sm"
        >
          <option value="">Elegí una ficha…</option>
          {fichas.map((f) => (
            <option key={f.codigo} value={f.codigo}>
              {[f.codigo, f.descripcionCompleta, [f.marca, f.modelo].filter(Boolean).join(' '),
                f.responsableNombre].filter(Boolean).join(' · ')}
            </option>
          ))}
        </select>
        {fichas.length === 0 && (
          <p className="text-xs text-amber-700">No hay fichas PC/NB libres para vincular.</p>
        )}
      </div>
      <div className="px-4 py-3 border-t border-slate-100 flex flex-wrap gap-2 items-center justify-between">
        <span className="text-xs text-slate-400">{fmtFecha(item.fecha)}</span>
        <div className="flex flex-wrap gap-2">
          <button
            type="button"
            disabled={procesando || !codigo}
            onClick={() => onVincular(item.id, codigo)}
            className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-bold disabled:opacity-50"
          >
            <Check className="w-3.5 h-3.5" /> Vincular
          </button>
          <button
            type="button"
            disabled={procesando}
            onClick={() => onRechazar(item.id)}
            className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg bg-slate-200 hover:bg-slate-300 text-slate-800 text-xs font-bold disabled:opacity-50"
          >
            <X className="w-3.5 h-3.5" /> Descartar
          </button>
        </div>
      </div>
    </div>
  );
}

/** Fichas PC/NB activas con una PC detrás: candidatas para «Registro viejo de…». */
function esFichaPcConPc(u) {
  if (!u?.computadoraRef) return false;
  const estado = (u.estadoDeposito || '').toUpperCase();
  if (estado.includes('BAJA') || estado.includes('REEMPLAZ')) return false;
  const tipo = (u.tipo || '').toLowerCase();
  return ['desktop', 'notebook', 'pc', 'laptop', 'computadora'].includes(tipo) || /^(PC|NB)-\d+$/i.test(u.codigo || '');
}

function DetectadaRow({ pc, fichasConPc, onRegistrar, onRegistroViejo, procesando }) {
  const [estado, setEstado] = useState('ASIGNADA');
  const [codigoViejo, setCodigoViejo] = useState('');
  const opciones = fichasConPc.filter((f) => f.computadoraRef !== pc.uuid);
  return (
    <tr className="border-t border-slate-100">
      <td className="px-3 py-2">
        <Link to={`/computadoras/${pc.uuid}`} className="font-semibold text-indigo-700 hover:underline">
          {pc.hostname || pc.uuid}
        </Link>
      </td>
      <td className="px-3 py-2 text-slate-600">{pc.tipoEquipo || '—'}</td>
      <td className="px-3 py-2 text-slate-600">{pc.responsableInventario || pc.usuarioActual || '—'}</td>
      <td className="px-3 py-2 text-slate-600">{pc.codigoInterno || '—'}</td>
      <td className="px-3 py-2">
        <div className="flex items-center gap-2 justify-end">
          <select
            value={estado}
            onChange={(e) => setEstado(e.target.value)}
            disabled={procesando}
            className="border border-slate-300 rounded-lg px-2 py-1 text-xs"
          >
            <option value="ASIGNADA">Asignada</option>
            <option value="EN_DEPOSITO">En depósito</option>
          </select>
          <button
            type="button"
            disabled={procesando}
            onClick={() => onRegistrar(pc, estado)}
            className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-bold disabled:opacity-50"
          >
            <PlusCircle className="w-3.5 h-3.5" /> Dar código
          </button>
        </div>
        <div className="flex items-center gap-2 justify-end mt-1.5">
          <div title="Esta PC es un registro anterior de una máquina que ya tiene ficha" className="w-[260px]">
            <FriendlySelect
              value={codigoViejo}
              onChange={setCodigoViejo}
              disabled={procesando}
              placeholder="Registro viejo de…"
              searchable
              menuMinWidth={380}
              searchPlaceholder="Buscar código, hostname o responsable…"
              options={opciones.map((f) => ({
                value: f.codigo,
                label: [f.codigo, f.hostname, f.responsableNombre].filter(Boolean).join(' · '),
              }))}
            />
          </div>
          <button
            type="button"
            disabled={procesando || !codigoViejo}
            onClick={() => onRegistroViejo(pc, codigoViejo)}
            className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg bg-slate-200 hover:bg-slate-300 text-slate-800 text-xs font-bold disabled:opacity-50"
          >
            <History className="w-3.5 h-3.5" /> Unificar
          </button>
        </div>
      </td>
    </tr>
  );
}

export default function ConciliacionesList() {
  const queryClient = useQueryClient();
  const [tab, setTab] = useState('pendientes');
  const [procesandoId, setProcesandoId] = useState(null);
  const [errorAccion, setErrorAccion] = useState(null);

  const { data: pendientesData, isLoading: cargandoPendientes, error: errorPendientes } = useQuery({
    queryKey: ['conciliaciones', 'PENDIENTE'],
    queryFn: () => fetchConciliaciones({ decision: 'PENDIENTE', limit: 50 }),
    refetchInterval: 120000,
  });

  const { data: stockSinAgente = [], isLoading: cargandoStock } = useQuery({
    queryKey: ['conciliaciones', 'stock-sin-agente'],
    queryFn: fetchStockSinAgente,
    enabled: tab === 'stock',
  });

  const { data: fichasLibres = [] } = useQuery({
    queryKey: ['stock', 'fichas-pc-sin-agente'],
    queryFn: fetchFichasPcSinAgente,
    enabled: tab === 'sin-vincular',
  });

  const { data: pcsSinFicha = [], isLoading: cargandoDetectadas, error: errorDetectadas } = useQuery({
    queryKey: ['stock', 'pcs-sin-ficha'],
    queryFn: fetchPcsSinFicha,
    enabled: tab === 'detectadas',
  });
  const { data: unidadesStock = [] } = useStockUnidades({ enabled: tab === 'detectadas' });
  const fichasConPc = useMemo(() => unidadesStock.filter(esFichaPcConPc), [unidadesStock]);

  async function invalidarTodo() {
    await Promise.all([
      queryClient.invalidateQueries({ queryKey: ['conciliaciones'] }),
      queryClient.invalidateQueries({ queryKey: ['stock'] }),
    ]);
  }

  async function onVincular(id, codigo) {
    if (!window.confirm(`¿Vincular este agente a la ficha ${codigo}?`)) return;
    setProcesandoId(id);
    setErrorAccion(null);
    try {
      await vincularConciliacion(id, codigo);
      await invalidarTodo();
    } catch (e) {
      setErrorAccion(e.message || 'No se pudo vincular');
    } finally {
      setProcesandoId(null);
    }
  }

  async function onRegistrar(pc, estado) {
    const etiqueta = estado === 'ASIGNADA' ? 'asignada' : 'en depósito';
    if (!window.confirm(`¿Dar código de stock a ${pc.hostname || pc.uuid} como ${etiqueta}?`)) return;
    setProcesandoId(pc.uuid);
    setErrorAccion(null);
    try {
      await registrarPcEnStock(pc.uuid, estado);
      await invalidarTodo();
    } catch (e) {
      setErrorAccion(e.message || 'No se pudo registrar la PC');
    } finally {
      setProcesandoId(null);
    }
  }

  async function onRegistroViejo(pc, codigo) {
    const nombre = pc.hostname || pc.uuid;
    if (!window.confirm(`¿Marcar ${nombre} como registro viejo de ${codigo}? No se copia ningún dato: ${nombre} sale de esta lista y queda enlazada a la PC de ${codigo}.`)) return;
    setProcesandoId(pc.uuid);
    setErrorAccion(null);
    try {
      await marcarRegistroViejo(pc.uuid, codigo);
      await invalidarTodo();
    } catch (e) {
      setErrorAccion(e.message || 'No se pudo marcar el registro viejo');
    } finally {
      setProcesandoId(null);
    }
  }

  async function onAccion(tipo, id) {
    if (!window.confirm(tipo === 'confirmar'
      ? '¿Unir el reporte del agente a esta ficha? Se conserva el historial y el código interno de la ficha destino.'
      : tipo === 'rechazar'
        ? '¿Rechazar esta sugerencia de vinculación?'
        : '¿Posponer esta sugerencia?')) {
      return;
    }
    setProcesandoId(id);
    setErrorAccion(null);
    try {
      if (tipo === 'confirmar') await confirmarConciliacion(id, {});
      else if (tipo === 'rechazar') await rechazarConciliacion(id, {});
      else await posponerConciliacion(id);
      await queryClient.invalidateQueries({ queryKey: ['conciliaciones'] });
    } catch (e) {
      setErrorAccion(e.message || 'No se pudo completar la acción');
    } finally {
      setProcesandoId(null);
    }
  }

  const todasPendientes = pendientesData?.items ?? [];
  const sinVincular = todasPendientes.filter((i) => i.origen === 'SIN_VINCULAR');
  const pendientes = todasPendientes.filter((i) => i.origen !== 'SIN_VINCULAR');

  return (
    <div className="flex flex-col space-y-4 pb-6 w-full" id="modulo-conciliaciones">
      <ModuleHeader
        title="Conciliaciones stock ↔ agente"
        badge={`${pendientesData?.total ?? pendientes.length} pendientes`}
        description="Sugerencias de vinculación (stock/baseline) y conflictos de identidad («¿Unir a PC-5 / NB-x?»)."
      />

      <TabsCard
        tabs={[
          {
            key: 'pendientes',
            label: 'Pendientes',
            count: pendientes.length,
          },
          {
            key: 'sin-vincular',
            label: 'Sin vincular',
            count: sinVincular.length || undefined,
          },
          {
            key: 'detectadas',
            label: 'Detectadas sin ingresar',
            count: pcsSinFicha.length || undefined,
          },
          {
            key: 'stock',
            label: 'Stock sin agente',
            count: stockSinAgente.length || undefined,
          },
        ]}
        activeTab={tab}
        onChange={setTab}
      >
        <div className="p-4 space-y-4">
          {errorAccion && (
            <div className="p-3 rounded-lg bg-red-50 text-red-700 text-sm border border-red-200">
              {errorAccion}
            </div>
          )}

          {tab === 'pendientes' && (
            <>
              {cargandoPendientes && <StudioLoading />}
              {errorPendientes && <StudioError message={errorPendientes.message} />}
              {!cargandoPendientes && !errorPendientes && pendientes.length === 0 && (
                <p className="text-slate-500 text-sm py-8 text-center">
                  No hay sugerencias pendientes de confirmación.
                </p>
              )}
              <div className="space-y-4">
                {pendientes.map((item) => (
                  <SugerenciaCard
                    key={item.id}
                    item={item}
                    onAccion={onAccion}
                    procesando={procesandoId === item.id}
                  />
                ))}
              </div>
            </>
          )}

          {tab === 'sin-vincular' && (
            <>
              {cargandoPendientes && <StudioLoading />}
              {!cargandoPendientes && sinVincular.length === 0 && (
                <p className="text-slate-500 text-sm py-8 text-center">
                  No hay agentes nuevos sin vincular.
                </p>
              )}
              <div className="space-y-4">
                {sinVincular.map((item) => (
                  <SinVincularCard
                    key={item.id}
                    item={item}
                    fichas={fichasLibres}
                    onVincular={onVincular}
                    onRechazar={(id) => onAccion('rechazar', id)}
                    procesando={procesandoId === item.id}
                  />
                ))}
              </div>
            </>
          )}

          {tab === 'detectadas' && (
            <>
              {cargandoDetectadas && <StudioLoading />}
              {errorDetectadas && <StudioError message={errorDetectadas.message} />}
              {!cargandoDetectadas && !errorDetectadas && pcsSinFicha.length === 0 && (
                <p className="text-slate-500 text-sm py-8 text-center">
                  Todas las PCs con agente tienen ficha de stock.
                </p>
              )}
              {pcsSinFicha.length > 0 && (
                <div className="overflow-x-auto bg-white border border-slate-200 rounded-lg">
                  <table className="w-full text-sm">
                    <thead className="bg-slate-50 text-[10px] uppercase tracking-wide text-slate-500">
                      <tr>
                        <th className="px-3 py-2 text-left">Hostname</th>
                        <th className="px-3 py-2 text-left">Tipo</th>
                        <th className="px-3 py-2 text-left">Usuario / responsable</th>
                        <th className="px-3 py-2 text-left">Código actual</th>
                        <th className="px-3 py-2" />
                      </tr>
                    </thead>
                    <tbody>
                      {pcsSinFicha.map((pc) => (
                        <DetectadaRow
                          key={pc.uuid}
                          pc={pc}
                          fichasConPc={fichasConPc}
                          onRegistrar={onRegistrar}
                          onRegistroViejo={onRegistroViejo}
                          procesando={procesandoId === pc.uuid}
                        />
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </>
          )}

          {tab === 'stock' && (
            <>
              {cargandoStock && <StudioLoading />}
              {!cargandoStock && stockSinAgente.length === 0 && (
                <p className="text-slate-500 text-sm py-8 text-center">
                  No hay PCs con baseline listo sin reporte de agente.
                </p>
              )}
              <div className="space-y-2">
                {stockSinAgente.map((pc) => (
                  <div
                    key={pc.uuid}
                    className="flex items-center justify-between gap-3 p-3 bg-white border border-slate-200 rounded-lg"
                  >
                    <div className="flex items-center gap-3 min-w-0">
                      <Package className="w-4 h-4 text-indigo-600 shrink-0" />
                      <div className="min-w-0">
                        <Link
                          to={`/computadoras/${pc.uuid}`}
                          className="font-semibold text-sm text-indigo-700 hover:underline truncate block"
                        >
                          {pc.hostname || pc.uuid}
                        </Link>
                        <div className="text-xs text-slate-500">
                          {pc.condicion || '—'} · Baseline listo
                        </div>
                      </div>
                    </div>
                    <Monitor className="w-4 h-4 text-slate-300 shrink-0" title="Sin sync agente" />
                  </div>
                ))}
              </div>
            </>
          )}
        </div>
      </TabsCard>
    </div>
  );
}
