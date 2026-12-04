import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { useClaims } from '../claims/useClaims';
import { usePeople } from '../people/usePeople';

function TimelineHead() {
  return <th>Timeline</th>;
}

/** The kinds of dated thing on a timeline, in the order they are listed within one date. */
const KIND_ORDER = { grade: 0, claim: 1, hold: 2, retired: 3, unretired: 4 } as const;
type Entry = { date: string; kind: keyof typeof KIND_ORDER; seq: number; text: string };

const byText = (a: string, b: string) => (a < b ? -1 : a > b ? 1 : 0);

/**
 * The person's timeline: one line per dated thing about them, by date, and within a date their
 * grade changes, then claims (by their line's text), then holds, then retirements, then
 * unretirements: "<date> grade <grade>", "<date> claim <amount> <status>", "<date> hold [to <date>]",
 * "<date> retired", "<date> unretired". The grade from the beginning of time has no date and no line.
 */
function PersonTimeline({ sheetId, personId }: { sheetId: string; personId: number }) {
  const person = (usePeople(sheetId).data ?? []).find((p) => p.id === personId);
  const claims = (useClaims(sheetId).data ?? []).filter((c) => c.personId === personId);
  const entries: Entry[] = [];
  if (person) {
    person.grades.forEach((g, i) => {
      if (g.from) entries.push({ date: g.from, kind: 'grade', seq: i, text: `grade ${g.grade}` });
    });
    person.holds.forEach((h, i) =>
      entries.push({ date: h.from, kind: 'hold', seq: i, text: h.to ? `hold to ${h.to}` : 'hold' }),
    );
    person.pastRetirements.forEach((r, i) => {
      entries.push({ date: r.from, kind: 'retired', seq: i, text: 'retired' });
      entries.push({ date: r.to, kind: 'unretired', seq: i, text: 'unretired' });
    });
    if (person.retiredFrom) {
      entries.push({ date: person.retiredFrom, kind: 'retired', seq: person.pastRetirements.length, text: 'retired' });
    }
    for (const c of claims) {
      entries.push({ date: c.date, kind: 'claim', seq: c.id, text: `claim ${c.amount} ${c.status}` });
    }
  }
  entries.sort(
    (a, b) =>
      byText(a.date, b.date) ||
      KIND_ORDER[a.kind] - KIND_ORDER[b.kind] ||
      (a.kind === 'claim' ? byText(a.text, b.text) : 0) ||
      a.seq - b.seq,
  );
  return (
    <td>
      <ul>
        {entries.map((e, i) => (
          <li key={i} data-testid="person-timeline-line">
            {`${e.date} ${e.text}`}
          </li>
        ))}
      </ul>
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 15.3, Component: TimelineHead }),
  PersonRow.fill({ order: 15.3, Component: PersonTimeline }),
];
