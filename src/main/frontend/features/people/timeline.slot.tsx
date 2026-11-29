import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { useClaims, type Claim } from '../claims/claims';
import { usePeople, type Person } from './people';

/** The order of a date's kinds of line: its grade changes, then claims, then holds, then retirements, then
 *  unretirements. */
const KINDS = ['grade', 'claim', 'hold', 'retired', 'unretired'] as const;
type Kind = (typeof KINDS)[number];
type Line = { date: string; kind: Kind; text: string };
const cmp = (a: string, b: string) => (a < b ? -1 : a > b ? 1 : 0);

/** The person's timeline: one line per dated thing about them, in date order; on a date, by kind (see {@link KINDS}),
 *  then by the line's text. A grade change is a dated grade record differing from the grade in force before it; a
 *  hold without a from-date has no line. */
export function timelineOf(person: Person, claims: Claim[]): string[] {
  const lines: Line[] = [];
  const grades = [...person.grades].sort((a, b) => cmp(a.from ?? '', b.from ?? ''));
  let before: string | null = null;
  for (const g of grades) {
    if (g.from !== null && g.grade !== before) lines.push({ date: g.from, kind: 'grade', text: `grade ${g.grade}` });
    before = g.grade;
  }
  for (const c of claims) {
    if (c.personId === person.id) lines.push({ date: c.date, kind: 'claim', text: `claim ${c.amount} ${c.status}` });
  }
  for (const h of person.holds ?? []) {
    if (h.from !== null) lines.push({ date: h.from, kind: 'hold', text: h.to === null ? 'hold' : `hold to ${h.to}` });
  }
  for (const r of person.retirements ?? []) {
    lines.push({ date: r.from, kind: 'retired', text: 'retired' });
    lines.push({ date: r.to, kind: 'unretired', text: 'unretired' });
  }
  if (person.retiredFrom !== null) lines.push({ date: person.retiredFrom, kind: 'retired', text: 'retired' });
  lines.sort((a, b) => cmp(a.date, b.date) || KINDS.indexOf(a.kind) - KINDS.indexOf(b.kind) || cmp(a.text, b.text));
  return lines.map((l) => `${l.date} ${l.text}`);
}

function TimelineHead() {
  return <th>Timeline</th>;
}

function PersonTimeline({ sheet, personId }: { sheet: string; personId: number }) {
  const person = usePeople(sheet).data?.find((p) => p.id === personId);
  const claims = useClaims(sheet).data ?? [];
  return (
    <td data-testid="person-timeline">
      {(person ? timelineOf(person, claims) : []).map((line, i) => (
        <div key={i} data-testid="person-timeline-line">
          {line}
        </div>
      ))}
    </td>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 15.6, Component: TimelineHead }),
  PersonCells.fill({ order: 15.6, Component: PersonTimeline }),
];
