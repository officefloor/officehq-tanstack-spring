import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { dueTotalOf } from '../claims/dueTotal';
import { useClaims } from '../claims/useClaims';
import type { Person } from '../people/usePeople';
import { usePeople } from '../people/usePeople';
import { showHundredths, useRates } from '../rates/useRates';
import { useFloor, useLate } from '../settings/useSettings';
import { useSheetToday } from '../sheet/useSheet';
import { patronsKey, usePatrons } from './usePatrons';

/**
 * A person's patrons (names, sorted, comma and space separated) and their backing: the patrons'
 * due-totals added up, skipping those that are n/a (0.00 with no patrons). A patron is named one
 * at a time; naming the person themselves or someone already their patron is refused, and shows
 * the row's patron error until the choice is changed or a patron is added again.
 */
function PersonPatrons({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const people = usePeople(sheetId).data ?? [];
  const patronIds = (usePatrons(sheetId).data ?? []).filter((p) => p.personId === person.id).map((p) => p.patronId);
  const patrons = people.filter((p) => patronIds.includes(p.id));
  const names = patrons.map((p) => p.name).sort((a, b) => (a < b ? -1 : a > b ? 1 : 0));

  const claims = useClaims(sheetId).data ?? [];
  const rates = useRates(sheetId).data;
  const today = useSheetToday(sheetId);
  const floor = useFloor(sheetId);
  const charges = useLate(sheetId, today);
  const backing = patrons.reduce((sum, p) => sum + (dueTotalOf(p, claims, rates, today, floor, charges) ?? 0n), 0n);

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
