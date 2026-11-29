import { useState } from 'react';
import { PersonRow } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
import { type Person, usePeople } from '../people/people';
import { due, dueOf, fromHundredths, hundredths, type Rate, rateOf, useRates } from '../rates/rates';
import { HttpError } from '../../api/http';
import { useSheetToday } from '../session/session';
import { type Claim, type ClaimAction, claimed, useClaimAction, useClaims } from './claims';
import { ClaimForm } from './ClaimForm';

/** A claim's row: its fields, its due (fixed once settled, else live at the grade's rate in force on its date), its status and the buttons that change it. */
function ClaimRow({
  sheet,
  claim: c,
  rates,
  grade,
  editing,
  onEdit,
  onCancel,
}: {
  sheet: string;
  claim: Claim;
  rates: Rate[] | undefined;
  grade: string | undefined;
  editing: boolean;
  onEdit: () => void;
  onCancel: () => void;
}) {
  const action = useClaimAction(sheet, c.id);
  const act = (a: ClaimAction) => {
    action.reset();
    action.mutate(a);
  };
  return (
    <tr data-testid={`claim-row-${c.id}`}>
      <td data-testid="claim-amount">{c.amount}</td>
      <td data-testid="claim-date">{c.date}</td>
      <td data-testid="claim-note" style={{ whiteSpace: 'pre' }}>{c.note}</td>
      <td>
        Due <span data-testid="claim-due">{c.settledDue ?? due(c.amount, rateOf(rates, grade, c.date))}</span>
      </td>
      <td data-testid="claim-number">{c.number ?? ''}</td>
      <td data-testid="claim-status">{c.status}</td>
      <td>
        {editing ? (
          <button type="button" data-testid="claim-cancel" onClick={() => { action.reset(); onCancel(); }}>
            Cancel
          </button>
        ) : (
          <button type="button" data-testid="claim-edit" onClick={() => { action.reset(); onEdit(); }}>
            Edit
          </button>
        )}{' '}
        {/* always offered: a change the status does not allow is refused with the claim's error */}
        <button type="button" data-testid="claim-open" disabled={action.isPending} onClick={() => act('open')}>
          Open
        </button>{' '}
        <button type="button" data-testid="claim-settle" disabled={action.isPending} onClick={() => act('settle')}>
          Settle
        </button>{' '}
        <button type="button" data-testid="claim-void" disabled={action.isPending} onClick={() => act('void')}>
          Void
        </button>
        {action.isError && (
          <p data-testid="claim-error">
            {action.error instanceof HttpError && action.error.status === 409
              ? `A ${c.status} claim cannot be changed that way.`
              : 'Could not change the claim.'}
          </p>
        )}
      </td>
    </tr>
  );
}

/** A person's claims: what they have claimed, their claims newest first, and the claim form. */
function PersonClaims({ sheet, personId }: { sheet: string; personId: number }) {
  const claims = useClaims(sheet);
  const [editingId, setEditing] = useState<number | undefined>();
  const people = usePeople(sheet);
  const rates = useRates(sheet);
  const mine = claims.data?.filter((c) => c.personId === personId) ?? [];
  const total = claimed(mine);
  const today = useSheetToday();
  const grade = people.data?.find((p) => p.id === personId)?.grade;
  // what a person is due on their claims is at their grade's rate in force on the sheet's today
  const pct = rateOf(rates.data, grade, today);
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
              <ClaimRow
                key={c.id}
                sheet={sheet}
                claim={c}
                rates={rates.data}
                grade={grade}
                editing={editing?.id === c.id}
                onEdit={() => setEditing(c.id)}
                onCancel={() => setEditing(undefined)}
              />
            ))}
          </tbody>
        </table>
      </td>
    </>
  );
}

/** The sheet's due-total: each person's due-total (their claimed at their grade's rate in force on
 *  the sheet's today, rounded) added up, skipping anyone whose grade has no rate then. */
function dueTotal(claims: Claim[], people: Person[], rates: Rate[] | undefined, today: string): string {
  let sum = 0n;
  for (const p of people) {
    const pct = rateOf(rates, p.grade, today);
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
  const today = useSheetToday();
  const loaded = claims.data && people.data && rates.data && today;
  return (
    <section data-testid="rollup">
      Claimed total <strong data-testid="rollup-claimed-total">{claimed(claims.data ?? [])}</strong>{' '}
      Due total{' '}
      <strong data-testid="rollup-due-total">
        {loaded ? dueTotal(claims.data!, people.data!, rates.data, today) : ''}
      </strong>
      {claims.isError && <p data-testid="claims-error">Could not load the claims.</p>}
    </section>
  );
}

export const contributions = [
  PersonRow.fill({ order: 10, Component: PersonClaims }),
  SheetBody.fill({ order: 20, Component: ClaimedTotal }),
];
