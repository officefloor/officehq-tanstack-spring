import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
import { asString, useSearchParam } from '../../url/useSearchParam';
import type { Person } from '../people/usePeople';
import { usePeople } from '../people/usePeople';
import { due, dueOf, hundredths, rateFor, showHundredths, useRates } from '../rates/useRates';
import { ClaimForm } from './ClaimForm';
import { claimedTotal, useClaims } from './useClaims';

/** A person's claims, newest first, with the form that adds or edits them. */
function PersonClaims({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const claims = (useClaims(sheetId).data ?? []).filter((c) => c.personId === person.id);
  // Which claim's editor is open lives in the URL (`editClaim`).
  const [editId, setEditId] = useSearchParam('editClaim', asString);
  const editing = claims.find((c) => String(c.id) === editId);
  const pct = rateFor(useRates(sheetId).data, person.grade);
  const claimed = claimedTotal(claims);

  return (
    <>
      <td data-testid="person-claimed">{claimed}</td>
      <td data-testid="person-due-total">{due(claimed, pct)}</td>
      <td>
        <ul data-testid="claim-list">
          {claims.map((c) => (
            <li key={c.id} data-testid={`claim-row-${c.id}`}>
              <span data-testid="claim-amount">{c.amount}</span>{' '}
              <span data-testid="claim-date">{c.date}</span>{' '}
              <span data-testid="claim-note">{c.note}</span>{' '}
              <span>due </span><span data-testid="claim-due">{due(c.amount, pct)}</span>{' '}
              {editing?.id === c.id ? (
                <button type="button" data-testid="claim-cancel" onClick={() => setEditId(undefined)}>
                  Cancel
                </button>
              ) : (
                <button type="button" data-testid="claim-edit" onClick={() => setEditId(String(c.id))}>
                  Edit
                </button>
              )}
            </li>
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
 * The sheet's claimed-total (everyone's claims added up) and due-total (everyone's due-total added
 * up, skipping the people whose grade has no rate).
 */
function ClaimedTotal({ sheetId }: { sheetId: string }) {
  const claims = useClaims(sheetId);
  const people = usePeople(sheetId).data ?? [];
  const rates = useRates(sheetId).data;
  const all = claims.data ?? [];
  const dueTotal = people.reduce((sum, p) => {
    const pct = rateFor(rates, p.grade);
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
