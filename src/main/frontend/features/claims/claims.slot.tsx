import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
import { asString, useSearchParam } from '../../url/useSearchParam';
import type { Person } from '../people/usePeople';
import { usePeople } from '../people/usePeople';
import type { Rate } from '../rates/useRates';
import { rateOn, showHundredths, useRates } from '../rates/useRates';
import { periodOf, usePeriods } from '../periods/usePeriods';
import { useSheetToday } from '../sheet/useSheet';
import { ClaimForm } from './ClaimForm';
import { ClaimRow } from './ClaimRow';
import type { Late } from './figure';
import { claimDue } from './figure';
import { useFloor, useLate, useTerms } from '../settings/useSettings';
import type { Claim } from './useClaims';
import { claimedTotal, counts, dueBy, fixedFigure, heldIds, overdue, useClaims } from './useClaims';

/**
 * A person's due-total in hundredths: the sum of the already-rounded figures of the claims that
 * count, each with its late charge on top while OPEN and overdue (a settled claim's frozen figure, else the figure its person's last statement bound it to, else its live due at the rate in force on its date, at least the floor; a
 * claim with neither adds nothing). Undefined ("n/a") when the grade has no rate today and no
 * settled claim keeps a figure.
 */
function dueTotalOf(person: Person, claims: Claim[], rates: Rate[] | undefined, today: string | undefined,
                    floor: bigint, charges: Late): bigint | undefined {
  const counting = claims.filter((c) => c.personId === person.id && counts(c, person.held));
  if (rateOn(rates, person.grade, today) === undefined && !counting.some((c) => fixedFigure(c) !== null)) {
    return undefined;
  }
  return counting.reduce((sum, c) => sum + (claimDue(c, person.grade, rates, floor, charges) ?? 0n), 0n);
}

/**
 * A person's overdue claims that count (OPEN, so not while the person is held, with their due-by
 * before the sheet's today): how many, and the sum of their dues (late charge included) in hundredths (a claim with no
 * figure adds nothing).
 */
function overdueOf(person: Person, claims: Claim[], rates: Rate[] | undefined, today: string | undefined,
                   floor: bigint, terms: number, charges: Late): { count: number; total: bigint } {
  const late = claims.filter((c) => c.personId === person.id && counts(c, person.held) && overdue(c, terms, today));
  return {
    count: late.length,
    total: late.reduce((sum, c) => sum + (claimDue(c, person.grade, rates, floor, charges) ?? 0n), 0n),
  };
}

/** A person's claims, newest first, with the form that adds or edits them. */
function PersonClaims({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const claims = (useClaims(sheetId).data ?? []).filter((c) => c.personId === person.id);
  // Which claim's editor is open lives in the URL (`editClaim`).
  const [editId, setEditId] = useSearchParam('editClaim', asString);
  const editing = claims.find((c) => String(c.id) === editId);
  const rates = useRates(sheetId).data;
  const periods = usePeriods(sheetId).data;
  const floor = useFloor(sheetId);
  // Each claim's due is at the rate in force on the claim's date; the person's due-total adds up
  // those rounded figures.
  const today = useSheetToday(sheetId);
  const terms = useTerms(sheetId);
  const charges = useLate(sheetId, today);
  const dueTotal = dueTotalOf(person, claims, rates, today, floor, charges);
  const claimed = claimedTotal(claims, heldIds([person]));
  const late = overdueOf(person, claims, rates, today, floor, terms, charges);

  return (
    <>
      <td data-testid="person-claimed">{claimed}</td>
      <td data-testid="person-due-total">{dueTotal === undefined ? 'n/a' : showHundredths(dueTotal)}</td>
      <td data-testid="person-overdue-count">{late.count}</td>
      <td data-testid="person-overdue-total">{showHundredths(late.total)}</td>
      <td>
        <ul data-testid="claim-list">
          {claims.map((c) => (
            <ClaimRow
              key={c.id}
              sheetId={sheetId}
              user={user}
              claim={c}
              pct={rateOn(rates, person.grade, c.date)}
              floor={floor}
              late={charges}
              period={periodOf(periods, c.date)?.name ?? ''}
              dueBy={dueBy(c, terms)}
              overdue={overdue(c, terms, today)}
              editing={editing?.id === c.id}
              onEdit={() => setEditId(String(c.id))}
              onCancel={() => setEditId(undefined)}
            />
          ))}
        </ul>
        <ClaimForm
          key={editing ? `edit-${editing.id}` : 'add'}
          sheetId={sheetId}
          user={user}
          personId={person.id}
          editing={editing}
          onDone={() => setEditId(undefined)}
        />
      </td>
    </>
  );
}

/**
 * The sheet's claimed-total (everyone's OPEN and SETTLED claims added up) and due-total (everyone's due-total added
 * up, skipping the people whose due-total is n/a), and its overdue count and overdue-total (everyone's
 * added up).
 */
function ClaimedTotal({ sheetId }: { sheetId: string }) {
  const claims = useClaims(sheetId);
  const people = usePeople(sheetId).data ?? [];
  const rates = useRates(sheetId).data;
  const today = useSheetToday(sheetId);
  const floor = useFloor(sheetId);
  const all = claims.data ?? [];
  const terms = useTerms(sheetId);
  const charges = useLate(sheetId, today);
  const dueTotal = people.reduce((sum, p) => sum + (dueTotalOf(p, all, rates, today, floor, charges) ?? 0n), 0n);
  const late = people.map((p) => overdueOf(p, all, rates, today, floor, terms, charges));
  const overdueCount = late.reduce((n, o) => n + o.count, 0);
  const overdueTotal = late.reduce((sum, o) => sum + o.total, 0n);
  return (
    <p>
      Claimed total: <strong data-testid="rollup-claimed-total">{claimedTotal(all, heldIds(people))}</strong>{' '}
      Due total: <strong data-testid="rollup-due-total">{showHundredths(dueTotal)}</strong>{' '}
      Overdue: <strong data-testid="rollup-overdue-count">{overdueCount}</strong>{' '}
      Overdue total: <strong data-testid="rollup-overdue-total">{showHundredths(overdueTotal)}</strong>
      {claims.isError && <span role="alert" data-testid="claims-error"> The claims could not be read.</span>}
    </p>
  );
}

export const contributions = [
  PersonColumns.fill({
    order: 10,
    Component: () => (
      <>
        <th>Claimed</th>
        <th>Due</th>
        <th>Overdue</th>
        <th>Overdue total</th>
        <th>Claims</th>
      </>
    ),
  }),
  PersonCells.fill({ order: 10, Component: PersonClaims }),
  SheetBody.fill({ order: 20, Component: ClaimedTotal }),
];
