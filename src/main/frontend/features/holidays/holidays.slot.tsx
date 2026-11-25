import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';

/** One of the sheet's holidays. */
export type HolidayEntry = { id: number; date: string };

export const holidaysKey = (sheetId: string) => ['sheet', sheetId, 'holidays'] as const;

/**
 * The sheet's holidays (one row each, earliest first) and the entry that adds one. A claim's
 * due-by, fixed at its creation, is moved past the holidays on the sheet then. A date already on
 * the list (409), no date (400) or a user who may not edit is refused with the error beside the
 * entry, which goes as soon as the entry is changed or submitted again.
 */
function Holidays({ sheetId, user }: { sheetId: string; user: string }) {
  const list = useQuery({
    queryKey: holidaysKey(sheetId),
    queryFn: () => getJson<HolidayEntry[]>(`/api/sheets/${encodeURIComponent(sheetId)}/holidays`),
  });
  const [date, setDate] = useState('');
  const queryClient = useQueryClient();
  const [save, submit] = useSubmitOnce({
    mutationFn: (body: { date: string | null; user: string }) =>
      postJson<HolidayEntry>(`/api/sheets/${encodeURIComponent(sheetId)}/holidays`, body),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: holidaysKey(sheetId) });
      setDate('');
    },
  });

  return (
    <section>
      <h2>Holidays</h2>
      <ul>
        {(list.data ?? []).map((h) => (
          <li key={h.id} data-testid={`holiday-row-${h.date}`}>
            {h.date}
          </li>
        ))}
      </ul>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          submit({ date: date.trim() === '' ? null : date.trim(), user });
        }}
      >
        <input
          type="date"
          data-testid="holiday-date"
          value={date}
          onChange={(e) => {
            setDate(e.target.value);
            save.reset();
          }}
        />{' '}
        <button type="submit" data-testid="holiday-add" disabled={save.isPending}>
          Add holiday
        </button>
        {save.isError && (
          <span role="alert" data-testid="holiday-error">
            {' '}
            The holiday could not be added.
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 8, Component: Holidays });
