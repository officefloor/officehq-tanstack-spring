import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { nameWithGrade, usePeople } from '../people/people';
import type { Person } from '../people/people';
import { useDues } from '../due/due';
import { patronPath, patronsKey, sumShared, usePatrons } from './patrons';
import { useColumnShown } from '../columns/columns';

/**
 * A person's patrons (each as "<name> (<grade today>) <share>", sorted by name) and backing (over the patrons, each
 * patron's settled figure over their SETTLED claims dated within the 90 days up to and including the
 * sheet's today, times their share divided by 100, rounded half to even; 0.00 with none), and the
 * control that names one more patron.
 */
function PatronCells({ user, sheet, person }: { user: string; sheet: string; person: Person }) {
  const queryClient = useQueryClient();
  const showpatrons = useColumnShown(user, sheet, 'patrons');
  const showbacking = useColumnShown(user, sheet, 'backing');
  const people = usePeople(sheet);
  const patrons = usePatrons(sheet);
  const dues = useDues(sheet);
  const [choice, setChoice] = useState('');
  const [error, setError] = useState('');
  const once = useSubmitOnce();

  const shares = patrons.data?.[person.id] ?? [];
  const byId = new Map((people.data ?? []).map((p) => [p.id, p]));
  const names = shares
    .map((s) => ({ person: byId.get(s.patronId), share: s.share }))
    .filter((n): n is { person: Person; share: string } => n.person !== undefined)
    .sort((a, b) => (a.person.name < b.person.name ? -1 : a.person.name > b.person.name ? 1 : 0))
    .map((n) => `${nameWithGrade(n.person.name, n.person.grade)} ${n.share}`);
  const backing =
    patrons.data && dues.data
      ? sumShared(shares.map((s) => ({ figure: dues.data.settledRecent?.[s.patronId] ?? '0.00', share: s.share })))
      : '';
  const others = (people.data ?? []).filter((p) => p.id !== person.id);

  const add = useMutation({
    onSettled: once.release,
    mutationFn: (patronId: number) => postJson<unknown>(patronPath(sheet, person.id), { user, patronId }),
    onSuccess: async () => {
      setChoice('');
      await queryClient.invalidateQueries({ queryKey: patronsKey(sheet) });
    },
    onError: () => setError('This patron could not be added.'),
  });

  const press = () => {
    setError('');
    if (choice === '') {
      setError('Choose a person to add as a patron.');
      return;
    }
    if (!once.take()) return;
    add.mutate(Number(choice));
  };

  return (
    <>
      <td>
        {showpatrons && <span data-testid="person-patrons">{patrons.data && people.data ? names.join(', ') : ''}</span>}{' '}
        <select
          data-testid="person-patron-select"
          value={choice}
          onChange={(e) => {
            setChoice(e.target.value);
            setError('');
          }}
        >
          <option value="">Patron…</option>
          {others.map((p) => (
            <option key={p.id} value={String(p.id)}>
              {p.name}
            </option>
          ))}
        </select>{' '}
        <button type="button" data-testid="person-patron-add" disabled={add.isPending} onClick={press}>
          Add patron
        </button>
        {error && (
          <p role="alert" data-testid="person-patron-error">
            {error}
          </p>
        )}
      </td>
      {showbacking && <td data-testid="person-backing">{backing}</td>}
    </>
  );
}

export const contributions = [
  PersonColumns.fill({
    order: 40,
    Component: () => (
      <>
        <th>Patrons</th>
        <th>Backing</th>
      </>
    ),
  }),
  PersonCells.fill({ order: 40, Component: PatronCells }),
];
