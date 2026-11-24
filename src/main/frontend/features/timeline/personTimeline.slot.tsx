import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { useClaims } from '../claims/claims';
import type { Claim } from '../claims/claims';
import type { Person } from '../people/people';

/** The kinds of dated thing on a person's timeline, in the order they are listed within a day. */
const KIND_ORDER = { grade: 0, claim: 1, hold: 2, retired: 3, unretired: 4 } as const;

type Entry = { date: string; kind: keyof typeof KIND_ORDER; text: string; id?: number };

/** One line per dated thing about the person, in date order; within a day, grade changes, then
 *  claims (by their line's text, then in the order added), then holds (in the order made), then retirements,
 *  then unretirements. The first grade (from the start) and a hold from the start carry no date
 *  and are not listed. */
export function personTimeline(person: Person, claims: Claim[]): string[] {
  const entries: Entry[] = [];
  for (const g of person.grades ?? []) {
    if (g.from !== null) entries.push({ date: g.from, kind: 'grade', text: `${g.from} grade ${g.grade}` });
  }
  for (const c of claims) {
    if (c.personId !== person.id) continue;
    entries.push({ date: c.date, kind: 'claim', text: `${c.date} claim ${c.amount} ${c.status}`, id: c.id });
  }
  for (const h of person.holds ?? []) {
    if (h.from !== null) entries.push({ date: h.from, kind: 'hold', text: h.to === null ? `${h.from} hold` : `${h.from} hold to ${h.to}` });
  }
  for (const r of person.pastRetirements ?? []) {
    entries.push({ date: r.from, kind: 'retired', text: `${r.from} retired` });
    entries.push({ date: r.to, kind: 'unretired', text: `${r.to} unretired` });
  }
  if (person.retiredFrom) {
    entries.push({ date: person.retiredFrom, kind: 'retired', text: `${person.retiredFrom} retired` });
  }
  // A stable sort keeps holds and retirements in the order they were made within a day.
  return entries
    .map((e, i) => ({ e, i }))
    .sort((a, b) => {
      if (a.e.date !== b.e.date) return a.e.date < b.e.date ? -1 : 1;
      const k = KIND_ORDER[a.e.kind] - KIND_ORDER[b.e.kind];
      if (k !== 0) return k;
      if (a.e.kind === 'claim') {
        if (a.e.text !== b.e.text) return a.e.text < b.e.text ? -1 : 1;
        return a.e.id! - b.e.id!;
      }
      return a.i - b.i;
    })
    .map(({ e }) => e.text);
}

function TimelineHead() {
  return <th>Timeline</th>;
}

/** The person's timeline, one line per dated thing about them. It writes nothing. */
function PersonTimeline({ sheetId, person }: { sheetId: string; user: string; person: Person }) {
  const claims = useClaims(sheetId);
  const lines = personTimeline(person, claims.data ?? []);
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

export const contributions = [
  PeopleHead.fill({ order: 52, Component: TimelineHead }),
  PersonRow.fill({ order: 52, Component: PersonTimeline }),
];
