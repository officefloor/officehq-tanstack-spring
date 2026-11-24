import { useQuery } from '@tanstack/react-query';
import { asUser, getJsonNow } from '../../api/http';
import { useCurrentUser } from '../session/session';
import { sheetKey } from '../sheet/sheet';
import type { Sheet } from '../sheet/sheet';
import type { Person } from '../people/people';
import type { Claim } from '../claims/claims';
import type { Rate } from '../rates/rates';
import type { Settings } from '../settings/settings';
import { sheetFigures } from '../claims/totals';

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;

/** Under the sheet's key, so loading the sheet re-reads its descendants' figures. */
export const descendantsKey = (sheetId: string) => [...sheetKey(sheetId), 'descendants'] as const;

export type Figures = { peopleCount: number; dueCents: bigint; overdueCents: bigint };

/** The figures of one sheet as that sheet itself shows them now (at its own today). */
async function figuresOf(sheetId: string, today: string, user: string): Promise<Figures> {
  const [people, claims, rates, settings] = await Promise.all([
    getJsonNow<Person[]>(`${base(sheetId)}/people`, asUser(user)),
    getJsonNow<Claim[]>(`${base(sheetId)}/claims`, asUser(user)),
    getJsonNow<Rate[]>(`${base(sheetId)}/rates`, asUser(user)),
    getJsonNow<Settings>(`${base(sheetId)}/settings`, asUser(user)),
  ]);
  return sheetFigures({ today, people, claims, rates, settings });
}

/** The sheet itself and each of its descendants (its children — the sheets naming it as their
 *  parent — their children, and so on), each with its figures as that sheet itself shows them now
 *  (at its own today, as the store holds it, whatever as-of date the screen shows). */
export function useConsolidatedFigures(sheetId: string) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: descendantsKey(sheetId),
    queryFn: async (): Promise<Figures[]> => {
      const [own, sheets] = await Promise.all([
        getJsonNow<Sheet>(base(sheetId), asUser(user)),
        getJsonNow<Sheet[]>(`${base(sheetId)}/descendants`, asUser(user)),
      ]);
      return Promise.all([own, ...sheets].map((s) => figuresOf(s.id, s.today, user)));
    },
    enabled: sheetId !== '' && user !== '',
  });
}
