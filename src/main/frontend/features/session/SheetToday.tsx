import { useState } from 'react';
import { type SheetView, useSetSheetToday } from './session';

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

/** The open sheet's today, and the form to change it. */
export function SheetToday({ view }: { view: SheetView }) {
  const save = useSetSheetToday();
  const [input, setInput] = useState('');
  const [invalid, setInvalid] = useState(false);
  return (
    <form
      data-testid="sheet-today-form"
      onSubmit={(e) => {
        e.preventDefault();
        save.reset();
        const date = input.trim();
        if (!ISO_DATE.test(date)) {
          setInvalid(true);
          return;
        }
        setInvalid(false);
        save.mutate(date);
      }}
    >
      Today: <strong data-testid="sheet-today">{view.today}</strong>{' '}
      <label>
        Set today{' '}
        <input
          data-testid="sheet-today-input"
          placeholder="YYYY-MM-DD"
          value={input}
          onChange={(e) => {
            setInput(e.target.value);
            setInvalid(false);
            save.reset();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="sheet-today-save" disabled={save.isPending}>
        Save
      </button>
      {(invalid || save.isError) && <p data-testid="sheet-error">Could not change the sheet's today.</p>}
    </form>
  );
}
