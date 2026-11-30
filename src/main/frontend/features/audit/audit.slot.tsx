import { useState } from 'react';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useAuditView } from './audit';

/** The audit viewer: a person's name to filter by (blank: every line), the show button, and the sheet's audit lines, newest first. */
function AuditViewer({ sheet }: { sheet: string }) {
  const view = useAuditView(sheet);
  const [filter, setFilter] = useState('');
  return (
    <section data-testid="audit-viewer">
      <h2>Audit</h2>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          view.reset();
          view.mutate(filter);
        }}
      >
        <label>
          Person{' '}
          <input
            data-testid="audit-filter"
            placeholder="(all)"
            size={20}
            value={filter}
            onChange={(e) => {
              setFilter(e.target.value);
              view.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="audit-show" disabled={view.isPending}>
          Show
        </button>
        {view.isError && <p data-testid="audit-error">Could not read the audit file.</p>}
      </form>
      <ol data-testid="audit-lines">
        {(view.data ?? []).map((line, i) => (
          <li key={i} data-testid="audit-line">
            {line}
          </li>
        ))}
      </ol>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 40, Component: AuditViewer });
