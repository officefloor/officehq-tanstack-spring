import { useState } from 'react';
import { PersonRow } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
import { type Person, usePeople } from '../people/people';
import { fromHundredths, hundredths, NA, type Rate, rateOf, useRates } from '../rates/rates';
import { useSettings } from '../access/access';
import { HttpError } from '../../api/http';
import { useCurrentUser, useSheetToday } from '../session/session';
import { type Claim, type ClaimAction, claimDue, claimed, counts, dueBy, figure, type Late, live, overdue, useClaimAction, useClaims } from './claims';
import { periodOf, usePeriods } from '../periods/periods';
import { ClaimForm } from './ClaimForm';

/** A claim's row: its fields, its due (fixed once settled, bound when stated, else live at the grade's rate in force on its date), its status and the buttons that change it. */
function ClaimRow({
  sheet,
  claim: c,
  rates,
  grade,
  floor,
  terms,
  today,
  latePct,
  editing,
  onEdit,
  onCancel,
}: {
  sheet: string;
  claim: Claim;
  rates: Rate[] | undefined;
  grade: string | undefined;
  floor: string | undefined;
  terms: string | undefined;
  today: string;
  latePct: string | undefined;
  editing: boolean;
  onEdit: () => void;
  onCancel: () => void;
}) {
  const action = useClaimAction(sheet, c.id);
  const periods = usePeriods(sheet);
  const [user] = useCurrentUser();
  // an Edit of a claim that is no longer a DRAFT is refused on the row: only a draft can be edited
  const [editRefused, setEditRefused] = useState(false);
  const act = (a: ClaimAction) => {
    setEditRefused(false);
    action.reset();
    action.mutate(a);
  };
  return (
    <tr data-testid={`claim-row-${c.id}`}>
      <td data-testid="claim-amount">{c.amount}</td>
      <td data-testid="claim-date">{c.date}</td>
      <td data-testid="claim-note" style={{ whiteSpace: 'pre' }}>{c.note}</td>
      <td>
        Due <span data-testid="claim-due">{figure(c, rates, grade, floor, { terms, today, pct: latePct })}</span>
      </td>
      <td>
        Stated <span data-testid="claim-stated">{c.stated ? 'yes' : 'no'}</span>
      </td>
      <td>
        Period <span data-testid="claim-period">{periodOf(periods.data, c.date)?.name ?? ''}</span>
      </td>
      <td>
        Due by <span data-testid="claim-due-by">{dueBy(c, terms)}</span>
      </td>
      <td>
        Overdue <span data-testid="claim-overdue">{terms === undefined || today === '' ? '' : overdue(c, terms, today) ? 'yes' : 'no'}</span>
      </td>
      <td data-testid="claim-number">{c.number ?? ''}</td>
      <td data-testid="claim-status">{c.status}</td>
      <td>
        Opened by <span data-testid="claim-opened-by">{c.openedBy ?? ''}</span>
      </td>
      <td>
        {editing ? (
          <button type="button" data-testid="claim-cancel" onClick={() => { setEditRefused(false); action.reset(); onCancel(); }}>
            Cancel
          </button>
        ) : (
          <button type="button" data-testid="claim-edit" onClick={() => {
            action.reset();
            if (c.status !== 'DRAFT') {
              setEditRefused(true);
              return;
            }
            setEditRefused(false);
            onEdit();
          }}>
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
        {(editRefused || action.isError) && (
          <p data-testid="claim-error">
            {editRefused
              ? `A ${c.status} claim cannot be edited; only a DRAFT can. To change it, void it and add a new one.`
              : action.error instanceof HttpError && action.error.status === 423
              ? 'The claim is dated inside a closed period.'
              : action.error instanceof HttpError && action.error.status === 409
              ? `A ${c.status} claim cannot be changed that way.`
              : action.error instanceof HttpError && action.error.status === 403
              ? c.openedBy === user.trim()
                ? 'Whoever opened a claim cannot settle it.'
                : 'Its due is above the clerk limit: only a steward can settle it.'
              : 'Could not change the claim.'}
          </p>
        )}
      </td>
    </tr>
  );
}

/** A person's due-total, in hundredths: the sum of the dues of their counting claims as their rows
 *  show them (rounded per claim) — a settled claim's frozen due, else the claim's figure (a stated
 *  claim's bound one, else its live one at the grade's rate in force on its date, at least the
 *  sheet's floor) plus its late charge; a live claim with no rate on its date adds nothing.
 *  Undefined (n/a) when the grade has no rate on the sheet's today (`pct`) and no settled or stated
 *  claim keeps a figure. */
function personDue(mine: Claim[], pct: string | undefined, rates: Rate[] | undefined, grade: string | undefined,
  floor: string | undefined, late: Late): bigint | undefined {
  let sum = 0n;
  let any = pct !== undefined;
  for (const c of mine.filter(counts)) {
    const fixed = c.settledDue !== null || (c.stated && c.statedDue !== null);
    if (fixed) {
      sum += claimDue(c, rates, grade, floor, late) ?? 0n;
      any = true;
    } else if (pct !== undefined && !c.stated) {
      sum += claimDue(c, rates, grade, floor, late) ?? 0n;
    }
  }
  return any ? sum : undefined;
}

/** A person's claims: what they have claimed, their claims newest first, and the claim form. */
function PersonClaims({ sheet, personId }: { sheet: string; personId: number }) {
  const claims = useClaims(sheet);
  const [editingId, setEditing] = useState<number | undefined>();
  const people = usePeople(sheet);
  const rates = useRates(sheet);
  const settings = useSettings(sheet).data;
  const floor = settings?.floor;
  const terms = settings?.terms;
  const latePct = settings?.latePct;
  const mine = claims.data?.filter((c) => c.personId === personId) ?? [];
  // what counts toward the person's figures: a held person's OPEN claims do not
  const counted = live(mine, people.data);
  const total = claimed(counted);
  const today = useSheetToday();
  const grade = people.data?.find((p) => p.id === personId)?.grade;
  // whether the person's due-total shows at all depends on a rate for their grade on the sheet's today
  const pct = rateOf(rates.data, grade, today);
  const editing = mine.find((c) => c.id === editingId);
  const lateOn: Late = { terms, today, pct: latePct };
  const late = overdueFigures(counted, lateOn, pct, rates.data, grade, floor);
  return (
    <>
      <td>
        Claimed <span data-testid="person-claimed">{total}</span>
      </td>
      <td>
        Due <span data-testid="person-due-total">{dueText(personDue(counted, pct, rates.data, grade, floor, lateOn))}</span>
      </td>
      <td>
        Overdue <span data-testid="person-overdue-count">{late.count}</span>{' '}
        <span data-testid="person-overdue-total">{fromHundredths(late.total)}</span>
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
                floor={floor}
                terms={terms}
                today={today}
                latePct={latePct}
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

/** A person's overdue figures: how many of their counting claims are overdue, and those claims' due
 *  added up (in hundredths) as their due-total adds it; `mine` are the claims that may count live. */
function overdueFigures(mine: Claim[], lateOn: Late, pct: string | undefined,
  rates: Rate[] | undefined, grade: string | undefined, floor: string | undefined): { count: number; total: bigint } {
  const late = mine.filter(counts).filter((c) => overdue(c, lateOn.terms, lateOn.today));
  return { count: late.length, total: personDue(late, pct, rates, grade, floor, lateOn) ?? 0n };
}

/** A due-total in hundredths as shown: n/a when undefined. */
function dueText(n: bigint | undefined): string {
  return n === undefined ? NA : fromHundredths(n);
}

/** The sheet's due-total: each person's due-total added up, skipping anyone whose due-total is n/a. */
function dueTotal(claims: Claim[], people: Person[], rates: Rate[] | undefined, today: string, floor: string,
  lateOn: Late): string {
  let sum = 0n;
  for (const p of people) {
    sum += personDue(live(claims, people).filter((c) => c.personId === p.id), rateOf(rates, p.grade, today), rates, p.grade,
      floor, lateOn) ?? 0n;
  }
  return fromHundredths(sum);
}

/** The sheet's overdue figures: each person's overdue count and overdue-total added up. */
function overdueTotals(claims: Claim[], people: Person[], rates: Rate[] | undefined, today: string, floor: string,
  lateOn: Late): { count: number; total: bigint } {
  let count = 0;
  let total = 0n;
  const counted = live(claims, people);
  for (const p of people) {
    const late = overdueFigures(counted.filter((c) => c.personId === p.id), lateOn, rateOf(rates, p.grade, today),
      rates, p.grade, floor);
    count += late.count;
    total += late.total;
  }
  return { count, total };
}

/** The sheet's claimed-total (everyone's claims added up), due-total and overdue figures. */
function ClaimedTotal({ sheet }: { sheet: string }) {
  const claims = useClaims(sheet);
  const people = usePeople(sheet);
  const rates = useRates(sheet);
  const today = useSheetToday();
  const settings = useSettings(sheet);
  const loaded = claims.data && people.data && rates.data && today && settings.data;
  const lateOn: Late | undefined = settings.data
    ? { terms: settings.data.terms, today, pct: settings.data.latePct } : undefined;
  const late = loaded ? overdueTotals(claims.data!, people.data!, rates.data, today, settings.data!.floor, lateOn!) : undefined;
  return (
    <section data-testid="rollup">
      Claimed total <strong data-testid="rollup-claimed-total">{claimed(live(claims.data ?? [], people.data))}</strong>{' '}
      Due total{' '}
      <strong data-testid="rollup-due-total">
        {loaded ? dueTotal(claims.data!, people.data!, rates.data, today, settings.data!.floor, lateOn!) : ''}
      </strong>{' '}
      Overdue <strong data-testid="rollup-overdue-count">{late ? late.count : ''}</strong>{' '}
      Overdue total <strong data-testid="rollup-overdue-total">{late ? fromHundredths(late.total) : ''}</strong>
      {claims.isError && <p data-testid="claims-error">Could not load the claims.</p>}
    </section>
  );
}

export const contributions = [
  PersonRow.fill({ order: 10, Component: PersonClaims }),
  SheetBody.fill({ order: 20, Component: ClaimedTotal }),
];
