import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { peopleKey, peoplePath } from '../people/people';
import type { Person } from '../people/people';
import { usePersonError } from '../people/personError';

const DATE = /^\d{4}-\d{2}-\d{2}$/;

/**
 * A person's flag: its reason while in force (the sheet's today on or before its until-date; blank
 * otherwise), and the control a steward flags the person with, a reason until a date (blank: the
 * sheet's today). While in force only a steward may open a claim of the person.
 */
function FlagCell({ user, sheet, person }: { user: string; sheet: string; person: Person }) {
  const queryClient = useQueryClient();
  const [reason, setReason] = useState('');
  const [until, setUntil] = useState('');
  const [error, setError] = usePersonError(sheet, person.id);
  const once = useSubmitOnce();

  const flag = useMutation({
    onSettled: once.release,
    mutationFn: (body: { reason: string; until: string | null }) =>
      postJson<Person>(`${peoplePath(sheet)}/${person.id}/flag`, { user, ...body }),
    onSuccess: async () => {
      setReason('');
      setUntil('');
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheet) });
    },
    onError: () => setError('This person could not be flagged (only a steward may, with a reason).'),
  });

  const field = (set: (v: string) => void) => (e: { target: { value: string } }) => {
    set(e.target.value);
    setError('');
  };

  const press = () => {
    setError('');
    const r = reason.trim();
    const u = until.trim();
    if (r === '') {
      setError('A flag needs a reason.');
      return;
    }
    if (u !== '' && !DATE.test(u)) {
      setError('Type the until-date as YYYY-MM-DD, or leave it blank for today.');
      return;
    }
    if (!once.take()) return;
    flag.mutate({ reason: r, until: u === '' ? null : u });
  };

  return (
    <td>
      <span data-testid="person-flag-shown">{person.flag ?? ''}</span>{' '}
      <input data-testid="person-flag-reason" placeholder="reason" value={reason} onChange={field(setReason)} />{' '}
      <input data-testid="person-flag-until" placeholder="YYYY-MM-DD" value={until} onChange={field(setUntil)} />{' '}
      <button type="button" data-testid="person-flag" disabled={flag.isPending} onClick={press}>
        Flag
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
  PersonColumns.fill({ order: 36, Component: () => <th>Flag</th> }),
  PersonCells.fill({ order: 36, Component: FlagCell }),
];
