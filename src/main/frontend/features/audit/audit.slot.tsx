import { useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser } from '../session/session';
import { fetchAuditLines } from './audit';

// The audit viewer: a filter entry, a show button and the sheet's audit lines, newest first. It
// reads what the audit file holds; it writes nothing.
function AuditViewer({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const [filter, setFilter] = useState('');
  const show = useMutation({ mutationFn: (name: string) => fetchAuditLines(sheetId, name, user) });
  const lines = show.data ?? [];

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
        <label>
          Person{' '}
          <input data-testid="audit-filter" value={filter} onChange={(e) => setFilter(e.target.value)} />
        </label>{' '}
        <button type="submit" data-testid="audit-show" disabled={show.isPending}>
          Show
        </button>
        {show.isError && (
          <span data-testid="audit-error" role="alert">
            The audit lines could not be read.
          </span>
        )}
      </form>
      <ol data-testid="audit-lines">
        {lines.map((l, i) => (
          <li key={i} data-testid="audit-line">
            {l}
          </li>
        ))}
      </ol>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 30, Component: AuditViewer });
