import { useState } from 'react';
import { SheetBody } from '../../slots/defs/sheetBody';
import { usePeople } from '../people/usePeople';
import { hundredths } from '../rates/useRates';
import { useClaims } from './useClaims';

const cmp = (a: bigint, b: bigint) => (a < b ? -1 : a > b ? 1 : 0);

type DupLine = { key: string; name: string; date: string; amount: string; count: number };

// Duplicate claims: for each person, date and amount with two or more claims (VOID and DELETED
// claims left out), one line `<name> <date> <amount> x<count>` — people in list order, then by
// date, then by amount. Shown once its button is pressed, from the sheet's claims as loaded.
function DuplicateClaims({ sheetId }: { sheetId: string; user: string }) {
  const [shown, setShown] = useState(false);
  const claims = useClaims(sheetId);
  const people = usePeople(sheetId);

  const lines: DupLine[] = [];
  if (shown) {
    const live = (claims.data ?? []).filter((c) => c.status !== 'VOID' && c.status !== 'DELETED');
    for (const person of people.data ?? []) {
      const groups = new Map<string, { date: string; amount: string; count: number }>();
      for (const c of live) {
        if (c.personId !== person.id) continue;
        const key = `${c.date}|${c.amount}`;
        const g = groups.get(key);
        if (g) g.count += 1;
        else groups.set(key, { date: c.date, amount: c.amount, count: 1 });
      }
      [...groups.values()]
        .filter((g) => g.count >= 2)
        .sort((a, b) => a.date.localeCompare(b.date) || cmp(hundredths(a.amount), hundredths(b.amount)))
        .forEach((g) =>
          lines.push({ key: `${person.id}|${g.date}|${g.amount}`, name: person.name, ...g }),
        );
    }
  }

  return (
    <section data-testid="dups">
      <h2>Duplicate claims</h2>
      <button type="button" data-testid="dups-show" onClick={() => setShown(true)}>
        Show duplicates
      </button>
      {shown && (
        <ul>
          {lines.map((l) => (
            <li key={l.key} data-testid="dup-line">
              {`${l.name} ${l.date} ${l.amount} x${l.count}`}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 34, Component: DuplicateClaims });
