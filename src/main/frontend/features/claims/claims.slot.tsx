import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
import { asString, useSearchParam } from '../../url/useSearchParam';
import type { Person } from '../people/usePeople';
import { ClaimForm } from './ClaimForm';
import { claimedTotal, useClaims } from './useClaims';

/** A person's claims, newest first, with the form that adds or edits them. */
function PersonClaims({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const claims = (useClaims(sheetId).data ?? []).filter((c) => c.personId === person.id);
  // Which claim's editor is open lives in the URL (`editClaim`).
  const [editId, setEditId] = useSearchParam('editClaim', asString);
  const editing = claims.find((c) => String(c.id) === editId);

  return (
    <>
      <td data-testid="person-claimed">{claimedTotal(claims)}</td>
      <td>
        <ul data-testid="claim-list">
          {claims.map((c) => (
            <li key={c.id} data-testid={`claim-row-${c.id}`}>
              <span data-testid="claim-amount">{c.amount}</span>{' '}
              <span data-testid="claim-date">{c.date}</span>{' '}
              <span data-testid="claim-note">{c.note}</span>{' '}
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

/** The sheet's claimed-total: everyone's claims added up. */
function ClaimedTotal({ sheetId }: { sheetId: string }) {
  const claims = useClaims(sheetId);
  return (
    <p>
      Claimed total: <strong data-testid="rollup-claimed-total">{claimedTotal(claims.data ?? [])}</strong>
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
        <th>Claims</th>
      </>
    ),
  }),
  PersonCells.fill({ order: 10, Component: PersonClaims }),
  SheetBody.fill({ order: 20, Component: ClaimedTotal }),
];
