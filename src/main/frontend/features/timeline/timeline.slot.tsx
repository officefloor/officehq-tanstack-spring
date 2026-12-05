import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import { useClaims, type Claim } from '../claims/claimsQuery';
import type { Person } from '../people/peopleQuery';

/** Within a date, the order kinds of thing come in: grade changes, claims, holds, retirements,
 *  unretirements. */
const KIND_ORDER = { grade: 0, claim: 1, hold: 2, retired: 3, unretired: 4 } as const;

type Entry = { date: string; kind: keyof typeof KIND_ORDER; seq: number; text: string };

/** The person's timeline: one line per dated thing about them, in date order; on one date, grade
 *  changes, then claims (by their line, as text), then holds, then retirements, then unretirements. A
 *  grade or hold from the beginning of time has no date and is left out. */
export function timelineOf(person: Person, claims: Claim[]): string[] {
  const entries: Entry[] = [];
  person.grades.forEach((g, i) => {
    if (g.from) entries.push({ date: g.from, kind: 'grade', seq: i, text: `grade ${g.grade}` });
  });
  claims
    .filter((c) => c.personId === person.id)
    .forEach((c) =>
      entries.push({ date: c.date, kind: 'claim', seq: c.id, text: `claim ${c.amount} ${c.status}` }),
    );
  person.holds.forEach((h, i) => {
    if (h.from) entries.push({ date: h.from, kind: 'hold', seq: i, text: h.to ? `hold to ${h.to}` : 'hold' });
  });
  person.pastRetirements.forEach((r, i) => {
    entries.push({ date: r.from, kind: 'retired', seq: i, text: 'retired' });
    entries.push({ date: r.to, kind: 'unretired', seq: i, text: 'unretired' });
  });
  if (person.retiredFrom) {
    entries.push({ date: person.retiredFrom, kind: 'retired', seq: person.pastRetirements.length, text: 'retired' });
  }
  entries.sort(
    (a, b) =>
      (a.date < b.date ? -1 : a.date > b.date ? 1 : 0) ||
      KIND_ORDER[a.kind] - KIND_ORDER[b.kind] ||
      (a.text < b.text ? -1 : a.text > b.text ? 1 : 0) ||
      a.seq - b.seq,
  );
  return entries.map((e) => `${e.date} ${e.text}`);
}

// The "Timeline" column of the people table: one line per dated thing about the person.
function TimelineCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const claims = useClaims(sheetId, user);
  const lines = timelineOf(person, claims.data ?? []);
  return (
    <td>
      <ul>
        {lines.map((line, i) => (
          <li key={i} data-testid="person-timeline-line">
            {line}
          </li>
        ))}
      </ul>
    </td>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 66, Component: () => <th>Timeline</th> }),
  PersonColumnCells.fill({ order: 66, Component: TimelineCell }),
];
