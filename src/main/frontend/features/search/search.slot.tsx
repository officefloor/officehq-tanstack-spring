import { useEffect, useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';

/** One person found over the sheet's tree: their sheet, name and due-total (or n/a). */
type Found = { sheet: string; name: string; grade: string | null; dueTotal: string };

/**
 * Tree search: a box and a button listing every person on this sheet and every other sheet of its
 * tree whose name or an alias contains the typed text (case ignored), one line per person as
 * `<sheet id> <name> (<grade in force on that sheet's today>) <due-total>` — this sheet's people first in list order, then the other
 * sheets' by sheet id. It reads the store as it stands now; it writes nothing. The count is
 * cleared while a search runs, so two searches with the same result are still told apart.
 */
function TreeSearch({ sheetId }: { sheetId: string; user: string }) {
  const [text, setText] = useState('');
  const [found, setFound] = useState<Found[] | null>(null);
  useEffect(() => setFound(null), [sheetId]);
  const search = useMutation({
    mutationFn: (typed: string) =>
      getJson<Found[]>(`/api/sheets/${encodeURIComponent(sheetId)}/search?text=${encodeURIComponent(typed)}`),
    onMutate: () => setFound(null),
    onSuccess: (data) => setFound(data),
  });
  return (
    <section data-testid="search-panel">
      <h2>Search the tree</h2>
      <input
        data-testid="search-name"
        placeholder="Name or alias (blank for all)"
        value={text}
        onChange={(e) => setText(e.target.value)}
      />{' '}
      <button type="button" data-testid="search" disabled={search.isPending} onClick={() => search.mutate(text)}>
        Search
      </button>{' '}
      Found: <strong data-testid="search-count">{found ? found.length : ''}</strong>
      {search.isError && (
        <span role="alert" data-testid="search-error">
          The search could not be run.
        </span>
      )}
      <ul>
        {(found ?? []).map((f, i) => (
          <li key={i} data-testid="search-line">
            {`${f.sheet} ${f.grade ? `${f.name} (${f.grade})` : f.name} ${f.dueTotal}`}
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 89, Component: TreeSearch });
