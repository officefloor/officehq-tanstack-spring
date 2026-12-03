import { useState, type FormEvent } from 'react';
import { SheetView } from '../../slots/defs/sheetView';
import { useAuditView } from './useAuditView';

/**
 * The audit viewer: a filter (blank: every line of the sheet; a name: the lines about that person)
 * and the button that shows the lines the audit file holds, newest first. The old list is gone
 * while the file is read again.
 */
function AuditViewer({ sheetId }: { sheetId: string }) {
  const show = useAuditView(sheetId);
  const [filter, setFilter] = useState('');

  const submit = (e: FormEvent) => {
    e.preventDefault();
    show.reset();
    show.mutate(filter);
  };

  return (
    <section data-testid="audit-viewer">
      <h2>Audit</h2>
      <form onSubmit={submit}>
        <label>
          Person{' '}
          <input
            data-testid="audit-filter"
            placeholder="blank: everyone"
            value={filter}
            onChange={(e) => setFilter(e.target.value)}
          />
        </label>{' '}
        <button type="submit" data-testid="audit-show" disabled={show.isPending}>
          Show
        </button>
        {show.isError && (
          <p role="alert" data-testid="audit-error">
            The audit could not be read.
          </p>
        )}
      </form>
      <ol data-testid="audit-list">
        {(show.data ?? []).map((line, i) => (
          <li key={i} data-testid="audit-line">
            {line}
          </li>
        ))}
      </ol>
    </section>
  );
}

export const contribution = SheetView.fill({ order: 9.9, Component: AuditViewer });
