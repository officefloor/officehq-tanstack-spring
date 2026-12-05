import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { getJson } from '../../api/http';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet } from '../sheet/sheetQuery';

/** A person found by the tree search: their sheet, name, due-total as that sheet shows it and grade
 *  in force on that sheet's today. */
type Found = { sheetId: string; name: string; dueTotal: string; grade: string | null };

function searchTree(sheetId: string, text: string, user: string): Promise<Found[]> {
  return getJson<Found[]>(`/api/sheets/${encodeURIComponent(sheetId)}/search?text=${encodeURIComponent(text)}`, user);
}

// Tree search: every person on this sheet and on every other sheet of its tree whose name or an
// alias contains the typed text (case ignored), one line each as <sheet id> <name> <due-total> —
// this sheet's people first in list order, then the other sheets' by sheet id. The count and lines
// are cleared while a new search runs.
function TreeSearch() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const [text, setText] = useState('');
  const [found, setFound] = useState<Found[] | null>(null);
  const [error, setError] = useState('');
  useEffect(() => {
    setFound(null);
    setError('');
  }, [sheetId]);

  const run = useSingleMutation({
    mutationFn: (t: string) => searchTree(sheetId, t, user),
    onSuccess: (r) => setFound(r),
    onError: () => setError('The search could not be run.'),
  });

  if (!user || !sheet.data) return null;

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setFound(null);
    setError('');
    run.mutate(text);
  };

  return (
    <form onSubmit={submit} data-testid="search-panel">
      <label>
        Search the tree{' '}
        <input
          data-testid="search-name"
          value={text}
          onChange={(e) => {
            setText(e.target.value);
            setError('');
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="search" disabled={run.isPending}>
        Search
      </button>{' '}
      {found !== null && (
        <>
          Found <span data-testid="search-count">{found.length}</span>
          <ul>
            {found.map((f, i) => (
              <li key={`${f.sheetId}:${i}`} data-testid="search-line">
                {`${f.sheetId} ${f.grade == null ? f.name : `${f.name} (${f.grade})`} ${f.dueTotal}`}
              </li>
            ))}
          </ul>
        </>
      )}
      {error && (
        <span data-testid="search-error" role="alert">
          {error}
        </span>
      )}
    </form>
  );
}

export const contribution = HomeMain.fill({ order: 12.5, Component: TreeSearch });
