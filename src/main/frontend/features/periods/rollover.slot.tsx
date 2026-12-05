import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet, sheetKey } from '../sheet/sheetQuery';
import { periodsKey, rolloverYear, undoRollover } from './periodsQuery';

// The year-end rollover (a steward's): a fiscal year and a button. Generates the next fiscal year's
// periods and carries each person's open figure into its first period. Shows how many periods were
// made; the count is cleared while a new rollover runs.
function Rollover() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const queryClient = useQueryClient();
  const [year, setYear] = useState('');
  const [made, setMade] = useState<number | null>(null);
  const [error, setError] = useState('');
  useEffect(() => {
    setMade(null);
    setError('');
  }, [sheetId]);

  const run = useSingleMutation({
    mutationFn: (y: number) => rolloverYear(sheetId, y, user),
    onSuccess: async (r) => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) }),
      ]);
      setMade(r.made);
    },
    onError: () =>
      setError('The year could not be rolled over: only a steward may, and the year must have periods.'),
  });

  const undo = useSingleMutation({
    mutationFn: () => undoRollover(sheetId, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries();
    },
    onError: () =>
      setError(
        'The rollover could not be undone: only the steward who made it may, on the same day, and no claim may belong to a period it made.',
      ),
  });

  if (!user || !sheet.data) return null;

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setMade(null);
    setError('');
    const y = year.trim();
    if (!/^\d{1,4}$/.test(y) || Number(y) < 1 || Number(y) > 9997) {
      setError('A fiscal year is a year (yyyy).');
      return;
    }
    run.mutate(Number(y));
  };

  return (
    <form onSubmit={submit} data-testid="rollover-panel">
      <label>
        Roll over FY{' '}
        <input
          data-testid="rollover-year"
          inputMode="numeric"
          placeholder="yyyy"
          value={year}
          onChange={(e) => {
            setYear(e.target.value);
            setError('');
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="rollover" disabled={run.isPending}>
        Roll year over
      </button>
      <button
        type="button"
        data-testid="rollover-undo"
        disabled={undo.isPending}
        onClick={() => {
          setMade(null);
          setError('');
          undo.mutate();
        }}
      >
        Undo last rollover
      </button>
      {made !== null && (
        <span>
          {' '}Periods made: <span data-testid="rollover-made">{made}</span>
        </span>
      )}
      {error && (
        <span data-testid="rollover-error" role="alert">
          {error}
        </span>
      )}
    </form>
  );
}

export const contribution = HomeMain.fill({ order: 6.2, Component: Rollover });
