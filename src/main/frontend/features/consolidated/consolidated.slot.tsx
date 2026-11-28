import { useQuery } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { getJson, getJsonLive } from '../../api/http';
import { asString, useSearchParam } from '../../url/useSearchParam';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { usePeople } from '../people/people';
import type { Person } from '../people/people';
import type { Claim } from '../claims/claims';
import { ratesOn, sumKnown } from '../rates/rates';
import type { Rate } from '../rates/rates';
import { sheetDueTotalOf, useSheetDueTotal } from '../rates/rates.slot';
import { sheetOverdueOf, useSheetOverdue } from '../overdue/overdue.slot';
import { lateOf } from '../sheet/sheet';
import type { SheetInfo } from '../sheet/sheet';
import { useFig } from '../locale/locale';

// Consolidated figures: over the sheet and all its descendants (a sheet's children are the sheets
// naming it as their parent) — the number of people, and the due-total and overdue-total, each
// sheet's as that sheet shows it (with its own today, settings and rates), added up. A sheet with no
// children shows its own figures. While this screen is shown as of a date, they are the figures as
// of that date too: every sheet of the tree as it stood at the end of that day (the server answers
// each read so), with that date as the sheet's today.

type Figures = { people: number; due: string; overdue: string };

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
  const due = sheetDueTotalOf(people, claims, rates, ratesOn(rates, info.today), info.floor, late);
  const overdue = sheetOverdueOf(people, {
    claims, rates, today: info.today, floor: info.floor, terms: info.terms, late,
  });
  return { people: people.length, due, overdue: overdue.total };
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
  const live = useLiveFigures(asOf);
  if (!user || !sheet) return null;
  // shown as of a date: the sheet's own figures are read as of it, with the descendants'
  const ready = live.isSuccess && (asOf !== '' || (people.isSuccess && due !== '' && overdue.total !== ''));
  const all = !ready ? [] : asOf !== '' ? live.data
    : [{ people: people.data!.length, due, overdue: overdue.total }, ...live.data];
  return (
    <section data-testid="consolidated">
      Consolidated: people{' '}
      <strong data-testid="consolidated-people-count">{ready ? String(all.reduce((n, f) => n + f.people, 0)) : ''}</strong>
      {', '}due <strong data-testid="consolidated-due-total">{fig(ready ? sumKnown(all.map((f) => f.due)) : '')}</strong>
      {', '}overdue{' '}
      <strong data-testid="consolidated-overdue-total">{fig(ready ? sumKnown(all.map((f) => f.overdue)) : '')}</strong>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 31, Component: Consolidated });
