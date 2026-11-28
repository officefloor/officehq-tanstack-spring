import { Col } from './columns';
import { useState } from 'react';
import type { ChangeEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import { postJson } from '../../api/http';
import { useRowAction } from '../../query/rowAction';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { peopleKey } from './people';
import type { Person } from './people';

// Holds: on a person's row whether they have any hold, each hold (from-date to to-date), and a form
// that adds a hold from a date (blank takes the sheet's today) to an optional to-date. Only their
// OPEN (and PENDING) claims dated within a hold, and not bound by a statement, count in no live
// total. A hold ends on its to-date; there is no separate release.

function HoldHead() {
  return (
    <>
      <th>Hold</th>
      <th />
    </>
  );
}

type Form = { from: string; to: string };
const EMPTY: Form = { from: '', to: '' };

function PersonHold({ person }: { person: Person }) {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const [form, setForm] = useState<Form>(EMPTY);
  const hold = useMutation({
    mutationFn: (f: Form) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheet)}/people/${person.id}/hold`, {
        from: f.from.trim(),
        to: f.to.trim(),
        by: user,
      }),
    onSuccess: async () => {
      setForm(EMPTY);
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheet) });
    },
  });
  const run = useRowAction(`person-${person.id}`, hold);
  const change = (field: keyof Form) => (e: ChangeEvent<HTMLInputElement>) => {
    setForm((f) => ({ ...f, [field]: e.target.value }));
    hold.reset();
  };

  return (
    <>
      <Col k="hold"><td data-testid="person-hold">{person.held ? 'yes' : 'no'}</td></Col>
      <td>
        <ul>
          {(person.holds ?? []).map((h, i) => (
            <li key={i} data-testid="person-hold-line">
              {h.from ?? '…'} – {h.to ?? '…'}
            </li>
          ))}
        </ul>
        <input data-testid="person-hold-from" placeholder="from yyyy-mm-dd" value={form.from} onChange={change('from')} />
        <input data-testid="person-hold-to" placeholder="to yyyy-mm-dd" value={form.to} onChange={change('to')} />
        <button type="button" data-testid="person-hold-toggle" disabled={hold.isPending} onClick={() => run(form)}>
          Hold
        </button>
        {hold.isError && (
          <span data-testid="person-error">The hold could not be added (check the dates).</span>
        )}
      </td>
    </>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 35, Component: HoldHead }),
  PersonColumns.fill({ order: 35, Component: PersonHold }),
];
