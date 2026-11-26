import { useEffect, useState } from 'react';
import { getJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { SheetBody } from '../../slots/defs/sheetBody';

type Match = { sheet: string; name: string; dueTotal: string };

// Search this sheet's whole tree (its topmost ancestor and every sheet under it) for people whose
// name or an alias contains the text, case ignored. One line per person: sheet id, name, due-total;
// this sheet's people first in list order, then the other sheets' by sheet id. Read live from
// outside `/api/sheets/<id>`. The count goes while a search runs.
function TreeSearch({ sheetId }: { sheetId: string; user: string }) {
  const [text, setText] = useState('');
  const search = useSingleFlightMutation({
    mutationFn: (q: string) =>
      getJson<Match[]>(`/api/tree-search/${encodeURIComponent(sheetId)}?q=${encodeURIComponent(q)}`),
  });
  const { reset } = search;
  useEffect(() => reset(), [sheetId, reset]);

  return (
    <section data-testid="search-section">
      <h2>Search the tree</h2>
      <p>
        <label>
          Name or alias{' '}
          <input data-testid="search-name" value={text} onChange={(e) => setText(e.target.value)} />
        </label>{' '}
        <button
          type="button"
          data-testid="search"
          disabled={search.isPending}
          onClick={() => {
            search.reset();
            search.mutate(text);
          }}
        >
          Search
        </button>
      </p>
      {search.isSuccess && (
        <>
          <p>
            Found <span data-testid="search-count">{search.data.length}</span>.
          </p>
          <ul>
            {search.data.map((m, i) => (
              <li key={i} data-testid="search-line">
                {m.sheet} {m.name} {m.dueTotal}
              </li>
            ))}
          </ul>
        </>
      )}
      {search.isError && (
        <p role="alert" data-testid="search-error">
          The search could not be run.
        </p>
      )}
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 11.8, Component: TreeSearch });
