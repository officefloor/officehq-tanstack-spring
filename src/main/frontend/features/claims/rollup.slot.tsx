import { HomeMain } from '../../slots/defs/homeMain';
import { liveClaims, usePeople } from '../people/people';
import { fromCents, useRates } from '../rates/rates';
import { useSheetToday } from '../sheet/sheet';
import { useFloorCents, useLateTerms, useTerms } from '../settings/settings';
import { claimDueCents, claimed, overdue, personDueCents, useClaims } from './claims';

// The sheet's totals: everyone's claims added up, and everyone's due-total added up (a person whose
// due-total is n/a is skipped).
function ClaimsRollup({ sheetId }: { sheetId: string }) {
  const people = usePeople(sheetId).data ?? [];
  // A held person's OPEN claims count in no total.
  const claims = liveClaims(useClaims(sheetId).data ?? [], people);
  const rates = useRates(sheetId).data;
  const floor = useFloorCents(sheetId);
  const today = useSheetToday();
  const lateTerms = useLateTerms(sheetId);
  const dueTotal = people.reduce((sum, p) => {
    const due = personDueCents(claims.filter((c) => c.personId === p.id), rates, p.grades, today, floor, lateTerms);
    return due === undefined ? sum : sum + due;
  }, 0n);
  // The overdue claims that count, across everyone.
  const terms = useTerms(sheetId);
  const grades = new Map(people.map((p) => [p.id, p.grades]));
  const late = overdue(claims.filter((c) => grades.has(c.personId)), terms, today,
    (c) => claimDueCents(c, rates, grades.get(c.personId) ?? [], floor, lateTerms));
  return (
    <section data-testid="rollup">
      <p>
        Claimed total: <strong data-testid="rollup-claimed-total">{claimed(claims)}</strong>
      </p>
      <p>
        Due total: <strong data-testid="rollup-due-total">{fromCents(dueTotal)}</strong>
      </p>
      <p>
        Overdue: <strong data-testid="rollup-overdue-count">{late.count}</strong>, totalling{' '}
        <strong data-testid="rollup-overdue-total">{fromCents(late.cents)}</strong>
      </p>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 20, Component: ClaimsRollup });
