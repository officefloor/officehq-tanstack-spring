import { HomeMain } from '../../slots/defs/homeMain';
import { liveClaims, usePeople } from '../people/people';
import { fromCents, useRates } from '../rates/rates';
import { useSheetToday } from '../sheet/sheet';
import { useFloorCents } from '../settings/settings';
import { claimed, personDueCents, useClaims } from './claims';

// The sheet's totals: everyone's claims added up, and everyone's due-total added up (a person whose
// due-total is n/a is skipped).
function ClaimsRollup({ sheetId }: { sheetId: string }) {
  const people = usePeople(sheetId).data ?? [];
  // A held person's OPEN claims count in no total.
  const claims = liveClaims(useClaims(sheetId).data ?? [], people);
  const rates = useRates(sheetId).data;
  const floor = useFloorCents(sheetId);
  const today = useSheetToday();
  const dueTotal = people.reduce((sum, p) => {
    const due = personDueCents(claims.filter((c) => c.personId === p.id), rates, p.grade, today, floor);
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
