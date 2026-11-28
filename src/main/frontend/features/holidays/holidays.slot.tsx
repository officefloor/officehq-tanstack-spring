import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';

/** A holiday of the sheet: a date (YYYY-MM-DD), on the sheet at most once. */
export type Holiday = { id: number; date: string };

/** Under ['sheet', id], so loading the sheet re-reads it from the store. */
const holidaysKey = (sheet: string) => ['sheet', sheet, 'holidays'] as const;

const DATE = /^\d{4}-\d{2}-\d{2}$/;

// The sheet's holidays, by date, and the entry that adds one. A claim's due-by, fixed when it is created, counts its
// terms in business days, skipping weekends and the sheet's holidays; adding a holiday re-fixes the due-by of every claim
// not SETTLED or VOID due on or after it, so the whole sheet is re-read.
function Holidays({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const holidays = useQuery({
    queryKey: holidaysKey(sheet),
    queryFn: () => getJson<Holiday[]>(`/api/sheets/${encodeURIComponent(sheet)}/holidays`),
  });
  const [date, setDate] = useState('');

  const submitOnce = useSubmitOnce();
  const add = useMutation({
    mutationFn: (d: string) => {
      if (!DATE.test(d)) return Promise.reject(new Error('holiday'));
      return postJson<Holiday>(`/api/sheets/${encodeURIComponent(sheet)}/holidays`, { date: d });
    },
    onSuccess: async () => {
      setDate('');
      // the rest of the sheet first (claims' due-bys may have moved), then the list, so the new holiday shows once
      // the sheet is read again
      await qc.invalidateQueries({
        queryKey: ['sheet', sheet],
        predicate: (q) => q.queryKey[2] !== holidaysKey(sheet)[2],
      });
      await qc.invalidateQueries({ queryKey: holidaysKey(sheet) });
    },
  });

  return (
    <section data-testid="holidays">
      <h2>Holidays</h2>
      <ul data-testid="holiday-list">
        {(holidays.data ?? []).map((h) => (
          <li key={h.id} data-testid={`holiday-row-${h.date}`}>
            <span data-testid="holiday-row-date">{h.date}</span>
          </li>
        ))}
      </ul>
      <form
        data-testid="holiday-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            add.reset();
            return add.mutateAsync(date.trim());
          });
        }}
      >
        <input
          data-testid="holiday-date"
          placeholder="Date YYYY-MM-DD"
          value={date}
          onChange={(e) => {
            setDate(e.target.value);
            add.reset();
          }}
        />{' '}
        <button type="submit" data-testid="holiday-add" disabled={add.isPending}>
          Add holiday
        </button>
        {add.isError && (
          <span data-testid="holiday-error" role="alert">
            {' '}Enter a date as YYYY-MM-DD that is not already a holiday.
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = HomePage.fill({ order: 6, Component: Holidays });
