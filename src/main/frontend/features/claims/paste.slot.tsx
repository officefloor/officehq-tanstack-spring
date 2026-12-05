import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet, sheetKey } from '../sheet/sheetQuery';
import { pasteClaims } from './claimsQuery';

// The paste box: lines of name,amount,date,note (date blank for the sheet's today, the note optional
// and may hold commas) each add and open a claim for the person going by that name (or update and
// open their matching DRAFT). One refused line or open refuses the whole paste. Shows how many lines
// went through; the count is cleared while a new paste runs.
function PasteClaims() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const queryClient = useQueryClient();
  const [text, setText] = useState('');
  const [added, setAdded] = useState<number | null>(null);
  const [error, setError] = useState('');
  useEffect(() => {
    setAdded(null);
    setError('');
  }, [sheetId]);

  const run = useSingleMutation({
    mutationFn: (t: string) => pasteClaims(sheetId, t, user),
    onSuccess: async (r) => {
      // The count shows as soon as the paste is done, before (not after) the new rows appear.
      setText('');
      setAdded(r.added);
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
    },
    onError: () => setError('The claims could not be pasted: nothing was changed.'),
  });

  if (!user || !sheet.data) return null;

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setAdded(null);
    setError('');
    if (!text.trim()) {
      setError('Paste at least one line of name,amount,date,note.');
      return;
    }
    run.mutate(text);
  };

  return (
    <form onSubmit={submit} data-testid="paste-panel">
      <textarea
        data-testid="paste-claims"
        aria-label="Paste claims (name,amount,date,note)"
        placeholder="name,amount,date,note #reference"
        rows={4}
        value={text}
        onChange={(e) => {
          setText(e.target.value);
          setError('');
        }}
      />{' '}
      <button type="submit" data-testid="paste-submit" disabled={run.isPending}>
        Paste claims
      </button>{' '}
      {added !== null && (
        <>
          Pasted <span data-testid="paste-added">{added}</span>
        </>
      )}
      {error && (
        <span data-testid="paste-error" role="alert">
          {error}
        </span>
      )}
    </form>
  );
}

export const contribution = HomeMain.fill({ order: 14, Component: PasteClaims });
