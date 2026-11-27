import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { useClaims, type ClaimView } from '../claims/useClaims';
import type { PersonView } from './usePeople';

// What happens on a date comes in this order: grade changes, then claims, then holds, then
// retirements, then unretirements. Things of one kind on one date are ordered by their line.
const KIND_ORDER = { grade: 0, claim: 1, hold: 2, retired: 3, unretired: 4 } as const;
type Kind = keyof typeof KIND_ORDER;
type Entry = { date: string; kind: Kind; line: string };

/**
 * A person's timeline: one line per dated thing about them, in date order — each grade recorded from a
 * date (`<date> grade <grade>`; the first grade, in force from the beginning of time, has no date), each
 * of their own claims, whatever its status (`<date> claim <amount> <status>`), each hold
 * (`<date> hold [to <date>]`), each retirement, current or past (`<date> retired`), and each day they were
 * unretired (`<date> unretired`).
 */
export function timelineOf(person: PersonView, claims: ClaimView[]): string[] {
  const entries: Entry[] = [];
  const add = (date: string, kind: Kind, rest: string) => entries.push({ date, kind, line: `${date} ${rest}` });
  for (const g of person.grades) {
    if (g.from) add(g.from, 'grade', `grade ${g.grade}`);
  }
  for (const c of claims) {
    if (c.personId === person.id) add(c.date, 'claim', `claim ${c.amount} ${c.status}`);
  }
  for (const h of person.holds) {
    add(h.from, 'hold', h.to ? `hold to ${h.to}` : 'hold');
  }
  for (const r of person.pastRetirements) {
    add(r.from, 'retired', 'retired');
    add(r.to, 'unretired', 'unretired');
  }
  if (person.retiredFrom) add(person.retiredFrom, 'retired', 'retired');
  entries.sort(
    (a, b) =>
      (a.date < b.date ? -1 : a.date > b.date ? 1 : 0) ||
      KIND_ORDER[a.kind] - KIND_ORDER[b.kind] ||
      (a.line < b.line ? -1 : a.line > b.line ? 1 : 0),
  );
  return entries.map((e) => e.line);
}

function TimelineHead() {
  return <th>Timeline</th>;
}

function PersonTimeline({ sheetId, person }: { sheetId: string; user: string; person: PersonView }) {
  const claims = useClaims(sheetId);
  return (
    <td>
      <ol data-testid="person-timeline">
        {timelineOf(person, claims.data ?? []).map((line, i) => (
          <li key={i} data-testid="person-timeline-line">
            {line}
          </li>
        ))}
      </ol>
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 60, Component: TimelineHead }),
  PersonCells.fill({ order: 60, Component: PersonTimeline }),
];
