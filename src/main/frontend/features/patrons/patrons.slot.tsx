import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { useClaims } from '../claims/claims';
import { nameWithGrade, usePeople } from '../people/people';
import type { Person } from '../people/people';
import type { Claim } from '../claims/claims';
import { hundredths, roundHalfEven, showHundredths } from '../rates/rates';
import { useSheetToday } from '../sheet/sheetToday';
import { patronsKey, usePatrons } from './patrons';
import type { PatronLink } from './patrons';
import { useShowsColumn } from '../columns/columns';

function PatronsHead() {
  return <th>Patrons</th>;
}

/** The person's patrons with their shares, in name order. */
function patronsOf(person: Person, links: PatronLink[], people: Person[]): { patron: Person; share: string }[] {
  const shares = new Map(links.filter((l) => l.personId === person.id).map((l) => [l.patronId, l.share]));
  return people
    .filter((p) => shares.has(p.id))
    .sort((a, b) => (a.name < b.name ? -1 : a.name > b.name ? 1 : 0))
    .map((p) => ({ patron: p, share: shares.get(p.id) as string }));
}

/** The first day (yyyy-mm-dd) of the 90 days up to and including {@code today}. */
function windowStart(today: string): string {
  const d = new Date(`${today}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() - 89);
  return d.toISOString().slice(0, 10);
}

/** A patron's settled figure: their SETTLED claims dated within the 90 days up to and including the
 *  sheet's today, each at its frozen figure, added up; 0.00 with none. */
function settledFigure(patron: Person, claims: Claim[], today: string): bigint {
  if (!today) return 0n;
  const from = windowStart(today);
  return claims
    .filter((c) => c.personId === patron.id && c.status === 'SETTLED' && c.settledDue !== null
      && c.date >= from && c.date <= today)
    .reduce((acc, c) => acc + hundredths(c.settledDue as string), 0n);
}

/** A person's patrons (each as <name> <share>, sorted by name), their backing — the sum over the
 *  patrons of the patron's settled figure (see settledFigure) times their share divided by 100,
 *  rounded half to even; 0.00 with no patrons — and the control that names another person on the sheet as a patron. */
function PersonPatrons({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const shows = useShowsColumn(sheetId, user);
  const people = usePeople(sheetId).data ?? [];
  const links = usePatrons(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const today = useSheetToday(sheetId, user);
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
  const backing = roundHalfEven(
    patrons.reduce((acc, p) => acc + settledFigure(p.patron, claims, today) * hundredths(p.share), 0n),
  );
  const others = people.filter((p) => p.id !== person.id);

  return (
    <td>
      {shows('patrons') && (
        <>
        <span data-testid="person-patrons">{patrons.map((p) => `${nameWithGrade(p.patron)} ${p.share}`).join(', ')}</span>{' '}
        </>
      )}
      {shows('backing') && (
        <>
        backing <span data-testid="person-backing">{showHundredths(backing)}</span>{' '}
        </>
      )}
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
