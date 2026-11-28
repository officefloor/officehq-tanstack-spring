import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import { useClaims } from '../claims/claims';
import type { Claim } from '../claims/claims';
import type { Person } from './people';

// Timeline: on a person's row one line per dated thing about them, in date order. On one date their
// grade changes come first, then their claims, then holds, then retirements, then unretirements
// (lines of one kind on one date by their text). A line is "<date> grade <grade>", "<date> claim
// <amount> <status>", "<date> hold [to <date>]", "<date> retired" or "<date> unretired". The grade
// they were first given and a hold with no from-date have no date, so are not on it. Claims come from
// the claims query, so the timeline follows every claim action without re-loading the sheet.

type Entry = { date: string; kind: number; text: string };

const cmp = (a: string, b: string) => (a < b ? -1 : a > b ? 1 : 0);

export function timeline(person: Person, claims: ReadonlyArray<Claim>): string[] {
  const entries: Entry[] = [];
  for (const g of person.grades ?? []) {
    if (g.from) entries.push({ date: g.from, kind: 0, text: `grade ${g.grade}` });
  }
  for (const c of claims) {
    if (c.personId === person.id) entries.push({ date: c.date, kind: 1, text: `claim ${c.amount} ${c.status}` });
  }
  for (const h of person.holds ?? []) {
    if (h.from) entries.push({ date: h.from, kind: 2, text: h.to ? `hold to ${h.to}` : 'hold' });
  }
  for (const r of person.pastRetirements ?? []) {
    entries.push({ date: r.from, kind: 3, text: 'retired' });
    entries.push({ date: r.to, kind: 4, text: 'unretired' });
  }
  if (person.retiredFrom) entries.push({ date: person.retiredFrom, kind: 3, text: 'retired' });
  entries.sort((a, b) => cmp(a.date, b.date) || a.kind - b.kind || cmp(a.text, b.text));
  return entries.map((e) => `${e.date} ${e.text}`);
}

function TimelineHead() {
  return <th>Timeline</th>;
}

function PersonTimeline({ person }: { person: Person }) {
  const claims = useClaims();
  return (
    <td>
      {timeline(person, claims.data ?? []).map((line, i) => (
        <div key={i} data-testid="person-timeline-line">{line}</div>
      ))}
    </td>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 58, Component: TimelineHead }),
  PersonColumns.fill({ order: 58, Component: PersonTimeline }),
];
