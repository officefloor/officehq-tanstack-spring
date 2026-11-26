import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { peopleKey } from './usePeople';
import { useRowAction } from './useRowAction';
import type { Person } from './usePeople';

/**
 * A person's flag: its reason while the sheet's today is on or before its until-date (nothing
 * after), and the entries and button a steward flags them with. While flagged, only a steward may
 * open a claim of theirs. Anyone else, or a blank reason, is refused with the person's error, which
 * goes as soon as an entry is changed or the next action on the row is taken.
 */
function PersonFlag({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const [reason, setReason] = useState('');
  const [until, setUntil] = useState('');
  const queryClient = useQueryClient();
  const [flag, submit] = useSubmitOnce({
    mutationFn: (body: { reason: string; until: string | null; user: string }) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/flag`, body),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
      setReason('');
      setUntil('');
    },
  });
  const taken = useRowAction(person.id, flag.reset);
  const field = (set: (v: string) => void) => (e: React.ChangeEvent<HTMLInputElement>) => {
    set(e.target.value);
    flag.reset();
  };

  return (
    <td>
      <span data-testid="person-flag-shown">{person.flagShown ?? ''}</span>{' '}
      <input data-testid="person-flag-reason" aria-label="Flag reason" value={reason} onChange={field(setReason)} />{' '}
      <input type="date" data-testid="person-flag-until" aria-label="Flag until" value={until} onChange={field(setUntil)} />{' '}
      <button
        type="button"
        data-testid="person-flag"
        disabled={flag.isPending}
        onClick={() => {
          taken();
          submit({ reason, until: until.trim() || null, user });
        }}
      >
        Flag
      </button>
      {flag.isError && <span role="alert" data-testid="person-error"> The person could not be flagged.</span>}
    </td>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 42, Component: () => <th>Flag</th> }),
  PersonCells.fill({ order: 42, Component: PersonFlag }),
];
