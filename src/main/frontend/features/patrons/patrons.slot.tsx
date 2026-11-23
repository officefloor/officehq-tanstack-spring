import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { useClaims } from '../claims/claims';
import { usePeople } from '../people/people';
import type { Person } from '../people/people';
import { showHundredths, useCap, useFloor, useRateOn } from '../rates/rates';
import { personDue } from '../rates/rates.slot';
import { useSheetToday } from '../sheet/sheetToday';
import { useLate } from '../terms/terms';
import { patronsKey, usePatrons } from './patrons';
import type { PatronLink } from './patrons';

function PatronsHead() {
  return <th>Patrons</th>;
}

/** The person's patrons, in name order. */
function patronsOf(person: Person, links: PatronLink[], people: Person[]): Person[] {
  const ids = new Set(links.filter((l) => l.personId === person.id).map((l) => l.patronId));
  return people
    .filter((p) => ids.has(p.id))
    .sort((a, b) => (a.name < b.name ? -1 : a.name > b.name ? 1 : 0));
}

/** A person's patrons (names, sorted), their backing — the patrons' due-totals added up, skipping
 *  n/a, 0.00 with no patrons — and the control that names another person on the sheet as a patron. */
function PersonPatrons({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const people = usePeople(sheetId).data ?? [];
  const links = usePatrons(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const rate = useRateOn(sheetId);
  const today = useSheetToday(sheetId, user);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, user);
  const cap = useCap(sheetId);
  const [chosen, setChosen] = useState('');
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();

  const add = useMutation({
    mutationFn: (patronId: number) =>
      postJson<PatronLink>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/patrons`, {
        user,
        patronId,
      }),
    onSuccess: async () => {
      setChosen('');
      await queryClient.invalidateQueries({ queryKey: patronsKey(sheetId) });
    },
    onError: () => setError('That patron could not be added.'),
  });

  const patrons = patronsOf(person, links, people);
  const backing = patrons.reduce(
    (acc, p) => acc + (personDue(p, claims, rate, today, floor, late, cap) ?? 0n),
    0n,
  );
  const others = people.filter((p) => p.id !== person.id);

  return (
    <td>
      <span data-testid="person-patrons">{patrons.map((p) => p.name).join(', ')}</span> backing{' '}
      <span data-testid="person-backing">{showHundredths(backing)}</span>{' '}
      <select
        data-testid="person-patron-select"
        value={chosen}
        onChange={(e) => {
          setError('');
          setChosen(e.target.value);
        }}
      >
        <option value="">Patron…</option>
        {others.map((p) => (
          <option key={p.id} value={String(p.id)}>
            {p.name}
          </option>
        ))}
      </select>
      <button
        type="button"
        data-testid="person-patron-add"
        disabled={add.isPending}
        onClick={() => {
          setError('');
          if (chosen === '') {
            setError('Choose a patron first.');
            return;
          }
          once(() => add.mutateAsync(Number(chosen)));
        }}
      >
        Add patron
      </button>
      {error && (
        <span role="alert" data-testid="person-patron-error">
          {error}
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 70, Component: PatronsHead }),
  PersonRow.fill({ order: 70, Component: PersonPatrons }),
];
