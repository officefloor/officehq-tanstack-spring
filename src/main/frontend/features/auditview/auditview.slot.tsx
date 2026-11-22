import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { SheetPanels } from '../../slots/defs/sheetPanels';

const auditPath = (sheet: string, name: string) =>
  `/api/sheets/${encodeURIComponent(sheet)}/audit?name=${encodeURIComponent(name)}`;

/**
 * The audit viewer: the sheet's audit lines as the audit file holds them, newest first; with a
 * name in the filter, only the lines about that person (name= or person=), then those of the
 * sheet's descendants (sheets by id), then — for a person transferred here — the lines about them
 * from the sheet they came from. Read on each "Show".
 */
function AuditViewer({ sheet }: { user: string; sheet: string }) {
  const [filter, setFilter] = useState('');
  const [lines, setLines] = useState<string[]>([]);
  const [error, setError] = useState('');

  const show = useMutation({
    mutationFn: (name: string) => getJson<string[]>(auditPath(sheet, name)),
    onSuccess: (read) => setLines(read),
    onError: () => setError('The audit lines could not be read.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    setLines([]);
    show.mutate(filter.trim());
  };

  return (
    <section data-testid="audit-panel">
      <h2>Audit</h2>
      <form onSubmit={submit}>
        <input
          data-testid="audit-filter"
          placeholder="Person's name (blank: all)"
          value={filter}
          onChange={(e) => {
            setFilter(e.target.value);
            setError('');
          }}
        />{' '}
        <button type="submit" data-testid="audit-show" disabled={show.isPending}>
          Show
        </button>
        {error && (
          <p role="alert" data-testid="audit-error">
            {error}
          </p>
        )}
      </form>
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

export const contribution = SheetPanels.fill({ order: 90, Component: AuditViewer });
