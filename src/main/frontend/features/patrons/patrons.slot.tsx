import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import type { Claim } from '../claims/useClaims';
import { useClaims } from '../claims/useClaims';
import type { Person } from '../people/usePeople';
import { usePeople } from '../people/usePeople';
import { hundredths, showHundredths } from '../rates/useRates';
import { useSheetToday } from '../sheet/useSheet';
import { patronsKey, usePatrons } from './usePatrons';

/**
 * A person's patrons (names, sorted, comma and space separated) and their backing: the patrons'
 * settled figures added up over their SETTLED claims dated within the 90 days up to and including
 * the sheet's today, each at its frozen figure (0.00 with none). A patron is named one
 * at a time; naming the person themselves or someone already their patron is refused, and shows
 * the row's patron error until the choice is changed or a patron is added again.
 */
/** A yyyy-mm-dd date moved on a number of days. */
function addDays(date: string, days: number): string {
  return new Date(Date.parse(`${date}T00:00:00Z`) + days * 86_400_000).toISOString().slice(0, 10);
}

/** The frozen figures (hundredths) of the patrons' SETTLED claims dated in the 90 days up to today. */
function backingOf(patronIds: number[], claims: Claim[], today: string | undefined): bigint {
  if (today === undefined) return 0n;
  const from = addDays(today, -89);
  return claims
    .filter((c) => patronIds.includes(c.personId) && c.status === 'SETTLED' && c.date >= from && c.date <= today)
    .reduce((sum, c) => sum + (c.settledDue === null ? 0n : hundredths(c.settledDue)), 0n);
}

function PersonPatrons({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const people = usePeople(sheetId).data ?? [];
  const patronIds = (usePatrons(sheetId).data ?? []).filter((p) => p.personId === person.id).map((p) => p.patronId);
  const patrons = people.filter((p) => patronIds.includes(p.id));
  const names = patrons.map((p) => p.name).sort((a, b) => (a < b ? -1 : a > b ? 1 : 0));

  const claims = useClaims(sheetId).data ?? [];
  const today = useSheetToday(sheetId);
  const backing = backingOf(patronIds, claims, today);

  const queryClient = useQueryClient();
  const [chosen, setChosen] = useState('');
  const [add, submit] = useSubmitOnce({
    mutationFn: (body: { patronId: number; user: string }) =>
      postJson(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/patrons`, body),
    onSuccess: () => {
      setChosen('');
      return queryClient.invalidateQueries({ queryKey: patronsKey(sheetId) });
    },
  });

  return (
    <>
      <td data-testid="person-patrons">{names.join(', ')}</td>
      <td data-testid="person-backing">{showHundredths(backing)}</td>
      <td>
        <select
          data-testid="person-patron-select"
          value={chosen}
          onChange={(e) => {
            add.reset();
            setChosen(e.target.value);
          }}
        >
          <option value="">Choose a patron</option>
          {people.map((p) => (
            <option key={p.id} value={String(p.id)}>
              {p.name}
            </option>
          ))}
        </select>
        <button
          type="button"
          data-testid="person-patron-add"
          disabled={add.isPending}
          onClick={() => submit({ patronId: Number(chosen), user })}
        >
          Add patron
        </button>
        {add.isError && <span role="alert" data-testid="person-patron-error"> The patron could not be added.</span>}
      </td>
    </>
  );
}

export const contributions = [
  PersonColumns.fill({
    order: 50,
    Component: () => (
      <>
        <th>Patrons</th>
        <th>Backing</th>
        <th />
      </>
    ),
  }),
  PersonCells.fill({ order: 50, Component: PersonPatrons }),
];
