import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import type { Person } from '../people/people';
import { useClaims } from '../claims/claims';
import { useRateByGrade, useRates } from '../rates/rates';
import { useSheetFloor, useSheetLate, useSheetToday } from '../sheet/sheet';
import { usePeriods } from './periods';
import { personPeriodDue } from './periods.slot';
import { useFig } from '../locale/locale';

// Each person's due-total for every period on the sheet: the due of their claims that count dated
// in it — live while the period is open, fixed when it was closed (0.00 for a person added since).

function PersonPeriodHeads() {
  const periods = usePeriods();
  return (
    <>
      {(periods.data ?? []).map((p) => (
        <th key={p.id}>{p.name} due</th>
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
        <td key={p.id} data-testid={`person-period-${p.name}-due-total`}>
          {fig(p.closed || ready ? personPeriodDue(p, person, claims.data ?? [], rates.data ?? [], byGrade, floor, late!) : '')}
        </td>
      ))}
    </>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 22, Component: PersonPeriodHeads }),
  PersonColumns.fill({ order: 22, Component: PersonPeriodCells }),
];
