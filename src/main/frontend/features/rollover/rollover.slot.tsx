import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { sheetKey } from '../session/session';

/**
 * Year end rollover (stewards only): generates the next fiscal year's twelve periods and carries
 * each person's open figure at the end of the old year into the new year's first period. Shows how
 * many periods were made. The steward who made the last rollover can undo it on the same
 * sheet-today: its periods are removed and its opening balances taken back.
 */
function Rollover({ user, sheet }: { user: string; sheet: string }) {
  const queryClient = useQueryClient();
  const [year, setYear] = useState('');
  const [made, setMade] = useState<number | null>(null);
  const [error, setError] = useState('');
  const once = useSubmitOnce();

  useEffect(() => {
    setMade(null);
    setError('');
  }, [sheet]);

  const rollover = useMutation({
    onSettled: once.release,
    mutationFn: (y: string) =>
      postJson<{ made: number }>(`/api/sheets/${encodeURIComponent(sheet)}/rollover`, { user, year: y }),
    onSuccess: async (r) => {
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheet) });
      setMade(r.made);
    },
    onError: () =>
      setError('The year could not be rolled over: only a steward may, and the year must have periods.'),
  });

  const undo = useMutation({
    onSettled: once.release,
    mutationFn: () => postJson<void>(`/api/sheets/${encodeURIComponent(sheet)}/rollover/undo`, { user }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheet) });
    },
    onError: () =>
      setError(
        'The last rollover could not be undone: only the steward who made it may, on the same day, ' +
          'and no claim may belong to a period it made.',
      ),
  });

  const undoLast = () => {
    setMade(null);
    setError('');
    if (!once.take()) return;
    undo.mutate();
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setMade(null);
    setError('');
    const y = year.trim();
    if (!/^\d{4}$/.test(y)) {
      setError('Type the fiscal year as yyyy.');
      return;
    }
    if (!once.take()) return;
    rollover.mutate(y);
  };

  return (
    <section>
      <h2>Year end rollover</h2>
      <form onSubmit={submit}>
        <label>
          Fiscal year{' '}
          <input
            data-testid="rollover-year"
            placeholder="yyyy"
            value={year}
            onChange={(e) => {
              setYear(e.target.value);
              setError('');
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="rollover" disabled={rollover.isPending}>
          Roll the year over
        </button>{' '}
        <button
          type="button"
          data-testid="rollover-undo"
          disabled={rollover.isPending || undo.isPending}
          onClick={undoLast}
        >
          Undo the last rollover
        </button>{' '}
        Made: <span data-testid="rollover-made">{made === null ? '' : made}</span>
        {error && (
          <p role="alert" data-testid="rollover-error">
            {error}
          </p>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetPanels.fill({ order: 7.5, Component: Rollover });
