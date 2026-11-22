import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { validDate } from '../rates/rates';
import { holidaysKey, holidaysPath, useHolidays } from './holidays';

/**
 * The sheet's holidays and a form to add one. A claim's due-by, fixed when the claim is created, is
 * counted in business days, skipping weekends and the holidays listed then; adding one later leaves existing due-by dates as they are.
 */
function Holidays({ user, sheet }: { user: string; sheet: string }) {
  const holidays = useHolidays(sheet);
  const queryClient = useQueryClient();
  const [date, setDate] = useState('');
  const [error, setError] = useState('');

  const once = useSubmitOnce();
  const add = useMutation({
    onSettled: once.release,
    mutationFn: (day: string) => postJson<string[]>(holidaysPath(sheet), { user, date: day }),
    onSuccess: (saved) => {
      queryClient.setQueryData(holidaysKey(sheet), saved);
      setDate('');
    },
    onError: () => setError('That date could not be added as a holiday; it may already be on the list.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const d = date.trim();
    if (!validDate(d)) {
      setError('Type the holiday as YYYY-MM-DD.');
      return;
    }
    if ((holidays.data ?? []).includes(d)) {
      setError(`${d} is already a holiday.`);
      return;
    }
    if (!once.take()) return;
    add.mutate(d);
  };

  return (
    <section data-testid="holidays-panel">
      <h2>Holidays</h2>
      <ul>
        {(holidays.data ?? []).map((h) => (
          <li key={h} data-testid={`holiday-row-${h}`}>
            {h}
          </li>
        ))}
      </ul>
      <form onSubmit={submit}>
        <input
          data-testid="holiday-date"
          placeholder="YYYY-MM-DD"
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
          <p role="alert" data-testid="holiday-error">
            {error}
          </p>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetPanels.fill({ order: 6, Component: Holidays });
