import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { useSettings } from '../access/useAccess';
import { useClaims } from '../claims/useClaims';
import { addDays, claimDue, sumSkippingNa, useLate, useRates } from '../rates/useRates';
import { useSheetToday } from '../sheet/useSheet';
import { gradeOn, peopleKey, usePeople, type PersonView } from './usePeople';

function PatronsHead() {
  return (
    <>
      <th>Patrons</th>
      <th>Backing</th>
    </>
  );
}

// The person's patrons (names, sorted), a picker that names one more, and their backing: the
// patrons' settled figures over their SETTLED claims dated within the 90 days up to and including
// the sheet's today, added up (0.00 with none). The server refuses the person
// themselves and a patron they already have.
function PersonPatrons({ sheetId, user, person }: { sheetId: string; user: string; person: PersonView }) {
  const people = usePeople(sheetId);
  const claims = useClaims(sheetId);
  const rates = useRates(sheetId);
  const today = useSheetToday(sheetId);
  const floor = useSettings(sheetId).data?.floor;
  const late = useLate(sheetId);
  const [patronId, setPatronId] = useState('');
  const queryClient = useQueryClient();

  const add = useSingleFlightMutation({
    mutationFn: (id: number | null) =>
      id === null
        ? Promise.reject(new Error('no patron chosen'))
        : postJson<PersonView>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/patrons`, {
        patronId: id,
        user,
      }),
    onSuccess: async () => {
      setPatronId('');
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
  });

  const everyone = people.data ?? [];
  const patrons = person.patronIds
    .map((id) => everyone.find((p) => p.id === id))
    .filter((p): p is PersonView => p !== undefined);
  const names = patrons.map((p) => p.name).sort((a, b) => (a < b ? -1 : a > b ? 1 : 0));
  // Only the patrons' SETTLED claims dated within the 90 days up to and including the sheet's today
  // count, each at its frozen figure.
  const windowStart = today ? addDays(today, -89) : '';
  const backing = sumSkippingNa(
    patrons.flatMap((p) =>
      (claims.data ?? [])
        .filter((c) => c.personId === p.id && c.status === 'SETTLED' && !!today && c.date >= windowStart && c.date <= today)
        .map((c) => claimDue(c, rates.data, gradeOn(p, c.date), floor, late)),
    ),
  );

  return (
    <>
      <td>
        <span data-testid="person-patrons">{names.join(', ')}</span>{' '}
        <select
          data-testid="person-patron-select"
          aria-label="Patron"
          value={patronId}
          onChange={(e) => {
            setPatronId(e.target.value);
            add.reset();
          }}
        >
          <option value="">Choose a patron</option>
          {everyone.map((p) => (
            <option key={p.id} value={String(p.id)}>
              {p.name}
            </option>
          ))}
        </select>{' '}
        <button
          type="button"
          data-testid="person-patron-add"
          disabled={add.isPending}
          onClick={() => {
            add.reset();
            add.mutate(patronId === '' ? null : Number(patronId));
          }}
        >
          Add patron
        </button>
        {add.isError && (
          <p role="alert" data-testid="person-patron-error">
            The patron could not be added.
          </p>
        )}
      </td>
      <td data-testid="person-backing">{backing}</td>
    </>
  );
}

export const contributions = [
  PersonHead.fill({ order: 50, Component: PatronsHead }),
  PersonCells.fill({ order: 50, Component: PersonPatrons }),
];
