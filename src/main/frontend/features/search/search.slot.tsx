import { useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser } from '../session/session';
import { searchTree } from './search';

// The tree search: a search box and a button listing, over this sheet and every other sheet of its
// tree, everyone whose name or an alias contains the typed text, one line per person. It reads; it
// writes nothing.
function TreeSearch({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const [text, setText] = useState('');
  const search = useMutation({ mutationFn: (t: string) => searchTree(sheetId, t, user) });
  const lines = search.data;

  return (
    <section data-testid="tree-search">
      <h2>Search the tree</h2>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          search.reset();
          search.mutate(text);
        }}
      >
        <label>
          Name{' '}
          <input
            data-testid="search-name"
            value={text}
            onChange={(e) => {
              setText(e.target.value);
              search.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="search" disabled={search.isPending}>
          Search
        </button>{' '}
        Found: <strong data-testid="search-count">{lines === undefined ? '' : lines.length}</strong>
        {search.isError && (
          <span data-testid="search-error" role="alert">
            The search could not be run.
          </span>
        )}
      </form>
      <ol data-testid="search-lines">
        {(lines ?? []).map((l, i) => (
          <li key={i} data-testid="search-line">
            {l}
          </li>
        ))}
      </ol>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 29, Component: TreeSearch });
