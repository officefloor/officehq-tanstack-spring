import { HomeMain } from '../../slots/defs/homeMain';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import { usePeople } from '../people/people';
import { sumKnown } from '../rates/rates';
import type { Person } from '../people/people';
import { useClaims } from '../claims/claims';
import { useRates } from '../rates/rates';
import { useSheetFloor, useSheetLate, useSheetToday } from '../sheet/sheet';
import { personAging } from './aging';
import { useFig } from '../locale/locale';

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
  const fig = useFig();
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
      <td data-testid="person-aged-0-30">{fig(a)}</td>
      <td data-testid="person-aged-31-60">{fig(b)}</td>
      <td data-testid="person-aged-61">{fig(c)}</td>
    </>
  );
}

// The sheet's age buckets: everyone's buckets simply added up (an n/a adds nothing; not trimmed).
function AgingRollup() {
  const fig = useFig();
  const people = usePeople();
  const claims = useClaims();
  const rates = useRates();
  const today = useSheetToday();
  const floor = useSheetFloor();
  const late = useSheetLate();
  let totals: [string, string, string] = ['', '', ''];
  if (people.isSuccess && claims.isSuccess && rates.isSuccess && today && floor && late) {
    const each = people.data.map((p) => personAging(p, claims.data, rates.data, floor, late));
    totals = [sumKnown(each.map((e) => e[0])), sumKnown(each.map((e) => e[1])), sumKnown(each.map((e) => e[2]))];
  }
  return (
    <section data-testid="rollup-aged">
      Due 0–30 <strong data-testid="rollup-aged-0-30">{fig(totals[0])}</strong>{' '}
      Due 31–60 <strong data-testid="rollup-aged-31-60">{fig(totals[1])}</strong>{' '}
      Due 61+ <strong data-testid="rollup-aged-61">{fig(totals[2])}</strong>
    </section>
  );
}

export const contributions = [
  HomeMain.fill({ order: 26.5, Component: AgingRollup }),
  PersonColumnHeads.fill({ order: 26, Component: AgingHeads }),
  PersonColumns.fill({ order: 26, Component: AgingCells }),
];
