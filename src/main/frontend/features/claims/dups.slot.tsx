import { useState } from 'react';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet } from '../sheet/sheetQuery';
import { usePeople } from '../people/peopleQuery';
import type { Person } from '../people/peopleQuery';
import { toCents, useClaims } from './claimsQuery';
import type { Claim } from './claimsQuery';

/**
 * The duplicate claims: for each person, date and amount with two or more claims (VOID and DELETED
 * claims left out), one line `<name> <date> <amount> x<count>` — people in list order, then by date,
 * then by amount (by value).
 */
export function duplicateLines(people: Person[], claims: Claim[]): string[] {
  const lines: string[] = [];
  for (const p of people) {
    const groups = new Map<string, { date: string; amount: string; count: number }>();
    for (const c of claims) {
      if (c.personId !== p.id || c.status === 'VOID' || c.status === 'DELETED') continue;
      const key = `${c.date}|${toCents(c.amount)}`;
      const g = groups.get(key);
      if (g) g.count += 1;
      else groups.set(key, { date: c.date, amount: c.amount, count: 1 });
    }
    const dups = [...groups.values()]
      .filter((g) => g.count >= 2)
      .sort((a, b) => (a.date < b.date ? -1 : a.date > b.date ? 1 : toCents(a.amount) - toCents(b.amount)));
    for (const g of dups) lines.push(`${p.name} ${g.date} ${g.amount} x${g.count}`);
  }
  return lines;
}

// The "Duplicate claims" panel: a button that shows the sheet's duplicate claims as they stand now.
function Dups() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const claims = useClaims(sheetId, user, sheet.isSuccess);
  const people = usePeople(sheetId, user, sheet.isSuccess);
  const [shown, setShown] = useState(false);

  if (!user || !sheet.data) return null;

  // shown from what is loaded (kept fresh by the changes that invalidate it), re-read in the background
  const show = () => {
    setShown(true);
    void claims.refetch();
    void people.refetch();
  };

  const lines = shown && claims.data && people.data ? duplicateLines(people.data, claims.data) : [];

  return (
    <section data-testid="dups">
      <button type="button" data-testid="dups-show" onClick={show}>
        Show duplicate claims
      </button>
      <ul>
        {lines.map((l, i) => (
          <li key={i} data-testid="dup-line">
            {l}
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 23, Component: Dups });
