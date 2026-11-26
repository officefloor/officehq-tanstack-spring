import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { SheetBody } from '../../slots/defs/sheetBody';
import { holidaysKey, useHolidays, type HolidayView } from './useHolidays';

const DATE = /^\d{4}-\d{2}-\d{2}$/;

// The sheet's holidays and an entry that adds one. A claim's due-by, fixed when the claim is made,
// is moved past the holidays on the sheet then (the server does it); a holiday added later leaves
// existing due-by dates as they are. A date already on the list is refused, shown beside the entry.
function Holidays({ sheetId, user }: { sheetId: string; user: string }) {
  const holidays = useHolidays(sheetId);
  const [date, setDate] = useState('');
  const queryClient = useQueryClient();

  const add = useSingleFlightMutation({
    mutationFn: (d: string) => {
      if (!DATE.test(d)) return Promise.reject(new Error('invalid date'));
      return postJson<HolidayView>(`/api/sheets/${encodeURIComponent(sheetId)}/holidays`, { date: d, user });
    },
    onSuccess: async () => {
      setDate('');
      await queryClient.invalidateQueries({ queryKey: holidaysKey(sheetId) });
    },
  });

  return (
    <section data-testid="holidays-panel">
      <h2>Holidays</h2>
      <ul data-testid="holiday-list">
        {(holidays.data ?? []).map((h) => (
          <li key={h.id} data-testid={`holiday-row-${h.date}`}>
            {h.date}
          </li>
        ))}
      </ul>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          add.reset();
          add.mutate(date.trim());
        }}
      >
        <label>
          Date{' '}
          <input
            type="date"
            data-testid="holiday-date"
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
          <span role="alert" data-testid="holiday-error">
            {' '}A holiday needs a date not already on the list.
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 7.5, Component: Holidays });
