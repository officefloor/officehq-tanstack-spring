import { useState } from 'react';
import type { FormEvent } from 'react';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet } from '../sheet/sheetQuery';
import { fetchAuditLines } from './auditQuery';

// The audit viewer: a filter entry, a show button and the list of the sheet's audit lines, read
// from the audit file each time the button is pressed (newest first). A blank filter lists every
// line; a name lists only the lines about that person.
function AuditView() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const [filter, setFilter] = useState('');
  const [shown, setShown] = useState<{ sheetId: string; lines: string[] } | null>(null);
  const [error, setError] = useState('');

  const show = useSingleMutation({
    mutationFn: (name: string) => fetchAuditLines(sheetId, name, user),
    onSuccess: (lines) => setShown({ sheetId, lines }),
    onError: () => setError('The audit could not be read.'),
  });

  if (!user || !sheet.data) return null;

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    setShown(null);
    show.mutate(filter);
  };
  const lines = shown && shown.sheetId === sheetId ? shown.lines : [];

  return (
    <section data-testid="audit-view">
      <h2>Audit</h2>
      <form onSubmit={submit}>
        <label>
          Person{' '}
          <input
            data-testid="audit-filter"
            value={filter}
            onChange={(e) => {
              setFilter(e.target.value);
              setError('');
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="audit-show" disabled={show.isPending}>
          Show
        </button>
        {error && (
          <span data-testid="audit-error" role="alert">
            {error}
          </span>
        )}
      </form>
      <ol>
        {lines.map((line, i) => (
          <li key={i} data-testid="audit-line">
            <code>{line}</code>
          </li>
        ))}
      </ol>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 95, Component: AuditView });
