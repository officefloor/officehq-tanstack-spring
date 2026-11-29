import { useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { HomePage } from '../../slots/defs/homePage';
import { usePersonDues } from '../rates/due.slot';
import { NA, format } from '../rates/rates';
import { useFigures } from '../locale/locale';
import { usePeople, type Person } from './people';

type Pressed = { from: string; to: string; n: number };

/** The due-total of the person's SNAPSHOT written when the sheet's today was changed away from a day (the latest
 *  one, should it have been left more than once); undefined when there is none. */
function snapshotOn(person: Person, day: string): string | undefined {
  const on = (person.snapshots ?? []).filter((s) => s.day === day);
  return on.length === 0 ? undefined : on[on.length - 1].dueTotal;
}

// Compares two snapshot dates: one line per person in list order, "<name> <then> <now>" — then: their snapshot on
// the from-date; now: their snapshot on the to-date, or their due-total now when the to-date is blank. A missing
// snapshot is an empty figure, and each line is trimmed.
function SnapshotCompare({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const fig = useFigures();
  const people = usePeople(sheet);
  const dues = usePersonDues(sheet);
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [pressed, setPressed] = useState<Pressed | undefined>(undefined);

  const lines = pressed === undefined ? [] : (people.data ?? []).map((p) => {
    const then = snapshotOn(p, pressed.from);
    let now: string | undefined;
    if (pressed.to === '') {
      const due = dues.get(p.id);
      now = due === undefined ? NA : format(due);
    } else {
      now = snapshotOn(p, pressed.to);
    }
    return `${p.name} ${then === undefined ? '' : fig(then)} ${now === undefined ? '' : fig(now)}`.trimEnd();
  });

  return (
    <section data-testid="snapshot-panel">
      <form onSubmit={(e) => {
          e.preventDefault();
          setPressed((prev) => ({ from: from.trim(), to: to.trim(), n: (prev?.n ?? 0) + 1 }));
          void qc.invalidateQueries({ queryKey: ['sheet', sheet] }); // re-read what the store holds now
        }}>
        Compare snapshots:{' '}
        <input type="date" data-testid="snapshot-from" value={from} onChange={(e) => setFrom(e.target.value)} />{' '}
        <input type="date" data-testid="snapshot-to" value={to} onChange={(e) => setTo(e.target.value)} />{' '}
        <button type="submit" data-testid="snapshot-compare">Compare</button>
      </form>
      <ul>
        {lines.map((l, i) => <li key={`${pressed?.n}-${i}`} data-testid="snapshot-line">{l}</li>)}
      </ul>
    </section>
  );
}

export const contribution = HomePage.fill({ order: 21.4, Component: SnapshotCompare });
