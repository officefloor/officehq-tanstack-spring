import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { peopleKey } from '../people/people';
import type { Person } from '../people/people';
import { useRowError } from '../people/rowError';

function FlagHead() {
  return <th>Flag</th>;
}

const DATE = /^\d{4}-\d{2}-\d{2}$/;

/** The person's flag while it is in force (on or before its until date), and the control by which
 *  a steward flags them with a reason until a date (the sheet's today when left blank). While the
 *  flag is in force only a steward may open the person's claims. */
function PersonFlag({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const [reason, setReason] = useState('');
  const [until, setUntil] = useState('');
  const { error, setError, act } = useRowError(person.id);
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const flag = useMutation({
    mutationFn: (f: { reason: string; until: string }) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/flag`, {
        user,
        reason: f.reason,
        until: f.until === '' ? null : f.until,
      }),
    onSuccess: async () => {
      setReason('');
      setUntil('');
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
    onError: () => setError('That person could not be flagged: only a steward may flag, with a reason.'),
  });
  return (
    <td>
      <span data-testid="person-flag-shown">{person.flag ?? ''}</span>{' '}
      <input
        aria-label="Flag reason"
        data-testid="person-flag-reason"
        value={reason}
        onChange={(e) => {
          setReason(e.target.value);
          setError('');
        }}
      />{' '}
      until{' '}
      <input
        type="date"
        data-testid="person-flag-until"
        value={until}
        onChange={(e) => {
          setUntil(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-flag"
        disabled={flag.isPending}
        onClick={() => {
          act();
          const r = reason.trim();
          const u = until.trim();
          if (r === '') {
            setError('Enter a reason.');
            return;
          }
          if (u !== '' && !DATE.test(u)) {
            setError('Enter a date (yyyy-mm-dd).');
            return;
          }
          once(() => flag.mutateAsync({ reason: r, until: u }));
        }}
      >
        Flag
      </button>
      {error && (
        <span role="alert" data-testid="person-error">
          {error}
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 57, Component: FlagHead }),
  PersonRow.fill({ order: 57, Component: PersonFlag }),
];
