import { SheetBody } from '../../slots/defs/sheetBody';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { gradeOn, holdsOf, usePeople, type PersonView } from '../people/usePeople';
import { counts, isOpen, useClaims, type ClaimView } from './useClaims';
import { claimDue, daysBetween, sumSkippingNa, useLate, useRates, type Late, type RateView } from '../rates/useRates';
import { useSheetToday } from '../sheet/useSheet';
import { useSettings } from '../access/useAccess';

type Aged = { upTo30: string; upTo60: string; over60: string };

/**
 * A person's open claims that count (OPEN or PENDING, not deferred, person not on hold for them), their dues
 * (as each claim shows it) added up by the claim's age on the sheet's today — the days from its date: 0 to 30,
 * 31 to 60, and 61 or more. A claim dated after today is 0 to 30. Claims with no due (n/a) are skipped.
 */
function agedOf(
  person: PersonView,
  mine: ClaimView[],
  rates: RateView[] | undefined,
  today: string,
  floor: string | undefined,
  late: Late | undefined,
): Aged {
  const holds = holdsOf([person]);
  const buckets: [string[], string[], string[]] = [[], [], []];
  for (const c of mine) {
    if (!isOpen(c) || !counts(c, holds)) continue;
    const age = today ? daysBetween(c.date, today) : 0;
    const due = claimDue(c, rates, gradeOn(person, c.date), floor, late);
    buckets[age <= 30 ? 0 : age <= 60 ? 1 : 2].push(due);
  }
  return { upTo30: sumSkippingNa(buckets[0]), upTo60: sumSkippingNa(buckets[1]), over60: sumSkippingNa(buckets[2]) };
}

function AgedHead() {
  return (
    <>
      <th>Aged 0–30</th>
      <th>Aged 31–60</th>
      <th>Aged 61+</th>
    </>
  );
}

function PersonAged({ sheetId, person }: { sheetId: string; user: string; person: PersonView }) {
  const claims = useClaims(sheetId);
  const rates = useRates(sheetId);
  const today = useSheetToday(sheetId);
  const floor = useSettings(sheetId).data?.floor;
  const late = useLate(sheetId);
  const mine = (claims.data ?? []).filter((c) => c.personId === person.id);
  const aged = agedOf(person, mine, rates.data, today, floor, late);
  return (
    <>
      <td data-testid="person-aged-0-30">{aged.upTo30}</td>
      <td data-testid="person-aged-31-60">{aged.upTo60}</td>
      <td data-testid="person-aged-61">{aged.over60}</td>
    </>
  );
}

/** The sheet's age buckets: every person's bucket figure simply added up (not trimmed). */
function SheetAged({ sheetId }: { sheetId: string; user: string }) {
  const people = usePeople(sheetId);
  const claims = useClaims(sheetId);
  const rates = useRates(sheetId);
  const today = useSheetToday(sheetId);
  const floor = useSettings(sheetId).data?.floor;
  const late = useLate(sheetId);
  const all = claims.data ?? [];
  const each = (people.data ?? []).map((p) =>
    agedOf(p, all.filter((c) => c.personId === p.id), rates.data, today, floor, late),
  );
  return (
    <section data-testid="aged-rollup">
      <p>
        Aged 0–30: <strong data-testid="rollup-aged-0-30">{sumSkippingNa(each.map((a) => a.upTo30))}</strong>
        {' · '}
        Aged 31–60: <strong data-testid="rollup-aged-31-60">{sumSkippingNa(each.map((a) => a.upTo60))}</strong>
        {' · '}
        Aged 61+: <strong data-testid="rollup-aged-61">{sumSkippingNa(each.map((a) => a.over60))}</strong>
      </p>
    </section>
  );
}

export const contributions = [
  PersonHead.fill({ order: 26, Component: AgedHead }),
  PersonCells.fill({ order: 26, Component: PersonAged }),
  SheetBody.fill({ order: 27, Component: SheetAged }),
];
