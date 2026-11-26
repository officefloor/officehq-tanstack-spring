import { useState } from 'react';
import { getJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';

type Found = { sheetId: string; name: string; dueTotal: string; grade: string };

/**
 * The tree search: everyone on this sheet and every other sheet of its tree whose name or an alias
 * contains the typed text (case ignored), one line per person as `<sheet id> <name> (<grade>) <due-total>`
 * (the grade in force on that sheet's today):
 * this sheet's people first in list order, then the other sheets' by sheet id. Shows how many were
 * found; the count goes while the next press runs.
 */
function TreeSearch({ sheetId }: { sheetId: string; user: string }) {
  const [text, setText] = useState('');
  const [run, submit] = useSubmitOnce({
    mutationFn: (q: string) =>
      getJson<Found[]>(`/api/sheets/${encodeURIComponent(sheetId)}/tree-search?q=${encodeURIComponent(q)}`),
  });

  return (
    <form
      data-testid="search-box"
      onSubmit={(e) => {
        e.preventDefault();
        submit(text);
      }}
    >
      <h3>Search the tree</h3>
      <input
        data-testid="search-name"
        placeholder="name or alias"
        value={text}
        onChange={(e) => {
          setText(e.target.value);
          run.reset();
        }}
      />{' '}
      <button type="submit" data-testid="search" disabled={run.isPending}>
        Search
      </button>
      {run.isSuccess && (
        <>
          {' '}Found: <strong data-testid="search-count">{run.data.length}</strong>
          <ul>
            {run.data.map((f, i) => (
              <li key={i} data-testid="search-line">{`${f.sheetId} ${f.name} (${f.grade}) ${f.dueTotal}`}</li>
            ))}
          </ul>
        </>
      )}
      {run.isError && <p role="alert" data-testid="search-error">The search could not be run.</p>}
    </form>
  );
}

export const contribution = SheetBody.fill({ order: 13, Component: TreeSearch });
