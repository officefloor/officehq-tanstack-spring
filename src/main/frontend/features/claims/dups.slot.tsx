import { useState } from 'react';
import { HomePage } from '../../slots/defs/homePage';
import { usePeople } from '../people/people';
import { format, hundredths } from '../rates/rates';
import { useClaims } from './claims';

/** One group of duplicate claims: a person's claims of the same date and amount. */
type Dup = { name: string; date: string; amount: bigint; count: number };

// The duplicate claims: for each person, date and amount with two or more claims (VOID and DELETED claims left out),
// one line `<name> <date> <amount> x<count>` — people in list order, then by date, then by amount (lowest first).
// Shown once "Show duplicates" is pressed, and kept up to date with the sheet from then on.
function DuplicateClaims({ sheet }: { sheet: string }) {
  const [shown, setShown] = useState(false);
  const claims = useClaims(sheet).data ?? [];
  const people = usePeople(sheet).data ?? [];
  const dups: Dup[] = [];
  if (shown) {
    for (const p of people) {
      const groups = new Map<string, Dup>();
      for (const c of claims) {
        if (c.personId !== p.id || c.status === 'VOID' || c.status === 'DELETED') continue;
        const amount = hundredths(c.amount);
        const key = `${c.date} ${amount}`;
        const g = groups.get(key);
        if (g) g.count++;
        else groups.set(key, { name: p.name, date: c.date, amount, count: 1 });
      }
      const mine = [...groups.values()].filter((g) => g.count >= 2);
      mine.sort((a, b) => (a.date < b.date ? -1 : a.date > b.date ? 1 : a.amount < b.amount ? -1 : a.amount > b.amount ? 1 : 0));
      dups.push(...mine);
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
          {dups.map((d) => (
            <li key={`${d.name}|${d.date}|${d.amount}`} data-testid="dup-line">
              {`${d.name} ${d.date} ${format(d.amount)} x${d.count}`}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

export const contribution = HomePage.fill({ order: 41.6, Component: DuplicateClaims });
