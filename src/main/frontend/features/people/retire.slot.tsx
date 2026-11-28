import { Col } from './columns';
import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import { postJson } from '../../api/http';
import { useRowAction } from '../../query/rowAction';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { peopleKey } from './people';
import type { Person } from './people';

// Retirement: on a person's row whether they are retired and from when, and a date (blank takes the
// sheet's today) with a Retire button. A claim dated after the retirement date is refused. A retired
// person can be unretired (on the sheet's today); each past retirement is kept on the row as one line,
// from-date to the day unretired, and a claim dated strictly within one is refused too.

function RetireHeads() {
  return (
    <>
      <th>Retired</th>
      <th>Retired from</th>
      <th>Past retirements</th>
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
  const unretire = useMutation({
    mutationFn: () =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheet)}/people/${person.id}/unretire`, { by: user }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheet) });
    },
  });
  const runUnretire = useRowAction(`person-${person.id}`, unretire);

  return (
    <>
      <Col k="retired"><td data-testid="person-retired">{person.retired ? 'yes' : 'no'}</td></Col>
      <td data-testid="person-retired-from">{person.retiredFrom ?? ''}</td>
      <td>
        <ul>
          {(person.pastRetirements ?? []).map((r, i) => (
            <li key={i} data-testid="person-retirement-line">
              {r.from} to {r.to}
            </li>
          ))}
        </ul>
      </td>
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
        <button type="button" data-testid="person-retire" disabled={retire.isPending} onClick={() => {
            unretire.reset();
            run(from);
          }}>
          Retire
        </button>
        <button
          type="button"
          data-testid="person-unretire"
          disabled={unretire.isPending}
          onClick={() => {
            retire.reset();
            runUnretire(undefined);
          }}
        >
          Unretire
        </button>
        {retire.isError && <span data-testid="person-error">The person could not be retired (check the date).</span>}
        {unretire.isError && <span data-testid="person-error">The person is not retired, so cannot be unretired.</span>}
      </td>
    </>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 40, Component: RetireHeads }),
  PersonColumns.fill({ order: 40, Component: PersonRetire }),
];
