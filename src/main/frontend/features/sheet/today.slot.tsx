import { useState, type FormEvent } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetView } from '../../slots/defs/sheetView';
import { useSetToday, useSheetToday } from './useSheet';

/** The sheet's today, shown and changeable. Every date on the sheet is reckoned from it. */
function SheetToday({ sheetId }: { sheetId: string }) {
  const today = useSheetToday(sheetId);
  const [date, setDate] = useState('');
  const save = useSetToday(sheetId);
  const submitOnce = useSubmitOnce(save);

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitOnce(date.trim());
  };

  return (
    <form data-testid="sheet-today-form" onSubmit={submit}>
      <span>
        Today: <strong data-testid="sheet-today">{today}</strong>
      </span>{' '}
      <label>
        Set today{' '}
        <input
          data-testid="sheet-today-input"
          placeholder="yyyy-mm-dd"
          value={date}
          onChange={(e) => {
            setDate(e.target.value);
            save.reset();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="sheet-today-save" disabled={save.isPending}>
        Set
      </button>
      {save.isError && (
        <p role="alert" data-testid="sheet-error">
          Enter a date as yyyy-mm-dd.
        </p>
      )}
    </form>
  );
}

export const contribution = SheetView.fill({ order: 0, Component: SheetToday });
