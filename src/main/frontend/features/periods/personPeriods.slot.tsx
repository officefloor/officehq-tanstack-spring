import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { usePeople, type PersonView } from '../people/usePeople';
import { useClaims } from '../claims/useClaims';
import { useLate, useRates } from '../rates/useRates';
import { useSettings } from '../access/useAccess';
import { personPeriodDueTotal, usePeriods } from './usePeriods';

// Each person's due-total for every period on the sheet, one column per period: live while the
// period is open, the figure fixed when it was closed otherwise (0.00 for a person added since).
function PeriodsHead({ sheetId }: { sheetId: string; user: string }) {
  const periods = usePeriods(sheetId);
  return (
    <>
      {(periods.data ?? []).map((p) => (
        <th key={p.id}>{p.name} due</th>
      ))}
    </>
  );
}

function PersonPeriods({ sheetId, person }: { sheetId: string; user: string; person: PersonView }) {
  const periods = usePeriods(sheetId);
  const people = usePeople(sheetId);
  const claims = useClaims(sheetId);
  const rates = useRates(sheetId);
  const floor = useSettings(sheetId).data?.floor;
  const late = useLate(sheetId);
  return (
    <>
      {(periods.data ?? []).map((p) => (
        <td key={p.id} data-testid={`person-period-${p.name}-due-total`}>
          {personPeriodDueTotal(p, person, people.data, claims.data, rates.data, floor, late)}
        </td>
      ))}
    </>
  );
}

export const contributions = [
  PersonHead.fill({ order: 22, Component: PeriodsHead }),
  PersonCells.fill({ order: 22, Component: PersonPeriods }),
];
