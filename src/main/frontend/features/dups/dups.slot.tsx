import { useState } from 'react';
import { HomeMain } from '../../slots/defs/homeMain';
import { usePeople } from '../people/people';
import type { Person } from '../people/people';
import { useClaims } from '../claims/claims';
import type { Claim } from '../claims/claims';

/** One group of duplicate claims: a person's claims on one date for one amount. */
export type DupLine = { personId: number; name: string; date: string; amount: string; count: number };

/** The sheet's duplicate claims: per person, date and amount with two or more claims (VOID and
 *  DELETED claims left out), people in list order, then by date, then by amount. */
export function duplicateClaims(people: Person[], claims: Claim[]): DupLine[] {
  const lines: DupLine[] = [];
  for (const p of people) {
    const groups = new Map<string, { date: string; amount: string; count: number }>();
    for (const c of claims) {
      if (c.personId !== p.id || c.status === 'VOID' || c.status === 'DELETED') continue;
      const key = `${c.date}|${c.amount}`;
      const g = groups.get(key);
      if (g) g.count += 1;
      else groups.set(key, { date: c.date, amount: c.amount, count: 1 });
    }
    const own = [...groups.values()]
      .filter((g) => g.count >= 2)
      .sort((a, b) => (a.date < b.date ? -1 : a.date > b.date ? 1 : Number(a.amount) - Number(b.amount)));
    for (const g of own) lines.push({ personId: p.id, name: p.name, ...g });
  }
  return lines;
}

// The duplicate claims, listed when asked for, one line each as "<name> <date> <amount> x<count>".
function Dups({ sheetId }: { sheetId: string }) {
  const [shown, setShown] = useState(false);
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const lines = shown ? duplicateClaims(people, claims) : [];
  return (
    <section data-testid="dups">
      <button type="button" data-testid="dups-show" onClick={() => setShown(true)}>
        Show duplicate claims
      </button>
      {shown && (
        <ul data-testid="dup-lines">
          {lines.map((l) => (
            <li key={`${l.personId}|${l.date}|${l.amount}`} data-testid="dup-line">
              {l.name} {l.date} {l.amount} x{l.count}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 25, Component: Dups });
