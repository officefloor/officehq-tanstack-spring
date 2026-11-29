import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { usePersonRowAction } from './rowAction';
import { liveKey } from '../../api/liveReads';
import { peopleKey, usePeople, type Person } from './people';

function FlagHead() {
  return <th>Flag</th>;
}

// The person's flag while it is in force (the sheet's today on or before its until-date), and the form a steward
// flags them with: a reason and an until date. While it is in force only a steward may open their claims; after the
// date it shows nothing and does nothing. Anyone else, or a blank reason, is refused.
function PersonFlag({ sheet, personId }: { sheet: string; personId: number }) {
  const qc = useQueryClient();
  const people = usePeople(sheet);
  const person = people.data?.find((p) => p.id === personId);
  const [reason, setReason] = useState('');
  const [until, setUntil] = useState('');
  const once = useSubmitOnce();
  const flag = useMutation({
    mutationFn: (body: { reason: string; until: string }) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheet)}/people/${personId}/flag`, body),
    onSuccess: async () => {
      setReason('');
      setUntil('');
      await qc.invalidateQueries({ queryKey: liveKey(peopleKey(sheet), true) });
      await qc.invalidateQueries({ queryKey: peopleKey(sheet), exact: true });
    },
  });
  const rowActionTaken = usePersonRowAction(sheet, personId, flag.reset);

  return (
    <td>
      <span data-testid="person-flag-shown">{person?.flag ?? ''}</span>{' '}
      <input
        data-testid="person-flag-reason"
        placeholder="reason"
        value={reason}
        onChange={(e) => {
          setReason(e.target.value);
          flag.reset();
        }}
      />
      <input
        data-testid="person-flag-until"
        placeholder="until YYYY-MM-DD"
        value={until}
        onChange={(e) => {
          setUntil(e.target.value);
          flag.reset();
        }}
      />
      <button
        type="button"
        data-testid="person-flag"
        disabled={flag.isPending}
        onClick={() =>
          once(() => {
            flag.reset();
            rowActionTaken();
            return flag.mutateAsync({ reason: reason.trim(), until: until.trim() });
          })
        }
      >
        Flag
      </button>
      {flag.isError && (
        <span data-testid="person-error" role="alert">
          {' '}Only a steward flags a person, with a reason and a real until date (YYYY-MM-DD).
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 36, Component: FlagHead }),
  PersonCells.fill({ order: 36, Component: PersonFlag }),
];
