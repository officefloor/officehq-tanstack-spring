import { useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { HomePage } from '../../slots/defs/homePage';

// The audit viewer: the sheet's audit lines exactly as the file holds them, newest first, read when Show is pressed.
// A name in the filter lists only the lines about that person (name= or person= that name, as names are compared).
// It reads the file; it records nothing.
function AuditViewer({ sheet }: { sheet: string }) {
  const [filter, setFilter] = useState('');
  const show = useMutation({
    mutationFn: (name: string) =>
      getJson<string[]>(`/api/sheets/${encodeURIComponent(sheet)}/audit?name=${encodeURIComponent(name)}`),
  });

  return (
    <section data-testid="audit-viewer">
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
          placeholder="Person name (blank for all)"
          value={filter}
          onChange={(e) => setFilter(e.target.value)}
        />{' '}
        <button type="submit" data-testid="audit-show" disabled={show.isPending}>
          Show
        </button>
        {show.isError && (
          <span data-testid="audit-error" role="alert">
            {' '}The audit could not be read.
          </span>
        )}
      </form>
      {show.isSuccess && (
        <ol data-testid="audit-lines">
          {show.data.map((line, i) => (
            <li key={i} data-testid="audit-line">
              <code>{line}</code>
            </li>
          ))}
        </ol>
      )}
    </section>
  );
}

export const contribution = HomePage.fill({ order: 50, Component: AuditViewer });
