import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { peopleKey, peoplePath } from '../people/people';
import type { Person } from '../people/people';
import { dueKey } from '../due/due';
import { claimsRootKey } from '../claims/claims';
import { poolsKey } from '../pools/pools';
import { usePersonError } from '../people/personError';
import { useColumnShown } from '../columns/columns';

/**
 * A person's retirement: retired yes/no and the date retired from, one line per past retirement
 * (from to the day unretired), the control that retires them from a date (blank: the sheet's
 * today), and the one that unretires them on the sheet's today.
 */
function RetireCell({ user, sheet, person }: { user: string; sheet: string; person: Person }) {
  const queryClient = useQueryClient();
  const showretired = useColumnShown(user, sheet, 'retired');
  const [date, setDate] = useState('');
  const [error, setError] = usePersonError(sheet, person.id);
  const once = useSubmitOnce();

  const retire = useMutation({
    onSettled: once.release,
    mutationFn: (from: string | null) =>
      postJson<Person>(`${peoplePath(sheet)}/${person.id}/retire`, { user, from }),
    onSuccess: async () => {
      setDate('');
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
        // a retired member's share is spread over the others, so the pools' cuts change
        queryClient.invalidateQueries({ queryKey: poolsKey(sheet) }),
      ]);
    },
    onError: () => setError('This person could not be retired.'),
  });

  const unretire = useMutation({
    onSettled: once.release,
    mutationFn: () => postJson<Person>(`${peoplePath(sheet)}/${person.id}/unretire`, { user }),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: poolsKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) }),
      ]);
    },
    onError: () => setError('This person could not be unretired.'),
  });

  const pressUnretire = () => {
    setError('');
    if (!once.take()) return;
    unretire.mutate();
  };

  const press = () => {
    setError('');
    const d = date.trim();
    if (d !== '' && !/^\d{4}-\d{2}-\d{2}$/.test(d)) {
      setError('Type a date as YYYY-MM-DD, or leave it blank for today.');
      return;
    }
    if (!once.take()) return;
    retire.mutate(d === '' ? null : d);
  };

  return (
    <td>
      {showretired && <span data-testid="person-retired">{person.retiredFrom != null ? 'yes' : 'no'}</span>}{' '}
      <span data-testid="person-retired-from">{person.retiredFrom ?? ''}</span>{' '}
      {person.pastRetirements.length > 0 && (
        <ul>
          {person.pastRetirements.map((r, i) => (
            <li key={i} data-testid="person-retirement-line">
              {r.from} to {r.to}
            </li>
          ))}
        </ul>
      )}
      <input
        data-testid="person-retire-date"
        placeholder="YYYY-MM-DD"
        value={date}
        onChange={(e) => {
          setDate(e.target.value);
          setError('');
        }}
      />{' '}
      <button type="button" data-testid="person-retire" disabled={retire.isPending} onClick={press}>
        Retire
      </button>{' '}
      <button type="button" data-testid="person-unretire" disabled={unretire.isPending} onClick={pressUnretire}>
        Unretire
      </button>
      {error && (
        <p role="alert" data-testid="person-error">
          {error}
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 30, Component: () => <th>Retired</th> }),
  PersonCells.fill({ order: 30, Component: RetireCell }),
];
