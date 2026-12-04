import { useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { HttpError } from '../../api/http';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { sheetKey, useSheet } from '../sheet/sheetQuery';
import { addHoliday, useHolidays } from './holidaysQuery';

const DATE = /^\d{4}-\d{2}-\d{2}$/;

// The sheet's holidays: a date entry that adds one, and the list of them by date. A claim's
// due-by counts business days, skipping weekends and the holidays on the sheet; adding a holiday
// re-fixes the due-by of every claim not SETTLED or VOID whose due-by is on or after it.
function Holidays() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const holidays = useHolidays(sheetId, user, sheet.isSuccess);
  const queryClient = useQueryClient();
  const [date, setDate] = useState('');
  const [error, setError] = useState('');

  const save = useSingleMutation({
    mutationFn: (d: string) => addHoliday(sheetId, d, user),
    onSuccess: async () => {
      // Adding a holiday re-fixes the due-by of live claims on or after it, so the whole sheet is re-read.
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
      setDate('');
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 409
          ? 'That date is already a holiday.'
          : 'The holiday could not be added.',
      ),
  });

  if (!user || !sheet.data) return null;

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const d = date.trim();
    if (!DATE.test(d)) {
      setError('A holiday needs a date (yyyy-mm-dd).');
      return;
    }
    if ((holidays.data ?? []).some((h) => h.date === d)) {
      setError('That date is already a holiday.');
      return;
    }
    save.mutate(d);
  };

  return (
    <section data-testid="holidays">
      <h2>Holidays</h2>
      <form onSubmit={submit}>
        <label>
          Date{' '}
          <input
            data-testid="holiday-date"
            type="date"
            value={date}
            onChange={(e) => {
              setDate(e.target.value);
              setError('');
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="holiday-add" disabled={save.isPending}>
          Add holiday
        </button>
        {error && (
          <span data-testid="holiday-error" role="alert">
            {error}
          </span>
        )}
      </form>
      {holidays.isError && <p role="alert">The holidays could not be loaded.</p>}
      <ul>
        {(holidays.data ?? []).map((h) => (
          <li key={h.id} data-testid={`holiday-row-${h.date}`}>
            <span data-testid="holiday-shown-date">{h.date}</span>
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 7.5, Component: Holidays });
