import { useMutation } from '@tanstack/react-query';
import { useState, type FormEvent } from 'react';
import { getCurrentJson } from '../../api/http';
import { SheetView } from '../../slots/defs/sheetView';

const searchPath = (sheetId: string, name: string) =>
  `/api/sheets/${encodeURIComponent(sheetId)}/tree-search?name=${encodeURIComponent(name)}`;

/**
 * Search the sheet's tree: every person on this sheet or another sheet of its tree whose name or
 * an alias contains the text (case ignored), one line each as "<sheet id> <name> <due-total>" —
 * this sheet's people first in list order, then the other sheets' by sheet id. Run on demand (the
 * search button); the old count is gone while the search runs.
 */
function TreeSearch({ sheetId }: { sheetId: string }) {
  const search = useMutation({ mutationFn: (name: string) => getCurrentJson<string[]>(searchPath(sheetId, name)) });
  const [text, setText] = useState('');

  const submit = (e: FormEvent) => {
    e.preventDefault();
    search.reset();
    search.mutate(text);
  };

  return (
    <section data-testid="tree-search">
      <h2>Search the tree</h2>
      <form onSubmit={submit}>
        <label>
          Name{' '}
          <input
            data-testid="search-name"
            value={text}
            onChange={(e) => {
              setText(e.target.value);
              if (search.isError) search.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="search" disabled={search.isPending}>
          Search
        </button>{' '}
        Found <strong data-testid="search-count">{search.data ? String(search.data.length) : ''}</strong>
        {search.isError && (
          <p role="alert" data-testid="search-error">
            The search could not be run.
          </p>
        )}
      </form>
      <ol data-testid="search-list">
        {(search.data ?? []).map((line, i) => (
          <li key={i} data-testid="search-line">
            {line}
          </li>
        ))}
      </ol>
    </section>
  );
}

export const contribution = SheetView.fill({ order: 9.95, Component: TreeSearch });
