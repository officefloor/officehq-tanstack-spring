import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import type { Person } from '../people/people';
import { useClaims } from '../claims/claims';
import { useRates } from '../rates/rates';
import { useSheetFloor, useSheetLate, useSheetToday } from '../sheet/sheet';
import { personAging } from './aging';

// Age buckets: each person shows the due of their OPEN and PENDING claims that count, split by the
// claim's age on the sheet's today — 0 to 30 days (a claim dated after today too), 31 to 60, 61+.

function AgingHeads() {
  return (
    <>
      <th>Due 0–30</th>
      <th>Due 31–60</th>
      <th>Due 61+</th>
    </>
  );
}

function AgingCells({ person }: { person: Person }) {
  const claims = useClaims();
  const rates = useRates();
  const today = useSheetToday();
  const floor = useSheetFloor();
  const late = useSheetLate();
  const [a, b, c] =
    !claims.isSuccess || !rates.isSuccess || !today || !floor || !late
      ? ['', '', '']
      : personAging(person, claims.data, rates.data, floor, late);
  return (
    <>
      <td data-testid="person-aged-0-30">{a}</td>
      <td data-testid="person-aged-31-60">{b}</td>
      <td data-testid="person-aged-61">{c}</td>
    </>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 26, Component: AgingHeads }),
  PersonColumns.fill({ order: 26, Component: AgingCells }),
];
