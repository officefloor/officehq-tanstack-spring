import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { useSubmitOnce } from '../../api/once';
import { useCurrentUser } from '../session/session';
import { sheetKey } from '../sheet/sheet';
import { addHoliday, useHolidays } from './holidays';

// The sheet's holidays: a date entry and an add button, and the list of dates. A date already on
// the list is refused, with the error beside the entry.
function Holidays({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const holidays = useHolidays(sheetId).data ?? [];
  const [date, setDate] = useState('');
  const submitOnce = useSubmitOnce();

  const save = useMutation({
    mutationFn: (d: string) => addHoliday(sheetId, d, user),
    onSuccess: async () => {
      setDate('');
      // A holiday re-fixes due-bys and may move figures: re-read the whole sheet.
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
    },
  });

  return (
    <section data-testid="holidays">
      <h2>Holidays</h2>
      <form
        data-testid="holiday-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            save.reset();
            return save.mutateAsync(date);
          });
        }}
      >
        <label>
          Date{' '}
          <input
            data-testid="holiday-date"
            type="date"
            value={date}
            onChange={(e) => {
              setDate(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="holiday-add" disabled={save.isPending}>
          Add holiday
        </button>
        {save.isError && (
          <span data-testid="holiday-error" role="alert">
            A holiday needs a date not already on the list.
          </span>
        )}
      </form>
      <ul data-testid="holiday-list">
        {holidays.map((h) => (
          <li key={h.id} data-testid={`holiday-row-${h.date}`}>
            <span data-testid="holiday-row-date">{h.date}</span>
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 8, Component: Holidays });
