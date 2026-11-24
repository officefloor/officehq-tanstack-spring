import { useState } from 'react';
import { HomeMain } from '../../slots/defs/homeMain';
import { usePeople } from '../people/people';
import type { Person } from '../people/people';
import { usePeopleDue } from '../people/due';
import { showDue } from '../rates/rates';

/** The person's due-total as the SNAPSHOT written when the sheet's today was changed away from the
 *  day left it ('' when there is none; the latest when there are several; 'n/a' when it was n/a). */
function snapshotOn(p: Person, day: string): string {
  const lines = (p.snapshots ?? []).filter((s) => s.day === day);
  if (lines.length === 0) return '';
  return lines[lines.length - 1].dueTotal ?? 'n/a';
}

// Compares two snapshot dates: per person in list order, `<name> <then> <now>`, `then` from the
// snapshot of the from-date and `now` from that of the to-date (or the due-total now when blank).
function SnapshotCompare({ sheetId }: { sheetId: string }) {
  const people = usePeople(sheetId).data ?? [];
  const { dueById } = usePeopleDue(sheetId);
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [compared, setCompared] = useState<{ from: string; to: string } | undefined>(undefined);

  const lines =
    compared === undefined
      ? []
      : people.map((p) => {
          const then = snapshotOn(p, compared.from);
          const now = compared.to === '' ? showDue(dueById.get(p.id)) : snapshotOn(p, compared.to);
          return `${p.name} ${then} ${now}`.trim();
        });

  return (
    <section data-testid="snapshot-compare-panel">
      <h2>Compare snapshots</h2>
      <label>
        From{' '}
        <input data-testid="snapshot-from" type="text" placeholder="YYYY-MM-DD" value={from} onChange={(e) => setFrom(e.target.value)} />
      </label>{' '}
      <label>
        To{' '}
        <input data-testid="snapshot-to" type="text" placeholder="YYYY-MM-DD (blank: now)" value={to} onChange={(e) => setTo(e.target.value)} />
      </label>{' '}
      <button type="button" data-testid="snapshot-compare" onClick={() => setCompared({ from: from.trim(), to: to.trim() })}>
        Compare
      </button>
      <ul data-testid="snapshot-lines">
        {lines.map((l, i) => (
          <li key={i} data-testid="snapshot-line">{l}</li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 10.5, Component: SnapshotCompare });
