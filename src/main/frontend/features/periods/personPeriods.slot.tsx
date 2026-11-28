import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import type { Person } from '../people/people';
import { useClaims } from '../claims/claims';
import { useRateByGrade, useRates } from '../rates/rates';
import { useSheetFloor, useSheetLate, useSheetToday } from '../sheet/sheet';
import { usePeriods } from './periods';
import { personPeriodCarried, personPeriodDue } from './periods.slot';
import { Fragment } from 'react';
import { useFig } from '../locale/locale';

// Each person's due-total for every period on the sheet: the due of their claims that count dated
// in it — live while the period is open, fixed when it was closed (0.00 for a person added since).
// Beside it, the period's carried figure: the due of their claims that count from an earlier period
// (one ending before it starts) still OPEN or PENDING at its end by the status log (0.00 when none) —
// live while the period is open, fixed when it was closed or soft-closed.

function PersonPeriodHeads() {
  const periods = usePeriods();
  return (
    <>
      {(periods.data ?? []).map((p) => (
        <Fragment key={p.id}>
          <th>{p.name} due</th>
          <th>{p.name} carried</th>
        </Fragment>
      ))}
    </>
  );
}

function PersonPeriodCells({ person }: { person: Person }) {
  const fig = useFig();
  const periods = usePeriods();
  const claims = useClaims();
  const rates = useRates();
  const byGrade = useRateByGrade();
  const today = useSheetToday();
  const floor = useSheetFloor();
  const late = useSheetLate();
  const ready = claims.isSuccess && rates.isSuccess && today !== '' && floor !== '' && late !== undefined;
  return (
    <>
      {(periods.data ?? []).map((p) => (
        <Fragment key={p.id}>
          <td data-testid={`person-period-${p.name}-due-total`}>
            {fig(p.closed || ready ? personPeriodDue(p, person, claims.data ?? [], rates.data ?? [], byGrade, floor, late!) : '')}
          </td>
          <td data-testid={`person-period-${p.name}-carried`}>
            {fig(p.closed || ready ? personPeriodCarried(p, periods.data ?? [], person, claims.data ?? [], rates.data ?? [], byGrade, floor, late!) : '')}
          </td>
        </Fragment>
      ))}
    </>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 22, Component: PersonPeriodHeads }),
  PersonColumns.fill({ order: 22, Component: PersonPeriodCells }),
];
