import { ClaimRow } from '../../slots/defs/claimRow';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { SheetMain } from '../../slots/defs/sheetMain';
import { useClaims } from '../claims/claims';
import type { Claim } from '../claims/claims';
import { usePeople } from '../people/people';
import type { Person } from '../people/people';
import { showHundredths, trimmedSum, useFloor, useRateOn } from '../rates/rates';
import { useSheetToday } from '../sheet/sheetToday';
import { dueBy, isOverdue, overdue, useLate } from './terms';
import { useShowsColumn } from '../columns/columns';

/** A claim's due-by (fixed when it was created) and whether it is overdue. */
function ClaimDueBy({ sheetId, user, claim }: { sheetId: string; user: string; person: Person; claim: Claim }) {
  const late = useLate(sheetId, user);
  return (
    <span>
      due by <span data-testid="claim-due-by">{dueBy(claim)}</span>{' '}
      overdue <span data-testid="claim-overdue">{isOverdue(claim, late) ? 'yes' : 'no'}</span>
    </span>
  );
}

function OverdueHead({ sheetId, user }: { sheetId: string; user: string }) {
  const shows = useShowsColumn(sheetId, user);
  return (
    <>
      {shows('overdue-count') && <th>Overdue</th>}
      {shows('overdue-total') && <th>Overdue total</th>}
    </>
  );
}

/** A person's overdue count and overdue-total: the due of their overdue claims that count. */
function PersonOverdue({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const shows = useShowsColumn(sheetId, user);
  const claims = useClaims(sheetId).data ?? [];
  const today = useSheetToday(sheetId, user);
  const rate = useRateOn(sheetId);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, user);
  const o = overdue(claims, person, today, rate, floor, late);
  return (
    <>
      {shows('overdue-count') && (
        <>
        <td data-testid="person-overdue-count">{o.count}</td>
        </>
      )}
      {shows('overdue-total') && (
        <>
        <td data-testid="person-overdue-total">{showHundredths(o.total)}</td>
        </>
      )}
    </>
  );
}

/** The sheet's overdue count (everyone's added up) and overdue-total (trimmed, see trimmedSum). */
export function useSheetOverdue(sheetId: string, user: string): { count: number; total: bigint } {
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const today = useSheetToday(sheetId, user);
  const rate = useRateOn(sheetId);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, user);
  let count = 0;
  const totals: bigint[] = [];
  for (const p of people) {
    const o = overdue(claims, p, today, rate, floor, late);
    count += o.count;
    totals.push(o.total);
  }
  return { count, total: trimmedSum(totals) };
}

function OverdueRollup({ sheetId, user }: { sheetId: string; user: string }) {
  const { count, total } = useSheetOverdue(sheetId, user);
  return (
    <section data-testid="overdue-rollup">
      <p>
        Overdue: <strong data-testid="rollup-overdue-count">{count}</strong>, overdue total:{' '}
        <strong data-testid="rollup-overdue-total">{showHundredths(total)}</strong>
      </p>
    </section>
  );
}

export const contributions = [
  ClaimRow.fill({ order: 30, Component: ClaimDueBy }),
  PeopleHead.fill({ order: 35, Component: OverdueHead }),
  PersonRow.fill({ order: 35, Component: PersonOverdue }),
  SheetMain.fill({ order: 26, Component: OverdueRollup }),
];
