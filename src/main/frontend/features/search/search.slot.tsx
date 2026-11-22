import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { nameWithGrade } from '../people/people';

/** A person found: their sheet, name, grade in force on their sheet's today and due-total as shown ("n/a" where unknown). */
type Found = { sheet: string; name: string; grade: string; dueTotal: string };

const searchPath = (sheet: string, text: string) =>
  `/api/sheets/${encodeURIComponent(sheet)}/search?text=${encodeURIComponent(text)}`;

/**
 * Tree search: every person on this sheet and every other sheet of its tree (its ancestors, its
 * descendants and theirs) whose name or an alias contains the typed text, case ignored; one line
 * per person as "<sheet id> <name> (<grade>) <due-total>", this sheet's people first in list order, then the
 * other sheets' by sheet id. Read on each "Search"; the count is cleared while it runs.
 */
function TreeSearch({ sheet }: { user: string; sheet: string }) {
  const [text, setText] = useState('');
  const [found, setFound] = useState<Found[] | null>(null);
  const [error, setError] = useState('');

  const search = useMutation({
    mutationFn: (t: string) => getJson<Found[]>(searchPath(sheet, t)),
    onSuccess: (read) => setFound(read),
    onError: () => setError('The search could not be run.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    setFound(null);
    search.mutate(text);
  };

  return (
    <section data-testid="search-panel">
      <h2>Search the tree</h2>
      <form onSubmit={submit}>
        <input
          data-testid="search-name"
          placeholder="Name or alias contains"
          value={text}
          onChange={(e) => {
            setText(e.target.value);
            setError('');
          }}
        />{' '}
        <button type="submit" data-testid="search" disabled={search.isPending}>
          Search
        </button>{' '}
        Found: <strong data-testid="search-count">{found ? String(found.length) : ''}</strong>
        {error && (
          <p role="alert" data-testid="search-error">
            {error}
          </p>
        )}
      </form>
      <ul>
        {(found ?? []).map((f, i) => (
          <li key={i} data-testid="search-line">
            {`${f.sheet} ${nameWithGrade(f.name, f.grade)} ${f.dueTotal}`}
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = SheetPanels.fill({ order: 89, Component: TreeSearch });
