import { useState } from 'react';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { SheetView } from '../../slots/defs/sheetView';
import { usePeople, type Person } from '../people/usePeople';
import { useDueTotals } from '../rates/rates.slot';
import { money } from '../rates/useRates';

function SnapshotsHead() {
  return <th>Snapshots</th>;
}

/**
 * The person's snapshot lines: one per SNAPSHOT written for them as the sheet's today changed,
 * oldest first, as "<the day being left> <due-total>".
 */
function PersonSnapshots({ sheetId, personId }: { sheetId: string; personId: number }) {
  const person = (usePeople(sheetId).data ?? []).find((p) => p.id === personId);
  return (
    <td>
      <ul>
        {(person?.snapshots ?? []).map((s, i) => (
          <li key={i} data-testid="person-snapshot-line">
            {`${s.day} ${s.dueTotal}`}
          </li>
        ))}
      </ul>
    </td>
  );
}

/** The due-total of the SNAPSHOT written for the person when the sheet's today was changed away
 *  from the day (the latest such, should the day have been left more than once); '' for none. */
function snapshotOn(person: Person, day: string): string {
  const found = person.snapshots.filter((s) => s.day === day);
  return found.length === 0 ? '' : found[found.length - 1].dueTotal;
}

/**
 * Compares two snapshot dates: per person in list order "<name> <then> <now>", `then` the
 * snapshot's due-total for the from-date, `now` the one for the to-date or, when the to-date is
 * blank, the person's due-total now; a missing figure is empty and the line is trimmed.
 */
function SnapshotCompare({ sheetId }: { sheetId: string }) {
  const people = usePeople(sheetId).data ?? [];
  const dueOfPerson = useDueTotals(sheetId);
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [compared, setCompared] = useState<{ from: string; to: string } | null>(null);

  const lines = compared === null
    ? []
    : people.map((p) => {
        const then = snapshotOn(p, compared.from);
        let now: string;
        if (compared.to === '') {
          const due = dueOfPerson(p.id);
          now = due === null ? 'n/a' : money(due);
        } else {
          now = snapshotOn(p, compared.to);
        }
        return [p.name, then, now].join(' ').trim();
      });

  return (
    <section>
      <h3>Compare snapshots</h3>
      <input data-testid="snapshot-from" type="text" placeholder="from yyyy-mm-dd" value={from}
        onChange={(e) => { setFrom(e.target.value); setCompared(null); }} />
      <input data-testid="snapshot-to" type="text" placeholder="to yyyy-mm-dd (blank: now)" value={to}
        onChange={(e) => { setTo(e.target.value); setCompared(null); }} />
      <button type="button" data-testid="snapshot-compare"
        onClick={() => setCompared({ from: from.trim(), to: to.trim() })}>
        Compare
      </button>
      <ul>
        {lines.map((line, i) => (
          <li key={i} data-testid="snapshot-line">{line}</li>
        ))}
      </ul>
    </section>
  );
}

export const contributions = [
  SheetView.fill({ order: 11.5, Component: SnapshotCompare }),
  PersonHead.fill({ order: 15.2, Component: SnapshotsHead }),
  PersonRow.fill({ order: 15.2, Component: PersonSnapshots }),
];
