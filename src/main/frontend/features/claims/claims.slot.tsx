import { useState } from 'react';
import { PersonRow } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
import { type Person, usePeople } from '../people/people';
import { due, dueOf, fromHundredths, hundredths, type Rate, rateOf, useRates } from '../rates/rates';
import { type Claim, claimed, useClaims } from './claims';
import { ClaimForm } from './ClaimForm';

/** A person's claims: what they have claimed, their claims newest first, and the claim form. */
function PersonClaims({ sheet, personId }: { sheet: string; personId: number }) {
  const claims = useClaims(sheet);
  const [editingId, setEditing] = useState<number | undefined>();
  const people = usePeople(sheet);
  const rates = useRates(sheet);
  const mine = claims.data?.filter((c) => c.personId === personId) ?? [];
  const total = claimed(mine);
  const pct = rateOf(rates.data, people.data?.find((p) => p.id === personId)?.grade);
  const editing = mine.find((c) => c.id === editingId);
  return (
    <>
      <td>
        Claimed <span data-testid="person-claimed">{total}</span>
      </td>
      <td>
        Due <span data-testid="person-due-total">{due(total, pct)}</span>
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
                  Due <span data-testid="claim-due">{due(c.amount, pct)}</span>
                </td>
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

/** The sheet's due-total: each person's due-total (their claimed at their grade's rate, rounded)
 *  added up, skipping anyone whose grade has no rate. */
function dueTotal(claims: Claim[], people: Person[], rates: Rate[] | undefined): string {
  let sum = 0n;
  for (const p of people) {
    const pct = rateOf(rates, p.grade);
    if (pct === undefined) continue;
    sum += dueOf(hundredths(claimed(claims.filter((c) => c.personId === p.id))), pct);
  }
  return fromHundredths(sum);
}

/** The sheet's claimed-total (everyone's claims added up) and due-total. */
function ClaimedTotal({ sheet }: { sheet: string }) {
  const claims = useClaims(sheet);
  const people = usePeople(sheet);
  const rates = useRates(sheet);
  const loaded = claims.data && people.data && rates.data;
  return (
    <section data-testid="rollup">
      Claimed total <strong data-testid="rollup-claimed-total">{claimed(claims.data ?? [])}</strong>{' '}
      Due total{' '}
      <strong data-testid="rollup-due-total">
        {loaded ? dueTotal(claims.data!, people.data!, rates.data) : ''}
      </strong>
      {claims.isError && <p data-testid="claims-error">Could not load the claims.</p>}
    </section>
  );
}

export const contributions = [
  PersonRow.fill({ order: 10, Component: PersonClaims }),
  SheetBody.fill({ order: 20, Component: ClaimedTotal }),
];
