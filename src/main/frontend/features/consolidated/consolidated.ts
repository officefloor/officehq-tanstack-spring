import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { useClaims } from '../claims/claims';
import { usePeople } from '../people/people';
import { useRates } from '../rates/rates';
import { useSettings } from '../access/access';
import { usePools } from '../pools/pools';
import { useSheetToday } from '../session/session';
import { useAsOfParam } from '../session/AsOf';

/** A sheet's consolidated figures: over it and all its descendants (the sheets naming it as their
 *  parent, and theirs, on down), the number of people and each sheet's due-total and overdue-total
 *  (as that sheet shows them) added up; while an as-of date is set, every sheet of the tree as it stood
 *  at the end of that date. */
export type Consolidated = {
  people: number;
  dueTotal: string;
  overdueTotal: string;
  /** Per grade, the due-totals of the people on it (retired people left out) added up over the tree. */
  gradeDueTotals: Record<string, string>;
  /** Per status, how many claims are in it over the tree. */
  statusCounts: Record<string, number>;
  /** How many overdue claims count over the tree (each sheet's overdue count, added up). */
  overdueCount: number;
  /** Every person's settled-total, open-total and cut total over the tree, each trimmed once. */
  settledTotal: string;
  openTotal: string;
  cutTotal: string;
};

/** The sheet's consolidated figures. They are re-read whenever what the open sheet itself reads
 *  (its claims, people, rates, settings or today) is re-read, so they never lag its own figures. */
export function useConsolidated(sheet: string) {
  const claims = useClaims(sheet);
  const people = usePeople(sheet);
  const rates = useRates(sheet);
  const settings = useSettings(sheet);
  const pools = usePools(sheet);
  const today = useSheetToday();
  const [asOf] = useAsOfParam();
  const version = [claims.dataUpdatedAt, people.dataUpdatedAt, rates.dataUpdatedAt, settings.dataUpdatedAt, pools.dataUpdatedAt, today];
  return useQuery({
    queryKey: ['consolidated', sheet, asOf ?? '', ...version],
    queryFn: () => getJson<Consolidated>(`/api/sheets/${encodeURIComponent(sheet)}/consolidated`),
    enabled: today !== '',
    // while re-read, keep showing this sheet's last figures (never another sheet's)
    placeholderData: (prev, prevQuery) => (prevQuery?.queryKey[1] === sheet ? prev : undefined),
  });
}
