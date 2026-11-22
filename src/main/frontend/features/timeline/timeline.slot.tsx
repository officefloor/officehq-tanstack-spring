import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import type { Person } from '../people/people';
import { useClaims } from '../claims/claims';
import type { Claim } from '../claims/claims';

/** Within one date: grade changes, then claims, then holds, then retirements, then unretirements. */
type Entry = { date: string; rank: number; text: string };

/**
 * A person's timeline: one line per dated thing about them, in date order, as
 * "<date> grade <grade>", "<date> claim <amount> <status>", "<date> hold [to <date>]",
 * "<date> retired" and "<date> unretired". Lines of the same date and kind are in the order of
 * their text.
 */
export function timelineOf(person: Person, claims: Claim[]): string[] {
  const entries: Entry[] = [];
  for (const g of person.grades ?? []) entries.push({ date: g.from, rank: 0, text: `grade ${g.grade}` });
  for (const c of claims) {
    if (c.personId === person.id) entries.push({ date: c.date, rank: 1, text: `claim ${c.amount} ${c.status}` });
  }
  for (const h of person.holds) entries.push({ date: h.from, rank: 2, text: h.to ? `hold to ${h.to}` : 'hold' });
  for (const r of person.pastRetirements) {
    entries.push({ date: r.from, rank: 3, text: 'retired' });
    entries.push({ date: r.to, rank: 4, text: 'unretired' });
  }
  if (person.retiredFrom) entries.push({ date: person.retiredFrom, rank: 3, text: 'retired' });
  const cmp = (a: string, b: string) => (a < b ? -1 : a > b ? 1 : 0);
  entries.sort((a, b) => cmp(a.date, b.date) || a.rank - b.rank || cmp(a.text, b.text));
  return entries.map((e) => `${e.date} ${e.text}`);
}

function TimelineCell({ sheet, person }: { user: string; sheet: string; person: Person }) {
  const claims = useClaims(sheet);
  const lines = timelineOf(person, claims.data ?? []);
  return (
    <td>
      {lines.length > 0 && (
        <ol>
          {lines.map((line, i) => (
            <li key={i} data-testid="person-timeline-line">
              {line}
            </li>
          ))}
        </ol>
      )}
    </td>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 98, Component: () => <th>Timeline</th> }),
  PersonCells.fill({ order: 98, Component: TimelineCell }),
];
