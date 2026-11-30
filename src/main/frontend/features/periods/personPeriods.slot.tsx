import { PersonRow } from '../../slots/defs/personRow';
import { useSettings } from '../access/access';
import { useClaims } from '../claims/claims';
import { usePeople } from '../people/people';
import { useRates } from '../rates/rates';
import { useSheetToday } from '../session/session';
import { carriedDue, closedPersonCarried, closedPersonDue, fixed, periodDue, useOpenings, usePeriods } from './periods';
import { Fig } from '../locale/Fig';

/** A person's due-total for each period on the sheet (fixed at the close while the period is closed, live otherwise),
 *  with the figure carried into it from earlier periods (likewise fixed at the close). */
function PersonPeriods({ sheet, personId }: { sheet: string; personId: number }) {
  const periods = usePeriods(sheet);
  const claims = useClaims(sheet);
  const people = usePeople(sheet);
  const rates = useRates(sheet);
  const settings = useSettings(sheet);
  const openings = useOpenings(sheet);
  const today = useSheetToday();
  const loaded = claims.data && people.data && rates.data && settings.data && today;
  const carriedLoaded = loaded && openings.data;
  return (
    <td>
      {(periods.data ?? []).map((p) => (
        <span key={p.id}>
          {p.name}{' '}
          <span data-testid={`person-period-${p.name}-due-total`}><Fig>
            {fixed(p)
              ? closedPersonDue(p, personId)
              : loaded
                ? periodDue(p, claims.data!, people.data!, rates.data, settings.data!.floor,
                  { terms: settings.data!.terms, today, pct: settings.data!.latePct, policy: settings.data!.policyDate },
                  personId)
                : ''}
          </Fig></span>{' '}
          carried{' '}
          <span data-testid={`person-period-${p.name}-carried`}><Fig>
            {fixed(p)
              ? closedPersonCarried(p, personId)
              : carriedLoaded
              ? carriedDue(p, periods.data!, claims.data!, people.data!, rates.data, settings.data!.floor,
                { terms: settings.data!.terms, today, pct: settings.data!.latePct, policy: settings.data!.policyDate },
                personId, openings.data)
              : ''}
          </Fig></span>{' '}
        </span>
      ))}
    </td>
  );
}

export const contribution = PersonRow.fill({ order: 15, Component: PersonPeriods });
