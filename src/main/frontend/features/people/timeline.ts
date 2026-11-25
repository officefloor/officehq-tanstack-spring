import type { Claim } from '../claims/claims';
import type { Person } from './people';

/** One line of a person's timeline: a dated thing about them. */
type Entry = { date: string; rank: number; amount: string; seq: number; text: string };

/** The person's timeline: one line per dated thing about them, by date; on one date their grade
 *  changes first, then their claims (by amount as written, then as added), then holds (as added), then
 *  retirements, then unretirements. Lines read `<date> grade <grade>`, `<date> claim <amount>
 *  <status>`, `<date> hold [to <date>]`, `<date> retired` and `<date> unretired`. */
export function timelineLines(p: Person, claims: Claim[]): string[] {
  const entries: Entry[] = [];
  const add = (date: string, rank: number, text: string, amount = "", seq = 0) =>
    entries.push({ date, rank, amount, seq, text });
  p.grades.forEach((g, i) => {
    if (g.from !== null) add(g.from, 0, `${g.from} grade ${g.grade}`, "", i);
  });
  for (const c of claims) {
    if (c.personId !== p.id) continue;
    add(c.date, 1, `${c.date} claim ${c.amount} ${c.status}`, c.amount, c.id);
  }
  (p.holds ?? []).forEach((h, i) => add(h.from, 2, `${h.from} hold${h.to ? ` to ${h.to}` : ''}`, "", i));
  for (const r of p.retirements ?? []) {
    add(r.from, 3, `${r.from} retired`);
    add(r.to, 4, `${r.to} unretired`);
  }
  if (p.retiredFrom) add(p.retiredFrom, 3, `${p.retiredFrom} retired`);
  entries.sort((a, b) =>
    a.date < b.date ? -1 : a.date > b.date ? 1
      : a.rank - b.rank || (a.amount < b.amount ? -1 : a.amount > b.amount ? 1 : 0) || a.seq - b.seq);
  return entries.map((e) => e.text);
}
