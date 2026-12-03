import { useState, type FormEvent } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetView } from '../../slots/defs/sheetView';
import { useAddHoliday, useHolidays } from './useHolidays';

/** The sheet's holidays and the entry that adds one. A claim's due-by, fixed when it is created,
 *  is moved past the holidays on the sheet then. */
function Holidays({ sheetId }: { sheetId: string }) {
  const holidays = useHolidays(sheetId).data ?? [];
  const add = useAddHoliday(sheetId);
  const submitOnce = useSubmitOnce(add);
  const [date, setDate] = useState('');

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitOnce(date, { onSuccess: () => setDate('') });
  };

  return (
    <section data-testid="holidays">
      <h2>Holidays</h2>
      <form data-testid="holiday-form" onSubmit={submit}>
        <label>
          Date{' '}
          <input
            data-testid="holiday-date"
            placeholder="yyyy-mm-dd"
            value={date}
            onChange={(e) => {
              setDate(e.target.value);
              add.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="holiday-add" disabled={add.isPending}>
          Add holiday
        </button>
        {add.isError && (
          <p role="alert" data-testid="holiday-error">
            Enter a date (yyyy-mm-dd) not already on the list.
          </p>
        )}
      </form>
      <ul data-testid="holiday-list">
        {holidays.map((h) => (
          <li key={h.date} data-testid={`holiday-row-${h.date}`}>
            {h.date}
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = SheetView.fill({ order: 6.5, Component: Holidays });
