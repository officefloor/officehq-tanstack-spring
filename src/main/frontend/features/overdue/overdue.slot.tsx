import { useColumnShown } from '../columns/columns';
import { ClaimCells } from '../../slots/defs/claimRow';
import { HomePage } from '../../slots/defs/homePage';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { useClaims } from '../claims/claims';
import { usePeople } from '../people/people';
import { format, useRates } from '../rates/rates';
import { useFloor, useLate, useTerms } from '../settings/settings';
import { useSheetToday } from '../sheet/today';
import { dueBy, isOverdueOf, personOverdue, sheetOverdue } from './overdue';
import { useFigures } from '../locale/locale';

// A claim's due-by (fixed when it was created) and whether it is overdue (OPEN, and due-by before the sheet's today).
function ClaimOverdue({ sheet, claimId, date }: { sheet: string; claimId: number; date: string }) {
  const terms = useTerms(sheet);
  const today = useSheetToday(sheet);
  const claim = useClaims(sheet).data?.find((c) => c.id === claimId);
  const person = usePeople(sheet).data?.find((p) => p.id === claim?.personId);
  const late = useLate(sheet);
  return (
    <>
      due by <span data-testid="claim-due-by">{dueBy(claim ?? { date }, terms)}</span>{' '}
      overdue <span data-testid="claim-overdue">{claim && isOverdueOf(claim, person, terms, today, late.grace) ? 'yes' : 'no'}</span>
    </>
  );
}

function OverdueHead() {
  const showCount = useColumnShown('overdue-count');
  const showTotal = useColumnShown('overdue-total');
  return (
    <>
      {showCount && <th>Overdue</th>}
      {showTotal && <th>Overdue total</th>}
    </>
  );
}

// A person's overdue count and overdue-total: their overdue claims that count, and the sum of those claims' dues.
function PersonOverdue({ sheet, personId }: { sheet: string; personId: number }) {
  const showCount = useColumnShown('overdue-count');
  const showTotal = useColumnShown('overdue-total');
  const fig = useFigures();
  const person = usePeople(sheet).data?.find((p) => p.id === personId);
  const claims = useClaims(sheet).data ?? [];
  const rates = useRates(sheet).data;
  const floor = useFloor(sheet);
  const terms = useTerms(sheet);
  const today = useSheetToday(sheet);
  const late = useLate(sheet);
  const o = person ? personOverdue(person, claims, rates, floor, terms, today, late.pct, late.policyDate, late.grace, late.rounding) : { count: 0, total: 0n };
  return (
    <>
      {showCount && <td data-testid="person-overdue-count">{o.count}</td>}
      {showTotal && <td data-testid="person-overdue-total">{fig(format(o.total))}</td>}
    </>
  );
}

// The sheet's overdue count and overdue-total: everyone's added up.
function OverdueTotals({ sheet }: { sheet: string }) {
  const fig = useFigures();
  const people = usePeople(sheet).data ?? [];
  const claims = useClaims(sheet).data ?? [];
  const rates = useRates(sheet).data;
  const floor = useFloor(sheet);
  const terms = useTerms(sheet);
  const today = useSheetToday(sheet);
  const late = useLate(sheet);
  const { count, total } = sheetOverdue(people, claims, rates, floor, terms, today, late.pct, late.policyDate, late.grace, late.rounding);
  return (
    <p>
      Overdue: <strong data-testid="rollup-overdue-count">{count}</strong>, overdue total:{' '}
      <strong data-testid="rollup-overdue-total">{fig(format(total))}</strong>
    </p>
  );
}

export const contributions = [
  ClaimCells.fill({ order: 20, Component: ClaimOverdue }),
  PeopleHead.fill({ order: 17, Component: OverdueHead }),
  PersonCells.fill({ order: 17, Component: PersonOverdue }),
  HomePage.fill({ order: 32, Component: OverdueTotals }),
];
