import { isoToDisplay } from './dateFormat.js';

const notices = {
  MISSING_DAILY_RECORDS: 'Faltan jornadas en el período. Los indicadores por ave solo aparecen con cobertura completa.',
  INCONSISTENT_POPULATION: 'El historial de movimientos y el saldo de aves requieren conciliación.',
  INCONSISTENT_PRODUCTION: 'Hay jornadas con datos de producción inconsistentes en el período.',
  LEGACY_UNALLOCATED: 'El saldo de inventario requiere conciliación de ventas y lotes.',
  UNASSIGNED_FARM_EXPENSES: 'El margen de este lote excluye los gastos generales de la granja.',
  ZERO_DENOMINATOR: 'Algunos indicadores están pendientes hasta contar con aves o huevos registrados.',
};

const number = new Intl.NumberFormat('es-CO', { maximumFractionDigits: 4 });

export const noticeFor = (code) => notices[code] ?? 'Revisa la cobertura de los datos del período.';
export const showNumber = (value) => value == null ? '—' : number.format(value);
export const showDate = (date) => {
  if (!date) return '—';
  return isoToDisplay(String(date).slice(0, 10));
};

export function showDateTime(isoTimestamp, timeZone) {
  const parts = new Intl.DateTimeFormat('en-GB', {
    timeZone,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  }).formatToParts(new Date(isoTimestamp));
  const map = Object.fromEntries(parts.map(({ type, value }) => [type, value]));
  return `${map.day}/${map.month}/${map.year} ${map.hour}:${map.minute}`;
}

export function showPeriod(from, to) {
  return from === to ? showDate(to) : `${showDate(from)} – ${showDate(to)}`;
}

export function shiftDay(date, days) {
  const shifted = new Date(`${date}T00:00:00Z`);
  shifted.setUTCDate(shifted.getUTCDate() + days);
  return shifted.toISOString().slice(0, 10);
}

export function lastWeek(timezone) {
  const parts = new Intl.DateTimeFormat('en', {
    timeZone: timezone, year: 'numeric', month: '2-digit', day: '2-digit',
  }).formatToParts(new Date());
  const { year, month, day } = Object.fromEntries(parts.map(({ type, value }) => [type, value]));
  const to = `${year}-${month}-${day}`;
  return { from: shiftDay(to, -6), to, lotId: '' };
}
