import assert from 'node:assert/strict';
import { test } from 'node:test';
import {
  displayToIso,
  formatIsoDateRangeError,
  isoToDisplay,
  maskDisplayDate,
} from '../src/dashboard/dateFormat.js';
import { showDate, showDateTime, showPeriod } from '../src/dashboard/display.js';

test('converts ISO dates to DD/MM/AAAA and back', () => {
  assert.equal(isoToDisplay('2026-12-27'), '27/12/2026');
  assert.equal(displayToIso('27/12/2026'), '2026-12-27');
  assert.equal(displayToIso('29/02/2024'), '2024-02-29');
});

test('rejects invalid calendar dates and malformed strings', () => {
  assert.equal(displayToIso('31/02/2026'), null);
  assert.equal(displayToIso('29/02/2025'), null);
  assert.equal(displayToIso('00/01/2026'), null);
  assert.equal(displayToIso('12/13/2026'), null);
  assert.equal(displayToIso('2026-12-27'), null);
  assert.equal(displayToIso(''), null);
});

test('masks typed input into DD/MM/AAAA without blocking digits', () => {
  assert.equal(maskDisplayDate('27'), '27');
  assert.equal(maskDisplayDate('2712'), '27/12');
  assert.equal(maskDisplayDate('27122026'), '27/12/2026');
  assert.equal(maskDisplayDate('27/12/2026extra99'), '27/12/2026');
});

test('validates date ranges before querying the API', () => {
  assert.equal(formatIsoDateRangeError('2026-12-01', '2026-12-07'), '');
  assert.equal(formatIsoDateRangeError('2026-12-07', '2026-12-07'), '');
  assert.match(formatIsoDateRangeError('2026-12-08', '2026-12-07'), /anterior o igual/);
  assert.match(formatIsoDateRangeError('', '2026-12-07'), /DD\/MM\/AAAA/);
});

test('formats displayed dates, timestamps, and periods as DD/MM/AAAA', () => {
  assert.equal(showDate('2026-12-27'), '27/12/2026');
  assert.equal(showDate(null), '—');
  assert.equal(showPeriod('2026-12-21', '2026-12-27'), '21/12/2026 – 27/12/2026');
  assert.equal(showPeriod('2026-12-27', '2026-12-27'), '27/12/2026');
  assert.equal(showDateTime('2026-12-27T14:30:00Z', 'America/Bogota'), '27/12/2026 09:30');
});
