const ISO_DATE_RE = /^(\d{4})-(\d{2})-(\d{2})$/;
const DISPLAY_DATE_RE = /^(\d{2})\/(\d{2})\/(\d{4})$/;

function isValidCalendarDate(year, month, day) {
  if (month < 1 || month > 12 || day < 1 || day > 31) return false;
  const candidate = new Date(Date.UTC(year, month - 1, day));
  return candidate.getUTCFullYear() === year
    && candidate.getUTCMonth() === month - 1
    && candidate.getUTCDate() === day;
}

export function isoToDisplay(iso) {
  if (typeof iso !== 'string') return '';
  const match = ISO_DATE_RE.exec(iso.trim());
  if (!match) return iso;
  const [, year, month, day] = match;
  if (!isValidCalendarDate(Number(year), Number(month), Number(day))) return iso;
  return `${day}/${month}/${year}`;
}

export function displayToIso(display) {
  if (typeof display !== 'string') return null;
  const match = DISPLAY_DATE_RE.exec(display.trim());
  if (!match) return null;
  const [, day, month, year] = match;
  if (!isValidCalendarDate(Number(year), Number(month), Number(day))) return null;
  return `${year}-${month}-${day}`;
}

export function isIsoDate(value) {
  if (typeof value !== 'string') return false;
  const match = ISO_DATE_RE.exec(value.trim());
  if (!match) return false;
  return isValidCalendarDate(Number(match[1]), Number(match[2]), Number(match[3]));
}

export function maskDisplayDate(raw) {
  if (typeof raw !== 'string') return '';
  const digits = raw.replace(/\D/g, '').slice(0, 8);
  if (digits.length <= 2) return digits;
  if (digits.length <= 4) return `${digits.slice(0, 2)}/${digits.slice(2)}`;
  return `${digits.slice(0, 2)}/${digits.slice(2, 4)}/${digits.slice(4)}`;
}

export function formatIsoDateRangeError(fromIso, toIso) {
  if (!isIsoDate(fromIso) || !isIsoDate(toIso)) {
    return 'Ingresa fechas válidas en formato DD/MM/AAAA.';
  }
  if (fromIso > toIso) {
    return 'La fecha inicial debe ser anterior o igual a la fecha final.';
  }
  return '';
}
