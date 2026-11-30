import { useState } from 'react';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useAddHoliday, useHolidays } from './holidays';

const DAY = /^\d{4}-\d{2}-\d{2}$/;

/** The sheet's holidays (a claim's due-by, when fixed, counts business days past them and weekends) and the entry to add one. */
function Holidays({ sheet }: { sheet: string }) {
  const holidays = useHolidays(sheet);
  const add = useAddHoliday(sheet);
  const [date, setDate] = useState('');
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    add.reset();
  };
  return (
    <section data-testid="holidays">
      <h2>Holidays</h2>
      <form
        data-testid="holiday-form"
        onSubmit={(e) => {
          e.preventDefault();
          changed();
          const value = date.trim();
          if (!DAY.test(value) || Number.isNaN(Date.parse(value))) {
            setInvalid(true);
            return;
          }
          add.mutate(value, { onSuccess: () => setDate('') });
        }}
      >
        <label>
          Date{' '}
          <input
            data-testid="holiday-date"
            placeholder="YYYY-MM-DD"
            size={12}
            value={date}
            onChange={(e) => {
              setDate(e.target.value);
              changed();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="holiday-add" disabled={add.isPending}>
          Add holiday
        </button>
        {(invalid || add.isError) && (
          <p data-testid="holiday-error">
            {invalid ? 'A holiday is a date, YYYY-MM-DD.' : 'Could not add the holiday: is it already on the list?'}
          </p>
        )}
      </form>
      {holidays.isError && <p data-testid="holidays-error">Could not load the holidays.</p>}
      <ul data-testid="holidays-list">
        {(holidays.data ?? []).map((h) => (
          <li key={h.date} data-testid={`holiday-row-${h.date}`}>
            {h.date}
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 5.5, Component: Holidays });
