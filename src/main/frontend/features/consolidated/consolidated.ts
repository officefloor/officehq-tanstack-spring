import { useQuery } from '@tanstack/react-query';
import { asUser, currentAsOf, currentPreview, getJson, getJsonNow, PREVIEW_HEADER } from '../../api/http';
import { useCurrentUser } from '../session/session';
import { sheetKey } from '../sheet/sheet';
import type { Sheet } from '../sheet/sheet';
import type { Person } from '../people/people';
import type { Claim } from '../claims/claims';
import type { Rate } from '../rates/rates';
import type { Settings } from '../settings/settings';
import { sheetFigures } from '../claims/totals';
import type { Pool } from '../pools/pools';

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;

/** Under the sheet's key, so loading the sheet re-reads its descendants' figures. */
export const descendantsKey = (sheetId: string) => [...sheetKey(sheetId), 'descendants'] as const;

export type Figures = {
  peopleCount: number;
  dueCents: bigint;
  overdueCents: bigint;
  /** Each person's capped due-total (n/a left out), untrimmed. */
  dueFigures: bigint[];
  /** Each person's overdue-total, untrimmed. */
  overdueFigures: bigint[];
  /** Each person's settled-total, untrimmed. */
  settledFigures: bigint[];
  /** Each person's open-total, untrimmed. */
  openFigures: bigint[];
  /** Each person's cut total, untrimmed. */
  cutFigures: bigint[];
  /** Each person's name and aliases. */
  names: string[][];
  /** Per grade: the due-totals of the people on it (retired people left out), added up. */
  gradeCents: Record<string, bigint>;
  /** Per status: how many of the sheet's claims have it. */
  statusCounts: Record<string, number>;
  /** How many overdue claims count, as the sheet's own totals count them. */
  overdueCount: number;
};

/** The figures of one sheet as that sheet itself shows them now (at its own today); while an
 *  as-of date is set, as it stood at the end of that date, with that date as its today. */
export async function figuresOf(sheetId: string, today: string, user: string, asOf: string, preview = ''): Promise<Figures> {
  // While an as-of date is set, every read carries it (the server answers as of then).
  // Under a preview date (this screen's own sheet only), every read carries it and the date stands in
  // for the sheet's today.
  const previewing = asOf === '' && preview !== '';
  const get = previewing
    ? <T,>(path: string, headers: Record<string, string>) => getJsonNow<T>(path, { ...headers, [PREVIEW_HEADER]: preview })
    : asOf === '' ? getJsonNow : getJson;
  const [people, claims, rates, settings, pools] = await Promise.all([
    get<Person[]>(`${base(sheetId)}/people`, asUser(user)),
    get<Claim[]>(`${base(sheetId)}/claims`, asUser(user)),
    get<Rate[]>(`${base(sheetId)}/rates`, asUser(user)),
    get<Settings>(`${base(sheetId)}/settings`, asUser(user)),
    get<Pool[]>(`${base(sheetId)}/pools`, asUser(user)),
  ]);
  return sheetFigures({ today: asOf !== '' ? asOf : previewing ? preview : today, people, claims, rates, settings, pools });
}

/** The sheet itself and each of its descendants (its children — the sheets naming it as their
 *  parent — their children, and so on), each with its figures as that sheet itself shows them now
 *  (at its own today, as the store holds it); while the screen shows an as-of date, each sheet of
 *  the tree as it stood at the end of that date, with that date as its today. */
export function useConsolidatedFigures(sheetId: string) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: descendantsKey(sheetId),
    queryFn: async (): Promise<Figures[]> => {
      const [own, sheets] = await Promise.all([
        getJsonNow<Sheet>(base(sheetId), asUser(user)),
        getJsonNow<Sheet[]>(`${base(sheetId)}/descendants`, asUser(user)),
      ]);
      const asOf = currentAsOf();
      if (asOf === '') {
        const preview = currentPreview();
        return Promise.all([own, ...sheets].map((s) => figuresOf(s.id, s.today, user, '', s.id === own.id ? preview : '')));
      }
      // As of a date, one sheet at a time: each read rebuilds the sheet (and those it takes rates
      // from) as of then, so reading sheets of one tree at once would rebuild the same rows together.
      const out: Figures[] = [];
      for (const s of [own, ...sheets]) out.push(await figuresOf(s.id, s.today, user, asOf));
      return out;
    },
    enabled: sheetId !== '' && user !== '',
  });
}
