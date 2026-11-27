import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useSubmitOnce } from '../../query/submitOnce';
import { HomeMain } from '../../slots/defs/homeMain';
import { getJson, postJson } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from '../session/session';

// Holidays: the sheet's list of holiday dates. A claim's due-by, fixed when the claim is created, is
// moved past the holidays on the sheet then (to the next day that is not one). Adding a holiday re-fixes
// the due-by of every claim not SETTLED or VOID whose due-by is on or after it, so the whole sheet's
// figures are re-read. A date already on the list is refused.

type HolidayRow = { id: number; date: string };

const holidaysKey = (sheet: string) => ['sheet', sheet, 'holidays'] as const;

function Holidays() {
  const [sheet] = useCurrentSheet();
  // a fresh form (nothing typed, no old error) for each sheet loaded
  return <HolidaysPanel key={sheet} />;
}

function HolidaysPanel() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const [date, setDate] = useState('');
  const holidays = useQuery({
    queryKey: holidaysKey(sheet),
    queryFn: () => getJson<HolidayRow[]>(`/api/sheets/${encodeURIComponent(sheet)}/holidays`),
    enabled: sheet !== '',
  });

  const add = useMutation({
    mutationFn: (d: string) =>
      postJson<HolidayRow>(`/api/sheets/${encodeURIComponent(sheet)}/holidays`, { date: d.trim(), by: user }),
    onSuccess: async () => {
      setDate('');
      // the holiday may move claims' due-by, overdue state and figures: re-read everything on the sheet
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const submitAdd = useSubmitOnce(add);

  if (!user || !sheet) return null;

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitAdd(date);
  };

  return (
    <section data-testid="holidays">
      <h2>Holidays</h2>
      <form onSubmit={submit} data-testid="holiday-form">
        <input
          data-testid="holiday-date"
          placeholder="Date (yyyy-mm-dd)"
          value={date}
          onChange={(e) => {
            setDate(e.target.value);
            add.reset();
          }}
        />
        <button type="submit" data-testid="holiday-add" disabled={add.isPending}>
          Add holiday
        </button>
        {add.isError && (
          <span data-testid="holiday-error">Enter a date (yyyy-mm-dd) that is not already a holiday.</span>
        )}
      </form>
      <ul data-testid="holiday-rows">
        {(holidays.data ?? []).map((h) => (
          <li key={h.id} data-testid={`holiday-row-${h.date}`}>
            {h.date}
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 7.6, Component: Holidays });
