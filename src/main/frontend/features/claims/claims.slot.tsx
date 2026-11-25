import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
import { asString, useSearchParam } from '../../url/useSearchParam';
import type { Person } from '../people/usePeople';
import { usePeople } from '../people/usePeople';
import { due, dueOf, hundredths, rateOn, showHundredths, useRates } from '../rates/useRates';
import { useSheetToday } from '../sheet/useSheet';
import { ClaimForm } from './ClaimForm';
import { ClaimRow } from './ClaimRow';
import { claimedTotal, useClaims } from './useClaims';

/** A person's claims, newest first, with the form that adds or edits them. */
function PersonClaims({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const claims = (useClaims(sheetId).data ?? []).filter((c) => c.personId === person.id);
  // Which claim's editor is open lives in the URL (`editClaim`).
  const [editId, setEditId] = useSearchParam('editClaim', asString);
  const editing = claims.find((c) => String(c.id) === editId);
  const rates = useRates(sheetId).data;
  // The person's due-total is at the rate in force on the sheet's today; each claim's due at the
  // rate in force on the claim's date.
  const pct = rateOn(rates, person.grade, useSheetToday(sheetId));
  const claimed = claimedTotal(claims);

  return (
    <>
      <td data-testid="person-claimed">{claimed}</td>
      <td data-testid="person-due-total">{due(claimed, pct)}</td>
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
 * up, skipping the people whose grade has no rate). These totals use the rates in force on the sheet's today; only a settled claim's own due is fixed.
 */
function ClaimedTotal({ sheetId }: { sheetId: string }) {
  const claims = useClaims(sheetId);
  const people = usePeople(sheetId).data ?? [];
  const rates = useRates(sheetId).data;
  const today = useSheetToday(sheetId);
  const all = claims.data ?? [];
  const dueTotal = people.reduce((sum, p) => {
    const pct = rateOn(rates, p.grade, today);
    if (pct === undefined) return sum;
    const claimed = hundredths(claimedTotal(all.filter((c) => c.personId === p.id)));
    return sum + dueOf(claimed, hundredths(pct));
  }, 0n);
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
