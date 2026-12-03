import { useState } from 'react';
import { SheetView } from '../../slots/defs/sheetView';
import { useClaims } from '../claims/useClaims';
import { hundredths } from '../rates/useRates';
import { usePeople } from '../people/usePeople';

type DupLine = { key: string; text: string };

/**
 * The sheet's duplicate claims: for each person, date and amount with two or more claims (VOID and
 * DELETED claims left out), "<name> <date> <amount> x<count>"; people in list order, then by date,
 * then by amount.
 */
export function useDuplicateClaims(sheetId: string): DupLine[] {
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const lines: DupLine[] = [];
  for (const person of people) {
    const groups = new Map<string, { date: string; amount: string; count: number }>();
    for (const c of claims) {
      if (c.personId !== person.id || c.status === 'VOID' || c.status === 'DELETED') continue;
      const key = `${c.date}|${hundredths(c.amount)}`;
      const g = groups.get(key);
      if (g) g.count++;
      else groups.set(key, { date: c.date, amount: c.amount, count: 1 });
    }
    [...groups.values()]
      .filter((g) => g.count >= 2)
      .sort((a, b) => a.date.localeCompare(b.date) || Number(hundredths(a.amount) - hundredths(b.amount)))
      .forEach((g) =>
        lines.push({ key: `${person.id}|${g.date}|${g.amount}`, text: `${person.name} ${g.date} ${g.amount} x${g.count}` }),
      );
  }
  return lines;
}

function DuplicateClaims({ sheetId }: { sheetId: string }) {
  const [shown, setShown] = useState(false);
  const lines = useDuplicateClaims(sheetId);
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
              {l.text}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

export const contribution = SheetView.fill({ order: 90, Component: DuplicateClaims });
