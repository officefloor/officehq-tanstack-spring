import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { holidaysKey, useHolidays } from './holidays';
import type { Holiday } from './holidays';

/** The sheet's holidays and the entry that adds one; a date already on the list is refused. A
 *  claim's due-by, fixed when it is created, is moved past the holidays on the list then. */
function Holidays({ sheetId, user }: { sheetId: string; user: string }) {
  const holidays = useHolidays(sheetId).data ?? [];
  const [date, setDate] = useState('');
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();

  const add = useMutation({
    mutationFn: (d: string) =>
      postJson<Holiday>(`/api/sheets/${encodeURIComponent(sheetId)}/holidays`, { user, date: d }),
    onSuccess: async () => {
      setDate('');
      await queryClient.invalidateQueries({ queryKey: holidaysKey(sheetId) });
    },
    onError: () => setError('That holiday could not be added.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const d = date.trim();
    if (!/^\d{4}-\d{2}-\d{2}$/.test(d)) {
      setError('Enter a date (yyyy-mm-dd).');
      return;
    }
    once(() => add.mutateAsync(d));
  };

  return (
    <section data-testid="holidays-panel">
      <h2>Holidays</h2>
      <ul>
        {holidays.map((h) => (
          <li key={h.date} data-testid={`holiday-row-${h.date}`}>
            <span data-testid="holiday-row-date">{h.date}</span>
          </li>
        ))}
      </ul>
      <form onSubmit={submit}>
        <input
          type="date"
          data-testid="holiday-date"
          value={date}
          onChange={(e) => {
            setDate(e.target.value);
            setError('');
          }}
        />{' '}
        <button type="submit" data-testid="holiday-add" disabled={add.isPending}>
          Add holiday
        </button>
        {error && (
          <span role="alert" data-testid="holiday-error">
            {error}
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 7, Component: Holidays });
