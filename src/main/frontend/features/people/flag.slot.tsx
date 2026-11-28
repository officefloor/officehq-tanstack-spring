import { useState } from 'react';
import type { ChangeEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import { postJson } from '../../api/http';
import { useRowAction } from '../../query/rowAction';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { peopleKey } from './people';
import type { Person } from './people';

// Flags: on a person's row the reason of a steward's flag while it is in force (the sheet's today on or
// before its until-date; empty otherwise), and a form that flags the person with a reason until a date
// (blank takes the sheet's today). Only a steward may flag; while the flag is in force only a steward may
// open a claim of the person.

function FlagHead() {
  return <th>Flag</th>;
}

type Form = { reason: string; until: string };
const EMPTY: Form = { reason: '', until: '' };

function PersonFlag({ person }: { person: Person }) {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const [form, setForm] = useState<Form>(EMPTY);
  const flag = useMutation({
    mutationFn: (f: Form) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheet)}/people/${person.id}/flag`, {
        reason: f.reason.trim(),
        until: f.until.trim(),
        by: user,
      }),
    onSuccess: async () => {
      setForm(EMPTY);
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheet) });
    },
  });
  const run = useRowAction(`person-${person.id}`, flag);
  const change = (field: keyof Form) => (e: ChangeEvent<HTMLInputElement>) => {
    setForm((f) => ({ ...f, [field]: e.target.value }));
    flag.reset();
  };

  return (
    <td>
      <span data-testid="person-flag-shown">{person.flagShown ?? ''}</span>
      <input data-testid="person-flag-reason" placeholder="reason" value={form.reason} onChange={change('reason')} />
      <input data-testid="person-flag-until" placeholder="until yyyy-mm-dd" value={form.until} onChange={change('until')} />
      <button type="button" data-testid="person-flag" disabled={flag.isPending} onClick={() => run(form)}>
        Flag
      </button>
      {flag.isError && (
        <span data-testid="person-error">The flag could not be set (a steward only, with a reason).</span>
      )}
    </td>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 36, Component: FlagHead }),
  PersonColumns.fill({ order: 36, Component: PersonFlag }),
];
