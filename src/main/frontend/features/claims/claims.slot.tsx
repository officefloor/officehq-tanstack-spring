import { useState } from 'react';
import type { ReactNode } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useFigure } from '../locale/useLocale';
import { useColumnShown } from '../columns/useColumns';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
import { asString, useSearchParam } from '../../url/useSearchParam';
import type { Person } from '../people/usePeople';
import { gradeOn, usePeople } from '../people/usePeople';
import { rateForClaim, showHundredths, useRates } from '../rates/useRates';
import { periodOf, usePeriods } from '../periods/usePeriods';
import { useSheetToday } from '../sheet/useSheet';
import { ClaimForm } from './ClaimForm';
import { ClaimRow } from './ClaimRow';
import { ExportClaims } from './ExportClaims';
import { overdueOf, scoreOf, useSheetTotals } from './useSheetTotals';
import { agedDueOf, dueTotalOf, excessOf, splitDueOf } from './dueTotal';
import { useFloor, useLate, useSettings } from '../settings/useSettings';
import type { Claim } from './useClaims';
import { claimedTotal, claimsKey, deferredOn, dueBy, overdue, peopleById, useClaims } from './useClaims';

/**
 * A person's band while both score thresholds are set: HIGH at or above the high one, MID at or above
 * the mid one, else LOW; '' while either is blank.
 */
function bandOf(score: bigint, mid: number | null | undefined, high: number | null | undefined): string {
  if (mid == null || high == null) return '';
  if (score >= BigInt(high)) return 'HIGH';
  if (score >= BigInt(mid)) return 'MID';
  return 'LOW';
}

/** A person's claims, newest first, with the form that adds or edits them. */
function PersonClaims({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const fig = useFigure();
  const queryClient = useQueryClient();
  const shown = useColumnShown(sheetId, user);
  const all = useClaims(sheetId).data ?? [];
  const claims = all.filter((c) => c.personId === person.id);
  const people = usePeople(sheetId).data ?? [];
  // Which claim's editor is open lives in the URL (`editClaim`).
  const [editId, setEditId] = useSearchParam('editClaim', asString);
  const editing = claims.find((c) => String(c.id) === editId);
  // Why the last save of a claim's editor was refused: its editor closes (its lock released) and
  // the add form shows the message.
  const [refusal, setRefusal] = useState<ReactNode | null>(null);
  const rates = useRates(sheetId).data;
  const periods = usePeriods(sheetId).data;
  const floor = useFloor(sheetId);
  // Each claim's due is at the rate in force on the claim's date; the person's due-total adds up
  // those rounded figures.
  const today = useSheetToday(sheetId);
  const charges = useLate(sheetId, today);
  // Held to the sheet's cap; what is above it shows as the excess.
  // A shared claim's parts (of anyone's claims) move between its own person and its holders.
  const dueTotal = dueTotalOf(person, all, rates, today, floor, charges, people);
  const excess = excessOf(person, all, rates, today, floor, charges, people);
  const claimed = claimedTotal(claims, peopleById([person]), today);
  const late = overdueOf(person, claims, rates, today, floor, charges);
  const aged = agedDueOf(person, claims, rates, today, floor, charges);
  const split = splitDueOf(person, all, rates, today, floor, charges, people);
  const score = scoreOf(split.scored, late.count);
  const settings = useSettings(sheetId).data;
  const band = bandOf(score, settings?.scoreMid, settings?.scoreHigh);

  return (
    <>
      {shown('claimed') && <td data-testid="person-claimed">{fig(claimed)}</td>}
      {shown('due-total') && <td data-testid="person-due-total">{fig(dueTotal === undefined ? 'n/a' : showHundredths(dueTotal))}</td>}
      {shown('excess') && <td data-testid="person-excess">{fig(showHundredths(excess))}</td>}
      {shown('overdue-count') && <td data-testid="person-overdue-count">{late.count}</td>}
      {shown('overdue-total') && <td data-testid="person-overdue-total">{fig(showHundredths(late.total))}</td>}
      <td data-testid="person-aged-0-30">{fig(showHundredths(aged.d0to30))}</td>
      <td data-testid="person-aged-31-60">{fig(showHundredths(aged.d31to60))}</td>
      <td data-testid="person-aged-61">{fig(showHundredths(aged.d61))}</td>
      <td data-testid="person-settled-total">{fig(showHundredths(split.settled))}</td>
      <td data-testid="person-open-total">{fig(showHundredths(split.open))}</td>
      <td data-testid="person-score">{score.toString()}</td>
      <td data-testid="person-band">{band}</td>
      <td>
        <ul data-testid="claim-list">
          {claims.map((c) => (
            <ClaimRow
              key={c.id}
              sheetId={sheetId}
              user={user}
              claim={c}
              pct={rateForClaim(rates, gradeOn(person, c.date), c.date, c.addedSeq)}
              floor={floor}
              late={charges}
              period={periodOf(periods, c.dueBy)?.name ?? ''}
              dueBy={dueBy(c)}
              overdue={overdue(c, today, charges.grace)}
              deferred={deferredOn(c, today)}
              editing={editing?.id === c.id}
              onEdit={() => { setRefusal(null); setEditId(String(c.id)); }}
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
          onRefused={(message) => {
            if (editing) {
              void postJson(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${editing.id}/unlock`, { user })
                .catch(() => undefined)
                .finally(() => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }));
            }
            setEditId(undefined);
            setRefusal(message);
          }}
          refusal={editing ? null : refusal}
          onClearRefusal={() => setRefusal(null)}
        />
      </td>
    </>
  );
}

/**
 * The sheet's claimed-total (everyone's OPEN, PENDING and SETTLED claims added up, leaving out corrections), due-total (everyone's due-total
 * trimmed and added up, skipping the people whose due-total is n/a), overdue count (everyone's added up) and
 * overdue-total, settled-total and open-total (everyone's trimmed and added up), and age buckets (everyone's added
 * up, not trimmed); see trimmedSum.
 */
function ClaimedTotal({ sheetId }: { sheetId: string }) {
  const fig = useFigure();
  const claims = useClaims(sheetId);
  const people = usePeople(sheetId).data ?? [];
  const all = claims.data ?? [];
  const { dueTotal, overdueCount, overdueTotal, settledTotal, openTotal, aged } = useSheetTotals(sheetId);
  const today = useSheetToday(sheetId);
  return (
    <p>
      Claimed total: <strong data-testid="rollup-claimed-total">{fig(claimedTotal(all, peopleById(people), today))}</strong>{' '}
      Due total: <strong data-testid="rollup-due-total">{fig(showHundredths(dueTotal))}</strong>{' '}
      Overdue: <strong data-testid="rollup-overdue-count">{overdueCount}</strong>{' '}
      Overdue total: <strong data-testid="rollup-overdue-total">{fig(showHundredths(overdueTotal))}</strong>{' '}
      Settled total: <strong data-testid="rollup-settled-total">{fig(showHundredths(settledTotal))}</strong>{' '}
      Open total: <strong data-testid="rollup-open-total">{fig(showHundredths(openTotal))}</strong>{' '}
      Aged 0–30: <strong data-testid="rollup-aged-0-30">{fig(showHundredths(aged.d0to30))}</strong>{' '}
      Aged 31–60: <strong data-testid="rollup-aged-31-60">{fig(showHundredths(aged.d31to60))}</strong>{' '}
      Aged 61+: <strong data-testid="rollup-aged-61">{fig(showHundredths(aged.d61))}</strong>{' '}
      <ExportClaims sheetId={sheetId} />
      {claims.isError && <span role="alert" data-testid="claims-error"> The claims could not be read.</span>}
    </p>
  );
}

export const contributions = [
  PersonColumns.fill({
    order: 10,
    Component: ({ sheetId, user }: { sheetId: string; user: string }) => {
      const shown = useColumnShown(sheetId, user);
      return (
      <>
        {shown('claimed') && <th>Claimed</th>}
        {shown('due-total') && <th>Due</th>}
        {shown('excess') && <th>Excess</th>}
        {shown('overdue-count') && <th>Overdue</th>}
        {shown('overdue-total') && <th>Overdue total</th>}
        <th>Aged 0–30</th>
        <th>Aged 31–60</th>
        <th>Aged 61+</th>
        <th>Settled total</th>
        <th>Open total</th>
        <th>Score</th>
        <th>Band</th>
        <th>Claims</th>
      </>
      );
    },
  }),
  PersonCells.fill({ order: 10, Component: PersonClaims }),
  SheetBody.fill({ order: 20, Component: ClaimedTotal }),
];
