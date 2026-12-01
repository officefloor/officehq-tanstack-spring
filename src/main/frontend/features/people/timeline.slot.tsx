import { PersonRow } from '../../slots/defs/personRow';
import { type Person, usePeople } from './people';
import { type Claim, useClaims } from '../claims/claims';

/** The kinds of dated thing on a timeline, in the order they are listed within one date. */
const KIND_ORDER = { grade: 0, claim: 1, hold: 2, retired: 3, unretired: 4 } as const;
type Entry = { date: string; kind: keyof typeof KIND_ORDER; text: string };

/** A person's timeline: one line per dated thing about them, by date, and within a date their grade
 *  changes, then claims, then holds, then retirements, then unretirements; things of one kind on
 *  one date by their line's text. A grade or hold from the beginning of time has no date and is not listed. */
export function timelineOf(person: Person, claims: Claim[]): string[] {
  const entries: Entry[] = [];
  for (const g of person.grades) {
    if (g.from) entries.push({ date: g.from, kind: 'grade', text: `grade ${g.grade}` });
  }
  for (const c of claims) {
    if (c.personId === person.id) {
      entries.push({ date: c.date, kind: 'claim', text: `claim ${c.amount} ${c.status}` });
    }
  }
  for (const h of person.holds) {
    if (h.from) entries.push({ date: h.from, kind: 'hold', text: h.to ? `hold to ${h.to}` : 'hold' });
  }
  for (const r of person.retirements) {
    entries.push({ date: r.from, kind: 'retired', text: 'retired' });
    entries.push({ date: r.to, kind: 'unretired', text: 'unretired' });
  }
  if (person.retiredFrom) entries.push({ date: person.retiredFrom, kind: 'retired', text: 'retired' });
  entries.sort((a, b) =>
    a.date < b.date ? -1 : a.date > b.date ? 1 : KIND_ORDER[a.kind] - KIND_ORDER[b.kind] || (a.text < b.text ? -1 : a.text > b.text ? 1 : 0));
  return entries.map((e) => `${e.date} ${e.text}`);
}

/** The person's timeline, a line each. */
function PersonTimeline({ sheet, personId }: { sheet: string; personId: number }) {
  const people = usePeople(sheet);
  const claims = useClaims(sheet);
  const person = people.data?.find((p) => p.id === personId);
  const lines = person && claims.data ? timelineOf(person, claims.data) : [];
  return (
    <td>
      {lines.map((line, i) => (
        <div key={i} data-testid="person-timeline-line">
          {line}
        </div>
      ))}
    </td>
  );
}

export const contribution = PersonRow.fill({ order: 32, Component: PersonTimeline });
