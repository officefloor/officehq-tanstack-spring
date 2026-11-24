import { useQuery } from '@tanstack/react-query';
import { asUser, getJson } from '../../api/http';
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

/** Each of the sheet's descendants (its children — the sheets naming it as their parent — their
 *  children, and so on), with its figures as that sheet itself shows them (at its own today). */
export function useDescendantFigures(sheetId: string) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: descendantsKey(sheetId),
    queryFn: async (): Promise<Figures[]> => {
      const sheets = await getJson<Sheet[]>(`${base(sheetId)}/descendants`, asUser(user));
      return Promise.all(sheets.map(async (s) => {
        const [people, claims, rates, settings] = await Promise.all([
          getJson<Person[]>(`${base(s.id)}/people`, asUser(user)),
          getJson<Claim[]>(`${base(s.id)}/claims`, asUser(user)),
          getJson<Rate[]>(`${base(s.id)}/rates`, asUser(user)),
          getJson<Settings>(`${base(s.id)}/settings`, asUser(user)),
        ]);
        return sheetFigures({ today: s.today, people, claims, rates, settings });
      }));
    },
    enabled: sheetId !== '' && user !== '',
  });
}
