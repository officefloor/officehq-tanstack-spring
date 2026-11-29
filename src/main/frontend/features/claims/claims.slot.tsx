import { useState } from 'react';
import { PersonRow } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
import { claimed, useClaims } from './claims';
import { ClaimForm } from './ClaimForm';

/** A person's claims: what they have claimed, their claims newest first, and the claim form. */
function PersonClaims({ sheet, personId }: { sheet: string; personId: number }) {
  const claims = useClaims(sheet);
  const [editingId, setEditing] = useState<number | undefined>();
  const mine = claims.data?.filter((c) => c.personId === personId) ?? [];
  const editing = mine.find((c) => c.id === editingId);
  return (
    <>
      <td>
        Claimed <span data-testid="person-claimed">{claimed(mine)}</span>
      </td>
      <td>
        {/* keyed so opening an editor (or closing it) re-fills the form from that claim */}
        <ClaimForm
          key={editing ? `edit-${editing.id}` : 'add'}
          sheet={sheet}
          personId={personId}
          editing={editing}
          onDone={() => setEditing(undefined)}
        />
        <table data-testid="claims-list">
          <tbody>
            {mine.map((c) => (
              <tr key={c.id} data-testid={`claim-row-${c.id}`}>
                <td data-testid="claim-amount">{c.amount}</td>
                <td data-testid="claim-date">{c.date}</td>
                <td data-testid="claim-note" style={{ whiteSpace: 'pre' }}>{c.note}</td>
                <td>
                  {editing?.id === c.id ? (
                    <button type="button" data-testid="claim-cancel" onClick={() => setEditing(undefined)}>
                      Cancel
                    </button>
                  ) : (
                    <button type="button" data-testid="claim-edit" onClick={() => setEditing(c.id)}>
                      Edit
                    </button>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </td>
    </>
  );
}

/** The sheet's claimed-total: everyone's claims added up. */
function ClaimedTotal({ sheet }: { sheet: string }) {
  const claims = useClaims(sheet);
  return (
    <section data-testid="rollup">
      Claimed total <strong data-testid="rollup-claimed-total">{claimed(claims.data ?? [])}</strong>
      {claims.isError && <p data-testid="claims-error">Could not load the claims.</p>}
    </section>
  );
}

export const contributions = [
  PersonRow.fill({ order: 10, Component: PersonClaims }),
  SheetBody.fill({ order: 20, Component: ClaimedTotal }),
];
