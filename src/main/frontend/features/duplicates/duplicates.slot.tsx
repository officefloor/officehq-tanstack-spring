import { useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { SheetMain } from '../../slots/defs/sheetMain';
import { fetchDuplicates } from './duplicates';

/** The sheet's duplicate claims (VOID and DELETED left out). It writes nothing. */
function DuplicatesPanel({ sheetId }: { sheetId: string; user: string }) {
  const [lines, setLines] = useState<string[]>([]);
  const show = useMutation({
    mutationFn: () => fetchDuplicates(sheetId),
    onMutate: () => setLines([]),
    onSuccess: (data) => setLines(data),
  });
  return (
    <section data-testid="dups-panel">
      <h2>Duplicate claims</h2>
      <button type="button" data-testid="dups-show" disabled={show.isPending} onClick={() => show.mutate()}>
        Show
      </button>
      {show.isError && (
        <span role="alert" data-testid="dups-error">
          The duplicate claims could not be read.
        </span>
      )}
      <ul>
        {lines.map((line) => (
          <li key={line} data-testid="dup-line">
            {line}
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 92, Component: DuplicatesPanel });
