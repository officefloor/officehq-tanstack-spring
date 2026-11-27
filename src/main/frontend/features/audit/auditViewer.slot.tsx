import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { getJson } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from '../session/session';

// Audit viewer: reads the sheet's lines back from the audit file exactly as it holds them, newest
// first. With a name in the filter, only the lines about that person (name= or person= that name,
// case and surrounding spaces ignored), followed — for a person transferred here — by the lines
// about them from the sheet they came from, newest first. It keeps no record of its own: each show re-reads the file.

function AuditViewer() {
  const [sheet] = useCurrentSheet();
  // nothing shown and nothing typed for each sheet loaded
  return <AuditViewerPanel key={sheet} />;
}

function AuditViewerPanel() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const [filter, setFilter] = useState('');
  const show = useMutation({
    mutationFn: (name: string) =>
      getJson<string[]>(
        `/api/sheets/${encodeURIComponent(sheet)}/audit?name=${encodeURIComponent(name.trim())}`,
      ),
  });

  if (!user || !sheet) return null;

  const submit = (e: FormEvent) => {
    e.preventDefault();
    // the old list goes as soon as show is pressed again
    show.reset();
    show.mutate(filter);
  };

  return (
    <section data-testid="audit-viewer">
      <h2>Audit</h2>
      <form onSubmit={submit}>
        <input
          data-testid="audit-filter"
          placeholder="Person's name (blank: every line)"
          value={filter}
          onChange={(e) => {
            setFilter(e.target.value);
            show.reset();
          }}
        />
        <button type="submit" data-testid="audit-show" disabled={show.isPending}>
          Show
        </button>
        {show.isError && <span data-testid="audit-error">The audit could not be read.</span>}
      </form>
      {show.isSuccess && (
        <ol data-testid="audit-lines">
          {show.data.map((line, i) => (
            <li key={i} data-testid="audit-line">
              {line}
            </li>
          ))}
        </ol>
      )}
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 95, Component: AuditViewer });
