import { useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { SheetMain } from '../../slots/defs/sheetMain';
import { fetchAuditLines } from './audit';

/** The audit viewer: a name filter, a show button and the sheet's audit lines, newest first. It
 *  reads what the audit file holds; it writes nothing. */
function AuditViewer({ sheetId }: { sheetId: string; user: string }) {
  const [filter, setFilter] = useState('');
  const [lines, setLines] = useState<string[]>([]);
  const show = useMutation({
    mutationFn: (name: string) => fetchAuditLines(sheetId, name),
    onMutate: () => setLines([]),
    onSuccess: (data) => setLines(data),
  });
  return (
    <section data-testid="audit-panel">
      <h2>Audit</h2>
      <input
        data-testid="audit-filter"
        placeholder="Name (blank for all)"
        value={filter}
        onChange={(e) => setFilter(e.target.value)}
      />{' '}
      <button
        type="button"
        data-testid="audit-show"
        disabled={show.isPending}
        onClick={() => show.mutate(filter.trim())}
      >
        Show
      </button>
      {show.isError && (
        <span role="alert" data-testid="audit-error">
          The audit could not be read.
        </span>
      )}
      <ul>
        {lines.map((line, i) => (
          <li key={i} data-testid="audit-line">
            {line}
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 90, Component: AuditViewer });
