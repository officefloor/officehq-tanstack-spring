import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { useClaims } from '../claims/useClaims';
import type { Claim } from '../claims/useClaims';
import type { Person } from './usePeople';

/** One dated thing about a person: its date, its kind's place within a date, a tie-break, and its text. */
type Entry = { date: string; kind: number; tie: number; text: string };

/**
 * A person's timeline: one line per dated thing about them, by date; within a date their grade
 * changes, then their claims (by their line text), then holds (in the order added), then
 * retirements, then unretirements. The first grade (from the beginning of time) has no date.
 */
export function timelineOf(person: Person, claims: Claim[]): string[] {
  const entries: Entry[] = [];
  for (const g of person.grades ?? []) {
    if (g.from !== null) entries.push({ date: g.from, kind: 0, tie: 0, text: `${g.from} grade ${g.grade}` });
  }
  for (const c of claims) {
    if (c.personId !== person.id) continue;
    entries.push({ date: c.date, kind: 1, tie: 0, text: `${c.date} claim ${c.amount} ${c.status}` });
  }
  (person.holds ?? []).forEach((h, i) =>
    entries.push({ date: h.from, kind: 2, tie: i, text: h.to ? `${h.from} hold to ${h.to}` : `${h.from} hold` }),
  );
  const retirements = person.retirements ?? [];
  retirements.forEach((r, i) => {
    entries.push({ date: r.from, kind: 3, tie: i, text: `${r.from} retired` });
    entries.push({ date: r.to, kind: 4, tie: i, text: `${r.to} unretired` });
  });
  if (person.retiredFrom) {
    entries.push({ date: person.retiredFrom, kind: 3, tie: retirements.length, text: `${person.retiredFrom} retired` });
  }
  entries.sort((a, b) =>
    a.date < b.date ? -1 : a.date > b.date ? 1 : a.kind - b.kind || a.tie - b.tie || (a.text < b.text ? -1 : a.text > b.text ? 1 : 0),
  );
  return entries.map((e) => e.text);
}

function PersonTimeline({ sheetId, person }: { sheetId: string; person: Person }) {
  const claims = useClaims(sheetId).data ?? [];
  return (
    <td>
      <ul>
        {timelineOf(person, claims).map((line, i) => (
          <li key={i} data-testid="person-timeline-line">
            {line}
          </li>
        ))}
      </ul>
    </td>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 36, Component: () => <th>Timeline</th> }),
  PersonCells.fill({ order: 36, Component: PersonTimeline }),
];
