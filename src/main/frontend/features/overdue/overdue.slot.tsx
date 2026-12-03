import { countsLive, heldIdsOf, isOverdue, useClaims } from '../claims/useClaims';
import { gradeOn, usePeople } from '../people/usePeople';
import { money, trimmedSum, useClaimDue, useOverdueFrom } from '../rates/useRates';
import { useSheetToday } from '../sheet/useSheet';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { useColumnShown } from '../columns/useColumns';
import { SheetView } from '../../slots/defs/sheetView';
import { Fig } from '../locale/Fig';

type Overdue = { count: number; total: bigint };

/**
 * A person's overdue figures: how many of their claims that count live are overdue (OPEN, due-by
 * before the sheet's today), and the sum of those claims' dues (each as its row shows it; n/a ones
 * add nothing).
 */
export function useOverdue(sheetId: string): (personId: number) => Overdue {
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const today = useSheetToday(sheetId);
  const dueOfClaim = useClaimDue(sheetId);
  const overdueFrom = useOverdueFrom(sheetId);
  return (personId) => {
    const person = people.find((p) => p.id === personId);
    const heldIds = heldIdsOf(person ? [person] : []);
    const overdue = claims.filter(
      (c) => c.personId === personId && countsLive(c, heldIds) && isOverdue(c, today, overdueFrom(c, gradeOn(person, c.date))),
    );
    return {
      count: overdue.length,
      total: overdue.reduce((sum, c) => sum + (dueOfClaim(c, gradeOn(person, c.date)) ?? 0n), 0n),
    };
  };
}

function OverdueHead() {
  return <th>Overdue</th>;
}

/** The person's overdue count and overdue-total. */
function PersonOverdue({ sheetId, personId }: { sheetId: string; personId: number }) {
  const { count, total } = useOverdue(sheetId)(personId);
  const showCount = useColumnShown(sheetId, 'overdue-count');
  const showTotal = useColumnShown(sheetId, 'overdue-total');
  return (
    <td>
      {showCount && <span data-testid="person-overdue-count">{count}</span>}{' '}
      {showTotal && <span data-testid="person-overdue-total"><Fig v={money(total)} /></span>}
    </td>
  );
}

/**
 * The sheet's overdue count (everyone's added up) and overdue-total (everyone's added up, leaving
 * out the single highest and lowest when there are three or more people).
 */
export function useSheetOverdue(sheetId: string): Overdue {
  const people = usePeople(sheetId).data ?? [];
  const overdueOf = useOverdue(sheetId);
  const all = people.map((p) => overdueOf(p.id));
  return {
    count: all.reduce((n, o) => n + o.count, 0),
    total: trimmedSum(all.map((o) => o.total)),
  };
}

function SheetOverdue({ sheetId }: { sheetId: string }) {
  const { count, total } = useSheetOverdue(sheetId);
  return (
    <p>
      Overdue: <strong data-testid="rollup-overdue-count">{count}</strong>, total{' '}
      <strong data-testid="rollup-overdue-total"><Fig v={money(total)} /></strong>
    </p>
  );
}

export const contributions = [
  PersonHead.fill({ order: 16, Component: OverdueHead }),
  PersonRow.fill({ order: 16, Component: PersonOverdue }),
  SheetView.fill({ order: 22, Component: SheetOverdue }),
];
