import { PersonRow } from '../../slots/defs/personRow';
import { isActive, useClaims } from '../claims/claims';
import { useSheetToday } from '../session/session';
import { usePeople } from './people';
import { Fig } from '../locale/Fig';

/** Whether the person is active: they have an OPEN or PENDING claim that counts, dated within the 30 days up
 *  to and including the sheet's today. */
function PersonActive({ sheet, personId }: { sheet: string; personId: number }) {
  const claims = useClaims(sheet);
  const people = usePeople(sheet);
  const today = useSheetToday();
  const loaded = claims.data && people.data && today;
  return (
    <td>
      Active{' '}
      <span data-testid="person-active"><Fig>
        {loaded ? (isActive(personId, claims.data!, people.data, today) ? 'yes' : 'no') : ''}
      </Fig></span>
    </td>
  );
}

export const contribution = PersonRow.fill({ order: 12, Component: PersonActive });
