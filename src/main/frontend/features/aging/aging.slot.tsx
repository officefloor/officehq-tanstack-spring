import { countsLive, heldIdsOf, isOpen, useClaims } from '../claims/useClaims';
import { gradeOn, usePeople } from '../people/usePeople';
import { daysBetween, money, useClaimDue } from '../rates/useRates';
import { useSheetToday } from '../sheet/useSheet';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { SheetView } from '../../slots/defs/sheetView';
import { Fig } from '../locale/Fig';

/** A person's dues by the age of the claim, in hundredths. */
type Aged = { upTo30: bigint; upTo60: bigint; over60: bigint };

/**
 * A person's aged dues: the dues (each as its claim row shows it; n/a ones add nothing) of their
 * OPEN and PENDING claims that count live, split by the claim's age on the sheet's today (the days
 * from its date): 0 to 30, 31 to 60, and 61 or more. A claim dated after today is 0 to 30.
 */
function useAged(sheetId: string): (personId: number) => Aged {
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const today = useSheetToday(sheetId);
  const dueOfClaim = useClaimDue(sheetId);
  return (personId) => {
    const person = people.find((p) => p.id === personId);
    const heldIds = heldIdsOf(person ? [person] : []);
    const aged: Aged = { upTo30: 0n, upTo60: 0n, over60: 0n };
    for (const c of claims) {
      if (c.personId !== personId || !isOpen(c) || !countsLive(c, heldIds)) continue;
      const due = dueOfClaim(c, gradeOn(person, c.date)) ?? 0n;
      const age = today === '' ? 0 : daysBetween(c.date, today);
      if (age <= 30) aged.upTo30 += due;
      else if (age <= 60) aged.upTo60 += due;
      else aged.over60 += due;
    }
    return aged;
  };
}

function AgedHead() {
  return (
    <>
      <th>Due 0–30</th>
      <th>Due 31–60</th>
      <th>Due 61+</th>
    </>
  );
}

/** The person's dues aged 0 to 30, 31 to 60, and 61 or more days. */
function PersonAged({ sheetId, personId }: { sheetId: string; personId: number }) {
  const { upTo30, upTo60, over60 } = useAged(sheetId)(personId);
  return (
    <>
      <td data-testid="person-aged-0-30"><Fig v={money(upTo30)} /></td>
      <td data-testid="person-aged-31-60"><Fig v={money(upTo60)} /></td>
      <td data-testid="person-aged-61"><Fig v={money(over60)} /></td>
    </>
  );
}

/** The sheet's aged dues: everyone's aged dues added up, bucket by bucket (not trimmed). */
function SheetAged({ sheetId }: { sheetId: string }) {
  const people = usePeople(sheetId).data ?? [];
  const agedOf = useAged(sheetId);
  const total: Aged = { upTo30: 0n, upTo60: 0n, over60: 0n };
  for (const p of people) {
    const a = agedOf(p.id);
    total.upTo30 += a.upTo30;
    total.upTo60 += a.upTo60;
    total.over60 += a.over60;
  }
  return (
    <p>
      Due 0–30: <strong data-testid="rollup-aged-0-30"><Fig v={money(total.upTo30)} /></strong>,
      31–60: <strong data-testid="rollup-aged-31-60"><Fig v={money(total.upTo60)} /></strong>,
      61+: <strong data-testid="rollup-aged-61"><Fig v={money(total.over60)} /></strong>
    </p>
  );
}

export const contributions = [
  SheetView.fill({ order: 21.6, Component: SheetAged }),
  PersonHead.fill({ order: 19, Component: AgedHead }),
  PersonRow.fill({ order: 19, Component: PersonAged }),
];
