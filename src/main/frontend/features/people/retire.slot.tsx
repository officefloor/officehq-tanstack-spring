import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import { postJson } from '../../api/http';
import { useRowAction } from '../../query/rowAction';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { peopleKey } from './people';
import type { Person } from './people';

// Retirement: on a person's row whether they are retired and from when, and a date (blank takes the
// sheet's today) with a Retire button. A claim dated after the retirement date is refused.

function RetireHeads() {
  return (
    <>
      <th>Retired</th>
      <th>Retired from</th>
      <th />
    </>
  );
}

function PersonRetire({ person }: { person: Person }) {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const [from, setFrom] = useState('');
  const retire = useMutation({
    mutationFn: (date: string) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheet)}/people/${person.id}/retire`, {
        from: date.trim(),
        by: user,
      }),
    onSuccess: async () => {
      setFrom('');
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheet) });
    },
  });
  const run = useRowAction(`person-${person.id}`, retire);

  return (
    <>
      <td data-testid="person-retired">{person.retired ? 'yes' : 'no'}</td>
      <td data-testid="person-retired-from">{person.retiredFrom ?? ''}</td>
      <td>
        <input
          data-testid="person-retire-date"
          placeholder="yyyy-mm-dd"
          value={from}
          onChange={(e) => {
            setFrom(e.target.value);
            retire.reset();
          }}
        />
        <button type="button" data-testid="person-retire" disabled={retire.isPending} onClick={() => run(from)}>
          Retire
        </button>
        {retire.isError && <span data-testid="person-error">The person could not be retired (check the date).</span>}
      </td>
    </>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 40, Component: RetireHeads }),
  PersonColumns.fill({ order: 40, Component: PersonRetire }),
];
