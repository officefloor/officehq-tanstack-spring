import { useQuery } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { getJson } from '../../api/http';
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

// Consolidated figures: over the sheet and all its descendants (a sheet's children are the sheets
// naming it as their parent) — the number of people, and the due-total and overdue-total, each
// sheet's as that sheet shows it (with its own today, settings and rates), added up. A sheet with no
// children shows its own figures.

type Figures = { people: number; due: string; overdue: string };

const sheetPath = (id: string) => `/api/sheets/${encodeURIComponent(id)}`;

/** One sheet's own figures, read and computed exactly as that sheet's screen computes them. */
async function figuresOf(id: string): Promise<Figures> {
  const [info, people, claims, rates] = await Promise.all([
    getJson<SheetInfo>(sheetPath(id)),
    getJson<Person[]>(`${sheetPath(id)}/people`),
    getJson<Claim[]>(`${sheetPath(id)}/claims`),
    getJson<Rate[]>(`${sheetPath(id)}/rates`),
  ]);
  const late = lateOf(info);
  const due = sheetDueTotalOf(people, claims, rates, ratesOn(rates, info.today), info.floor, late);
  const overdue = sheetOverdueOf(people, {
    claims, rates, today: info.today, floor: info.floor, terms: info.terms, late,
  });
  return { people: people.length, due, overdue: overdue.total };
}

/** The descendants' figures, kept under the sheet's key so re-loading the sheet re-reads them. */
function useDescendantFigures() {
  const [sheet] = useCurrentSheet();
  return useQuery({
    queryKey: ['sheet', sheet, 'consolidated'] as const,
    queryFn: async () => {
      const ids = await getJson<string[]>(`${sheetPath(sheet)}/descendants`);
      return Promise.all(ids.map(figuresOf));
    },
    enabled: sheet !== '',
  });
}

function Consolidated() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const people = usePeople();
  const due = useSheetDueTotal();
  const overdue = useSheetOverdue();
  const descendants = useDescendantFigures();
  if (!user || !sheet) return null;
  const ready = descendants.isSuccess && people.isSuccess && due !== '' && overdue.total !== '';
  const all = ready ? [{ people: people.data.length, due, overdue: overdue.total }, ...descendants.data] : [];
  return (
    <section data-testid="consolidated">
      Consolidated: people{' '}
      <strong data-testid="consolidated-people-count">{ready ? String(all.reduce((n, f) => n + f.people, 0)) : ''}</strong>
      {', '}due <strong data-testid="consolidated-due-total">{ready ? sumKnown(all.map((f) => f.due)) : ''}</strong>
      {', '}overdue{' '}
      <strong data-testid="consolidated-overdue-total">{ready ? sumKnown(all.map((f) => f.overdue)) : ''}</strong>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 31, Component: Consolidated });
