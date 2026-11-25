import { Fragment } from 'react';
import { useFigure } from '../locale/useLocale';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { useClaims } from '../claims/useClaims';
import type { Person } from '../people/usePeople';
import { showHundredths, useRates } from '../rates/useRates';
import { useFloor, useLate } from '../settings/useSettings';
import { useSheetToday } from '../sheet/useSheet';
import { personPeriodCarried, personPeriodDue, usePeriods } from './usePeriods';

/** A header cell per period on the sheet. */
function PeriodHeaders({ sheetId }: { sheetId: string }) {
  const periods = usePeriods(sheetId).data ?? [];
  return (
    <>
      {periods.map((p) => (
        <Fragment key={p.id}>
          <th>{p.name} due</th>
          <th>{p.name} carried</th>
        </Fragment>
      ))}
    </>
  );
}

/**
 * The person's due-total for every period on the sheet: live while the period is open, the figure
 * fixed when it was closed otherwise (0.00 for someone added since); and beside it, what is carried
 * into the period from earlier periods (likewise live while open, fixed while closed or soft-closed).
 */
function PersonPeriods({ sheetId, person }: { sheetId: string; person: Person }) {
  const fig = useFigure();
  const periods = usePeriods(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const rates = useRates(sheetId).data;
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, useSheetToday(sheetId));
  return (
    <>
      {periods.map((p) => (
        <Fragment key={p.id}>
          <td data-testid={`person-period-${p.name}-due-total`}>
            {fig(showHundredths(personPeriodDue(p, person, claims, rates, floor, late)))}
          </td>
          <td data-testid={`person-period-${p.name}-carried`}>
            {fig(showHundredths(personPeriodCarried(p, periods, person, claims, rates, floor, late)))}
          </td>
        </Fragment>
      ))}
    </>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 15, Component: PeriodHeaders }),
  PersonCells.fill({ order: 15, Component: PersonPeriods }),
];
