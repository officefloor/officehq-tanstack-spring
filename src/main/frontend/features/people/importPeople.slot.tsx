import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet, sheetKey } from '../sheet/sheetQuery';
import { importPeople } from './peopleQuery';

// The import box: lines of name,grade,terms,contact (terms and contact may be absent or blank). A line
// whose name matches a person on the sheet (by name or alias) updates them as the edit form would;
// any other adds a person, as the person form would. The server checks every line first: one refused
// line refuses the whole import. Shows how many were added and updated; the counts are cleared while
// a new import runs.
function ImportPeople() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const queryClient = useQueryClient();
  const [text, setText] = useState('');
  const [result, setResult] = useState<{ added: number; updated: number } | null>(null);
  const [error, setError] = useState('');
  useEffect(() => {
    setResult(null);
    setError('');
  }, [sheetId]);

  const run = useSingleMutation({
    mutationFn: (t: string) => importPeople(sheetId, t, user),
    onSuccess: async (r) => {
      setText('');
      setResult({ added: r.added, updated: r.updated });
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
    },
    onError: () => setError('The people could not be imported: nothing was changed.'),
  });

  if (!user || !sheet.data) return null;

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setResult(null);
    setError('');
    if (!text.trim()) {
      setError('Paste at least one line of name,grade,terms,contact.');
      return;
    }
    run.mutate(text);
  };

  return (
    <form onSubmit={submit} data-testid="import-panel">
      <textarea
        data-testid="import-people"
        aria-label="Import people (name,grade,terms,contact)"
        placeholder="name,grade,terms,contact"
        rows={4}
        value={text}
        onChange={(e) => {
          setText(e.target.value);
          setError('');
        }}
      />{' '}
      <button type="submit" data-testid="import-submit" disabled={run.isPending}>
        Import people
      </button>{' '}
      {result !== null && (
        <>
          Added <span data-testid="import-added">{result.added}</span>, updated{' '}
          <span data-testid="import-updated">{result.updated}</span>
        </>
      )}
      {error && (
        <span data-testid="import-error" role="alert">
          {error}
        </span>
      )}
    </form>
  );
}

export const contribution = HomeMain.fill({ order: 11.5, Component: ImportPeople });
