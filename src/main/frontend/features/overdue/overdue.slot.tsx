import { useSettings } from '../access/useAccess';
import { countsLive, heldIdsOf, isOverdue, useClaims } from '../claims/useClaims';
import { usePeople } from '../people/usePeople';
import { money, useClaimDue } from '../rates/useRates';
import { useSheetToday } from '../sheet/useSheet';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { SheetView } from '../../slots/defs/sheetView';

type Overdue = { count: number; total: bigint };

/**
 * A person's overdue figures: how many of their claims that count live are overdue (OPEN, due-by
 * before the sheet's today), and the sum of those claims' dues (each as its row shows it; n/a ones
 * add nothing).
 */
function useOverdue(sheetId: string): (personId: number) => Overdue {
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const terms = useSettings(sheetId).data?.terms ?? 14;
  const today = useSheetToday(sheetId);
  const dueOfClaim = useClaimDue(sheetId);
  return (personId) => {
    const person = people.find((p) => p.id === personId);
    const grade = person?.grade ?? '';
    const heldIds = heldIdsOf(person ? [person] : []);
    const overdue = claims.filter(
      (c) => c.personId === personId && countsLive(c, heldIds) && isOverdue(c, terms, today),
    );
    return {
      count: overdue.length,
      total: overdue.reduce((sum, c) => sum + (dueOfClaim(c, grade) ?? 0n), 0n),
    };
  };
}

function OverdueHead() {
  return <th>Overdue</th>;
}

/** The person's overdue count and overdue-total. */
function PersonOverdue({ sheetId, personId }: { sheetId: string; personId: number }) {
  const { count, total } = useOverdue(sheetId)(personId);
  return (
    <td>
      <span data-testid="person-overdue-count">{count}</span>{' '}
      <span data-testid="person-overdue-total">{money(total)}</span>
    </td>
  );
}

/** The sheet's overdue count and overdue-total: everyone's added up. */
function SheetOverdue({ sheetId }: { sheetId: string }) {
  const people = usePeople(sheetId).data ?? [];
  const overdueOf = useOverdue(sheetId);
  const all = people.map((p) => overdueOf(p.id));
  const count = all.reduce((n, o) => n + o.count, 0);
  const total = all.reduce((sum, o) => sum + o.total, 0n);
  return (
    <p>
      Overdue: <strong data-testid="rollup-overdue-count">{count}</strong>, total{' '}
      <strong data-testid="rollup-overdue-total">{money(total)}</strong>
    </p>
  );
}

export const contributions = [
  PersonHead.fill({ order: 16, Component: OverdueHead }),
  PersonRow.fill({ order: 16, Component: PersonOverdue }),
  SheetView.fill({ order: 22, Component: SheetOverdue }),
];
