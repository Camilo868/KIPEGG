import { useEffect, useRef, useState } from 'react';
import { displayToIso, isoToDisplay, maskDisplayDate } from '../dashboard/dateFormat.js';

export default function DateField({ label, name, value, onChange, required = false }) {
  const [text, setText] = useState(() => isoToDisplay(value));
  const [invalid, setInvalid] = useState(false);
  const lastEmitted = useRef(value);

  useEffect(() => {
    if (value !== lastEmitted.current) {
      lastEmitted.current = value;
      setText(isoToDisplay(value));
      setInvalid(false);
    }
  }, [value]);

  function emit(nextValue) {
    lastEmitted.current = nextValue;
    onChange({ target: { name, value: nextValue } });
  }

  function handleChange(event) {
    const masked = maskDisplayDate(event.target.value);
    setText(masked);

    if (masked === '') {
      setInvalid(required);
      emit('');
      return;
    }

    if (masked.length === 10) {
      const iso = displayToIso(masked);
      if (iso) {
        setInvalid(false);
        emit(iso);
      } else {
        setInvalid(true);
        emit('');
      }
      return;
    }

    setInvalid(false);
    emit('');
  }

  function handleBlur() {
    if (text === '') {
      setInvalid(required);
      return;
    }
    setInvalid(displayToIso(text) === null);
  }

  const errorId = `${name}-date-error`;

  return (
    <label className="date-field">
      <span>{label}</span>
      <input
        type="text"
        name={name}
        inputMode="numeric"
        autoComplete="off"
        spellCheck={false}
        placeholder="DD/MM/AAAA…"
        maxLength={10}
        value={text}
        onChange={handleChange}
        onBlur={handleBlur}
        required={required}
        aria-invalid={invalid ? 'true' : undefined}
        aria-describedby={invalid ? errorId : undefined}
      />
      {invalid && (
        <small id={errorId} className="field-error" role="alert">
          Usa DD/MM/AAAA válido.
        </small>
      )}
    </label>
  );
}
