import { SheetMain } from '../../slots/defs/sheetMain';
import { useClaims } from '../claims/claims';
import { usePeople } from '../people/people';
import type { Person } from '../people/people';
import { showDue, showHundredths, useCap, useFloor, useRateOn } from '../rates/rates';
import { personDue, useSheetDueTotal } from '../rates/rates.slot';
import { useSheetToday } from '../sheet/sheetToday';
import { STATUSES, statusCount } from '../summary/summary.slot';
import { overdue as personOverdue, useLate } from '../terms/terms';
import { useSheetOverdue } from '../terms/terms.slot';

/** Names are compared trimmed and ignoring case. */
const nameKey = (name: string) => name.trim().toLowerCase();

/** The person on the sheet whose name or an alias is the user's name, or undefined when none is. */
function personFor(people: Person[], user: string): Person | undefined {
  const key = nameKey(user);
  return people.find((p) => nameKey(p.name) === key || (p.aliases ?? []).some((a) => nameKey(a) === key));
}

/** The signed-in user's own figures: the due-total and overdue-total of the person on the sheet
 *  with the user's name (by name or alias); both empty when there is no such person. */
function useMyFigures(sheetId: string, user: string, people: Person[]): { due: string; overdue: string } {
  const claims = useClaims(sheetId).data ?? [];
  const rate = useRateOn(sheetId);
  const today = useSheetToday(sheetId, user);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, user);
  const cap = useCap(sheetId);
  const me = personFor(people, user);
  if (!me) return { due: '', overdue: '' };
  return {
    due: showDue(personDue(me, claims, rate, today, floor, late, cap)),
    overdue: showHundredths(personOverdue(claims, me, today, rate, floor, late).total),
  };
}

/**
 * The sheet's header counters, shown at all times: the people on the sheet (retired included),
 * the claims in each status (as the summary counts them), and the sheet's due- and overdue-totals
 * (as the rollups show them), and the signed-in user's own due- and overdue-totals.
 */
function Header({ sheetId, user }: { sheetId: string; user: string }) {
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const due = useSheetDueTotal(sheetId, user);
  const overdue = useSheetOverdue(sheetId, user);
  const mine = useMyFigures(sheetId, user, people);
  return (
    <header data-testid="header">
      <span>
        People: <strong data-testid="header-people-count">{people.length}</strong>
      </span>
      {STATUSES.map((s) => (
        <span key={s}>
          {' '}
          {s}: <strong data-testid={`header-claims-${s}-count`}>{statusCount(claims, s)}</strong>
        </span>
      ))}{' '}
      <span>
        Due total: <strong data-testid="header-due-total">{showHundredths(due)}</strong>
      </span>{' '}
      <span>
        Overdue total: <strong data-testid="header-overdue-total">{showHundredths(overdue.total)}</strong>
      </span>{' '}
      <span>
        My due total: <strong data-testid="my-due-total">{mine.due}</strong>
      </span>{' '}
      <span>
        My overdue total: <strong data-testid="my-overdue-total">{mine.overdue}</strong>
      </span>
    </header>
  );
}

export const contribution = SheetMain.fill({ order: 1, Component: Header });
