import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet, sheetKey } from '../sheet/sheetQuery';
import { importOpenings } from './periodsQuery';

// The opening balances box: lines of name,period,amount. Each line adds its amount to the person's
// carried figure for the period. The server checks every line first: one refused line refuses the
// whole paste. Shows how many lines went through; the count is cleared while a new paste runs.
function ImportOpenings() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const queryClient = useQueryClient();
  const [text, setText] = useState('');
  const [done, setDone] = useState<number | null>(null);
  const [error, setError] = useState('');
  useEffect(() => {
    setDone(null);
    setError('');
  }, [sheetId]);

  const run = useSingleMutation({
    mutationFn: (t: string) => importOpenings(sheetId, t, user),
    onSuccess: async (r) => {
      setText('');
      setDone(r.added);
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
    },
    onError: () => setError('The opening balances could not be pasted: nothing was changed.'),
  });

  if (!user || !sheet.data) return null;

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setDone(null);
    setError('');
    if (!text.trim()) {
      setError('Paste at least one line of name,period,amount.');
      return;
    }
    run.mutate(text);
  };

  return (
    <form onSubmit={submit} data-testid="opening-panel">
      <textarea
        data-testid="opening-import"
        aria-label="Opening balances (name,period,amount)"
        placeholder="name,period,amount"
        rows={3}
        value={text}
        onChange={(e) => {
          setText(e.target.value);
          setError('');
        }}
      />{' '}
      <button type="submit" data-testid="opening-import-submit" disabled={run.isPending}>
        Paste openings
      </button>{' '}
      {done !== null && (
        <>
          Lines added: <span data-testid="opening-import-done">{done}</span>
        </>
      )}
      {error && (
        <span data-testid="opening-error" role="alert">
          {error}
        </span>
      )}
    </form>
  );
}

export const contribution = HomeMain.fill({ order: 6.1, Component: ImportOpenings });
