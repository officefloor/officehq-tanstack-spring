import { HomeMain } from '../../slots/defs/homeMain';
import { usePeople } from '../people/people';
import { dueCents, fromCents, rateByGrade, useRates } from '../rates/rates';
import { claimed, useClaims } from './claims';

// The sheet's totals: everyone's claims added up, and everyone's due-total added up (a person whose
// grade has no rate is n/a and is skipped).
function ClaimsRollup({ sheetId }: { sheetId: string }) {
  const claims = useClaims(sheetId).data ?? [];
  const people = usePeople(sheetId).data ?? [];
  const rates = rateByGrade(useRates(sheetId).data);
  const dueTotal = people.reduce((sum, p) => {
    const due = dueCents(claimed(claims.filter((c) => c.personId === p.id)), rates.get(p.grade));
    return due === undefined ? sum : sum + due;
  }, 0n);
  return (
    <section data-testid="rollup">
      <p>
        Claimed total: <strong data-testid="rollup-claimed-total">{claimed(claims)}</strong>
      </p>
      <p>
        Due total: <strong data-testid="rollup-due-total">{fromCents(dueTotal)}</strong>
      </p>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 20, Component: ClaimsRollup });
