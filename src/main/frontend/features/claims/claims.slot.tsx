import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
import { asString, useSearchParam } from '../../url/useSearchParam';
import type { Person } from '../people/usePeople';
import { usePeople } from '../people/usePeople';
import type { Rate } from '../rates/useRates';
import { dueOf, hundredths, rateOn, showHundredths, useRates } from '../rates/useRates';
import { useSheetToday } from '../sheet/useSheet';
import { ClaimForm } from './ClaimForm';
import { ClaimRow } from './ClaimRow';
import type { Claim } from './useClaims';
import { claimedTotal, counts, fixedFigure, useClaims } from './useClaims';

/**
 * A person's due-total in hundredths: the sum of the already-rounded figures of the claims that
 * count (a settled claim's frozen figure, else the figure its person's last statement bound it to, else its live due at the rate in force on its date; a
 * claim with neither adds nothing). Undefined ("n/a") when the grade has no rate today and no
 * settled claim keeps a figure.
 */
function dueTotalOf(person: Person, claims: Claim[], rates: Rate[] | undefined, today: string | undefined): bigint | undefined {
  const counting = claims.filter((c) => c.personId === person.id && counts(c));
  if (rateOn(rates, person.grade, today) === undefined && !counting.some((c) => fixedFigure(c) !== null)) {
    return undefined;
  }
  return counting.reduce((sum, c) => {
    if (c.settledDue !== null) return sum + hundredths(c.settledDue);
    if (c.stated) return c.statedDue === null ? sum : sum + hundredths(c.statedDue);
    const pct = rateOn(rates, person.grade, c.date);
    return pct === undefined ? sum : sum + dueOf(hundredths(c.amount), hundredths(pct));
  }, 0n);
}

/** A person's claims, newest first, with the form that adds or edits them. */
function PersonClaims({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const claims = (useClaims(sheetId).data ?? []).filter((c) => c.personId === person.id);
  // Which claim's editor is open lives in the URL (`editClaim`).
  const [editId, setEditId] = useSearchParam('editClaim', asString);
  const editing = claims.find((c) => String(c.id) === editId);
  const rates = useRates(sheetId).data;
  // Each claim's due is at the rate in force on the claim's date; the person's due-total adds up
  // those rounded figures.
  const dueTotal = dueTotalOf(person, claims, rates, useSheetToday(sheetId));
  const claimed = claimedTotal(claims);

  return (
    <>
      <td data-testid="person-claimed">{claimed}</td>
      <td data-testid="person-due-total">{dueTotal === undefined ? 'n/a' : showHundredths(dueTotal)}</td>
      <td>
        <ul data-testid="claim-list">
          {claims.map((c) => (
            <ClaimRow
              key={c.id}
              sheetId={sheetId}
              user={user}
              claim={c}
              pct={rateOn(rates, person.grade, c.date)}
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
 * up, skipping the people whose due-total is n/a).
 */
function ClaimedTotal({ sheetId }: { sheetId: string }) {
  const claims = useClaims(sheetId);
  const people = usePeople(sheetId).data ?? [];
  const rates = useRates(sheetId).data;
  const today = useSheetToday(sheetId);
  const all = claims.data ?? [];
  const dueTotal = people.reduce((sum, p) => sum + (dueTotalOf(p, all, rates, today) ?? 0n), 0n);
  return (
    <p>
      Claimed total: <strong data-testid="rollup-claimed-total">{claimedTotal(all)}</strong>{' '}
      Due total: <strong data-testid="rollup-due-total">{showHundredths(dueTotal)}</strong>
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
        <th>Claims</th>
      </>
    ),
  }),
  PersonCells.fill({ order: 10, Component: PersonClaims }),
  SheetBody.fill({ order: 20, Component: ClaimedTotal }),
];
