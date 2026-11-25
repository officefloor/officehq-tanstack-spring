import { useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { SheetBody } from '../../slots/defs/sheetBody';

/**
 * The audit viewer: on "Show", the sheet's audit lines exactly as the audit file holds them,
 * newest first. A name in the filter keeps only the lines carrying name=<it> or person=<it>,
 * then adds those of the sheet's descendants (sheets by id) and of a transferred person's origin
 * (case and surrounding spaces ignored). It reads the file; it records nothing.
 */
function AuditViewer({ sheetId }: { sheetId: string; user: string }) {
  const [filter, setFilter] = useState('');
  const show = useMutation({
    mutationFn: (person: string) => {
      const q = person.trim() === '' ? '' : `?person=${encodeURIComponent(person)}`;
      return getJson<string[]>(`/api/sheets/${encodeURIComponent(sheetId)}/audit${q}`);
    },
  });

  return (
    <section>
      <h2>Audit</h2>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          show.reset();
          show.mutate(filter);
        }}
      >
        <input
          data-testid="audit-filter"
          placeholder="Person (blank for all)"
          value={filter}
          onChange={(e) => setFilter(e.target.value)}
        />{' '}
        <button type="submit" data-testid="audit-show" disabled={show.isPending}>
          Show
        </button>
        {show.isError && (
          <span role="alert" data-testid="audit-error">
            {' '}
            The audit could not be read.
          </span>
        )}
      </form>
      <ol>
        {(show.data ?? []).map((line, i) => (
          <li key={i} data-testid="audit-line">
            {line}
          </li>
        ))}
      </ol>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 90, Component: AuditViewer });
