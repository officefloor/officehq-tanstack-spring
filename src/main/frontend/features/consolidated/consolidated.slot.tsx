import { useQuery } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { getJson, getJsonLive } from '../../api/http';
import { asString, useSearchParam } from '../../url/useSearchParam';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { GRADES, gradeOn, usePeople } from '../people/people';
import { useClaims } from '../claims/claims';
import { STATUSES } from '../summary/summary.slot';
import type { Person } from '../people/people';
import type { Claim } from '../claims/claims';
import { ratesOn, sumKnown, useRateByGrade, useRates } from '../rates/rates';
import type { Rate } from '../rates/rates';
import { personDueTotal, sheetDueTotalOf, useSheetDueTotal } from '../rates/rates.slot';
import { sheetOverdueOf, useSheetOverdue } from '../overdue/overdue.slot';
import { lateOf, useSheetFloor, useSheetLate } from '../sheet/sheet';
import type { Late, SheetInfo } from '../sheet/sheet';
import { useFig } from '../locale/locale';

// Consolidated figures: over the sheet and all its descendants (a sheet's children are the sheets
// naming it as their parent) — the number of people, and the due-total and overdue-total, each
// sheet's as that sheet shows it (with its own today, settings and rates), added up. A sheet with no
// children shows its own figures. While this screen is shown as of a date, they are the figures as
// of that date too: every sheet of the tree as it stood at the end of that day (the server answers
// each read so), with that date as the sheet's today.
// Per grade, the due-totals of the people on that grade (on each sheet's today; retired people left
// out), as each sheet's summary shows them, added up over the tree; per status, the number of claims
// in that status over the tree.

type Figures = { people: number; due: string; overdue: string; grades: string[]; statuses: number[] };

/** One sheet's per-grade due-totals (in GRADES order) and per-status claim counts (in STATUSES order). */
function breakdownOf(people: Person[], claims: Claim[], rates: Rate[], byGrade: Map<string, string>, floor: string, late: Late) {
  const active = people.filter((p) => !p.retired);
  const grades = GRADES.map((g) => sumKnown(active.filter((p) => gradeOn(p, late.today) === g)
    .map((p) => personDueTotal(p, claims, rates, byGrade, floor, late))));
  const statuses = STATUSES.map((st) => claims.filter((c) => c.status === st).length);
  return { grades, statuses };
}

const sheetPath = (id: string) => `/api/sheets/${encodeURIComponent(id)}`;

/**
 * One sheet's own figures — now, or as of this screen's as-of date when `asOf` is set — read and
 * computed exactly as that sheet's screen computes them.
 */
async function figuresOf(id: string, asOf: boolean): Promise<Figures> {
  const get = asOf ? getJson : getJsonLive;
  const [info, people, claims, rates] = await Promise.all([
    get<SheetInfo>(sheetPath(id)),
    get<Person[]>(`${sheetPath(id)}/people`),
    get<Claim[]>(`${sheetPath(id)}/claims`),
    get<Rate[]>(`${sheetPath(id)}/rates`),
  ]);
  const late = lateOf(info);
  const byGrade = ratesOn(rates, info.today);
  const due = sheetDueTotalOf(people, claims, rates, byGrade, info.floor, late);
  const overdue = sheetOverdueOf(people, {
    claims, rates, today: info.today, floor: info.floor, terms: info.terms, late,
  });
  return { people: people.length, due, overdue: overdue.total, ...breakdownOf(people, claims, rates, byGrade, info.floor, late) };
}

/**
 * The descendants' figures — and, while this screen is shown as of a date, the sheet's own too
 * (first), all as of that date — kept under the sheet's key so re-loading the sheet re-reads them.
 */
function useLiveFigures(asOf: string) {
  const [sheet] = useCurrentSheet();
  return useQuery({
    queryKey: ['sheet', sheet, 'consolidated', asOf] as const,
    queryFn: async () => {
      const ids = await getJsonLive<string[]>(`${sheetPath(sheet)}/descendants`);
      const dated = asOf !== '';
      return Promise.all((dated ? [sheet, ...ids] : ids).map((id) => figuresOf(id, dated)));
    },
    enabled: sheet !== '',
  });
}

function Consolidated() {
  const fig = useFig();
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const [asOf] = useSearchParam('asof', asString);
  const people = usePeople();
  const due = useSheetDueTotal();
  const overdue = useSheetOverdue();
  const claims = useClaims();
  const rates = useRates();
  const byGrade = useRateByGrade();
  const floor = useSheetFloor();
  const late = useSheetLate();
  const live = useLiveFigures(asOf);
  if (!user || !sheet) return null;
  // shown as of a date: the sheet's own figures are read as of it, with the descendants'
  const ready = live.isSuccess && (asOf !== '' || (people.isSuccess && claims.isSuccess && rates.isSuccess
    && floor !== '' && late !== undefined && due !== '' && overdue.total !== ''));
  const all: Figures[] = !ready ? [] : asOf !== '' ? live.data
    : [{ people: people.data!.length, due, overdue: overdue.total,
      ...breakdownOf(people.data!, claims.data!, rates.data!, byGrade, floor, late!) }, ...live.data];
  return (
    <section data-testid="consolidated">
      Consolidated: people{' '}
      <strong data-testid="consolidated-people-count">{ready ? String(all.reduce((n, f) => n + f.people, 0)) : ''}</strong>
      {', '}due <strong data-testid="consolidated-due-total">{fig(ready ? sumKnown(all.map((f) => f.due)) : '')}</strong>
      {', '}overdue{' '}
      <strong data-testid="consolidated-overdue-total">{fig(ready ? sumKnown(all.map((f) => f.overdue)) : '')}</strong>
      {GRADES.map((g, i) => (
        <span key={g}>
          {', '}grade {g} due{' '}
          <strong data-testid={`consolidated-grade-${g}-due-total`}>{fig(ready ? sumKnown(all.map((f) => f.grades[i])) : '')}</strong>
        </span>
      ))}
      {STATUSES.map((st, i) => (
        <span key={st}>
          {', '}{st}{' '}
          <strong data-testid={`consolidated-status-${st}-count`}>{ready ? String(all.reduce((n, f) => n + f.statuses[i], 0)) : ''}</strong>
        </span>
      ))}
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 31, Component: Consolidated });
