import type { Claim } from '../claims/claimsQuery';

/** A person's statement as CSV: a header line, then one line per claim of theirs bound by their
 *  last statement, oldest first (by date, then the order they were added), with the bound figure
 *  as the claim shows it. Every line ends with a line feed. */
export function statementCsv(personId: number, claims: Claim[], figure: (c: Claim) => string,
    field: (v: string) => string): string {
  const bound = claims
    .filter((c) => c.personId === personId && c.stated)
    .sort((a, b) => a.date.localeCompare(b.date) || (a.seq ?? a.id) - (b.seq ?? b.id) || a.id - b.id);
  const lines = [['number', 'date', 'amount', 'figure', 'status']];
  for (const c of bound) lines.push([c.number ?? '', c.date, c.amount, figure(c), c.status]);
  return lines.map((l) => l.map(field).join(',') + '\n').join('');
}
