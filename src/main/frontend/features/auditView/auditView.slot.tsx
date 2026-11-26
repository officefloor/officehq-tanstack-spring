import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { SheetBody } from '../../slots/defs/sheetBody';

/** One press of Show: the filter it asked for, and which press it was (so a repeat re-reads). */
type Shown = { filter: string; press: number };

// The audit viewer: the sheet's lines read back from the audit file, newest first. A blank filter
// lists them all; a name lists only the lines about that person (name= or person=, compared as
// names are), followed by the matching lines of the sheet's descendants (sheets by id), then those
// from the sheet the person came from. Each press of Show reads the file afresh; the viewer keeps no record of its own.
function AuditView({ sheetId }: { sheetId: string; user: string }) {
  const [filter, setFilter] = useState('');
  const [shown, setShown] = useState<Shown | null>(null);

  const lines = useQuery({
    queryKey: ['sheet', sheetId, 'audit', shown?.filter ?? '', shown?.press ?? 0] as const,
    queryFn: () =>
      getJson<string[]>(
        `/api/sheets/${encodeURIComponent(sheetId)}/audit?filter=${encodeURIComponent(shown?.filter ?? '')}`,
      ),
    enabled: shown !== null,
    gcTime: 0,
  });

  return (
    <section data-testid="audit-panel">
      <h2>Audit</h2>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          setShown((s) => ({ filter, press: (s?.press ?? 0) + 1 }));
        }}
      >
        <label>
          Person{' '}
          <input data-testid="audit-filter" value={filter} onChange={(e) => setFilter(e.target.value)} />
        </label>{' '}
        <button type="submit" data-testid="audit-show" disabled={lines.isFetching}>
          Show
        </button>
        {lines.isError && (
          <span role="alert" data-testid="audit-error">
            {' '}The audit could not be read.
          </span>
        )}
      </form>
      <ol data-testid="audit-list">
        {(lines.data ?? []).map((line, i) => (
          <li key={i} data-testid="audit-line">
            {line}
          </li>
        ))}
      </ol>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 99, Component: AuditView });
