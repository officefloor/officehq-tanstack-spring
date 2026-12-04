import { useCallback, useEffect, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { getJson, getJsonCurrent } from '../../api/http';
import { asString, useSearchParam } from '../../url/useSearchParam';
import type { Claim } from '../claims/claimsQuery';
import type { Person } from '../people/peopleQuery';
import type { Rate } from '../rates/ratesQuery';
import type { Settings } from '../settings/settingsQuery';
import type { Sheet } from '../sheet/sheetQuery';
import { AppHeader } from '../../slots/defs/appHeader';
import { formatCents, useClaims } from '../claims/claimsQuery';
import { sheetOverdue, useOverdueInputs } from '../claims/overdue.slot';
import { usePeople } from '../people/peopleQuery';
import { sheetDueCents } from '../rates/due.slot';
import { useRates } from '../rates/ratesQuery';
import { useCurrentUser, useSheetId } from '../session/session';
import { lateOf, useFloor, useLate } from '../settings/settingsQuery';
import { sheetKey, useSheet } from '../sheet/sheetQuery';

/** A sheet's figures as its header shows them: its people, its due-total and overdue-total in cents. */
type Figures = { people: number; due: number; overdue: number };

/** The ids of a sheet's descendants (the sheets naming it as their parent, their children, ...). */
function useDescendants(sheetId: string, user: string, enabled: boolean, current: boolean) {
  return useQuery({
    queryKey: current ? currentKey(sheetId, 'descendants') : [...sheetKey(sheetId), 'descendants'],
    queryFn: () => (current ? getJsonCurrent : getJson)<string[]>(`/api/sheets/${encodeURIComponent(sheetId)}/descendants`, user),
    enabled: enabled && sheetId !== '' && user !== '',
  });
}

/** The key of a read of the sheet as the store holds it now, apart from the screen's as-of reads. */
const currentKey = (sheetId: string, what: string) => ['current', ...sheetKey(sheetId), what] as const;

/** A read of the sheet as the store holds it now, whatever as-of date the screen shows. */
function useCurrent<T>(sheetId: string, user: string, what: string, path: string, enabled = true) {
  return useQuery({
    queryKey: currentKey(sheetId, what),
    queryFn: () => getJsonCurrent<T>(`/api/sheets/${encodeURIComponent(sheetId)}${path}`, user),
    enabled: enabled && sheetId !== '' && user !== '',
  });
}

/** Report a sheet's figures once known, and withdraw them when the sheet leaves the screen. */
function useReport(sheetId: string, figures: Figures | undefined, report: (id: string, f: Figures | undefined) => void) {
  const key = figures ? `${figures.people}:${figures.due}:${figures.overdue}` : '';
  useEffect(() => {
    report(sheetId, figures);
    // figures is captured by its key
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [sheetId, key, report]);
  useEffect(() => () => report(sheetId, undefined), [sheetId, report]);
}

/**
 * One sheet's figures as the store holds them now, while the screen shows an as-of date: the
 * consolidated figures are the sheets' current ones, not as of the date.
 */
function CurrentSheetFigures({ sheetId, user, report }: { sheetId: string; user: string; report: (id: string, f: Figures | undefined) => void }) {
  const sheet = useCurrent<Sheet>(sheetId, user, 'sheet', '');
  const ok = sheet.isSuccess;
  const people = useCurrent<Person[]>(sheetId, user, 'people', '/people', ok);
  const claims = useCurrent<Claim[]>(sheetId, user, 'claims', '/claims', ok);
  const rates = useCurrent<Rate[]>(sheetId, user, 'rates', '/rates', ok);
  const settings = useCurrent<Settings>(sheetId, user, 'settings', '/settings', ok);
  const today = sheet.data?.today ?? '';
  const floor = settings.data?.floor;
  const late = lateOf(settings.data, today, claims.data, people.data);

  let figures: Figures | undefined;
  if (people.data && claims.data && rates.data && today && floor && late) {
    figures = {
      people: people.data.length,
      due: sheetDueCents(people.data, claims.data, rates.data, today, floor, late),
      overdue: sheetOverdue(people.data, claims.data, rates.data, floor, late).cents,
    };
  }
  useReport(sheetId, figures, report);
  return null;
}

/** One sheet's figures, worked out by the same functions as its header counters; reported once known. */
function SheetFigures({ sheetId, user, report }: { sheetId: string; user: string; report: (id: string, f: Figures | undefined) => void }) {
  const sheet = useSheet(sheetId, user);
  const people = usePeople(sheetId, user, sheet.isSuccess);
  const claims = useClaims(sheetId, user, sheet.isSuccess);
  const rates = useRates(sheetId, user, sheet.isSuccess);
  const floor = useFloor(sheetId, user, sheet.isSuccess);
  const late = useLate(sheetId, user, sheet.isSuccess);
  const overdueInputs = useOverdueInputs(sheetId, user, sheet.isSuccess);
  const today = sheet.data?.today ?? '';

  let figures: Figures | undefined;
  if (people.data && claims.data && rates.data && today && floor && late && overdueInputs) {
    figures = {
      people: people.data.length,
      due: sheetDueCents(people.data, claims.data, rates.data, today, floor, late),
      overdue: sheetOverdue(people.data, overdueInputs.claims, overdueInputs.rates, overdueInputs.floor, overdueInputs.late).cents,
    };
  }
  useReport(sheetId, figures, report);
  return null;
}

// Consolidated figures over the sheet and all its descendants: the number of people, and each
// sheet's due-total and overdue-total as that sheet shows it, added up. A sheet with no children
// shows its own figures. They are the figures as the store holds them now, even while the screen
// shows the sheet as of a date.
function ConsolidatedFigures() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const [asOf] = useSearchParam('asof', asString);
  const current = !!asOf;
  const descendants = useDescendants(sheetId, user, sheet.isSuccess, current);
  const [byId, setById] = useState<Record<string, Figures | undefined>>({});
  const report = useCallback((id: string, f: Figures | undefined) => {
    setById((prev) => (prev[id] === f || (prev[id] && f && prev[id]!.people === f.people && prev[id]!.due === f.due && prev[id]!.overdue === f.overdue)
      ? prev : { ...prev, [id]: f }));
  }, []);

  if (!user || !sheet.data) return null;

  const ids = descendants.data ? [sheetId, ...descendants.data.filter((d) => d !== sheetId)] : [];
  const all = ids.length > 0 ? ids.map((id) => byId[id]) : [];
  const ready = all.length > 0 && all.every((f) => f !== undefined);
  const sum = (pick: (f: Figures) => number) => all.reduce((a, f) => a + pick(f!), 0);

  return (
    <section data-testid="consolidated-figures">
      {ids.map((id) =>
        current ? (
          <CurrentSheetFigures key={`current-${id}`} sheetId={id} user={user} report={report} />
        ) : (
          <SheetFigures key={id} sheetId={id} user={user} report={report} />
        ),
      )}
      Consolidated — people: <strong data-testid="consolidated-people-count">{ready ? String(sum((f) => f.people)) : ''}</strong>{' '}
      due total: <strong data-testid="consolidated-due-total">{ready ? formatCents(sum((f) => f.due)) : ''}</strong>{' '}
      overdue total: <strong data-testid="consolidated-overdue-total">{ready ? formatCents(sum((f) => f.overdue)) : ''}</strong>
    </section>
  );
}

export const contribution = AppHeader.fill({ order: 25, Component: ConsolidatedFigures });
