import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { usePersonRowAction } from './usePersonRowAction';
import { peopleKey, type PersonView } from './usePeople';

function FlagHead() {
  return <th>Flag</th>;
}

// The person's flag: its reason while the sheet's today is on or before its until date (else
// nothing), and the reason, until date and button that set it. Only a steward may flag, with a
// reason; the server refuses anyone else and a blank reason. A blank until date takes the sheet's
// today, decided by the server. While flagged, only a steward may open the person's claims.
function PersonFlag({ sheetId, user, person }: { sheetId: string; user: string; person: PersonView }) {
  const [reason, setReason] = useState('');
  const [until, setUntil] = useState('');
  const queryClient = useQueryClient();

  const flag = useSingleFlightMutation({
    mutationFn: (f: { reason: string; until: string }) =>
      postJson<PersonView>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/flag`, {
        reason: f.reason,
        until: f.until || null,
        user,
      }),
    onSuccess: async () => {
      setReason('');
      setUntil('');
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
  });

  const announce = usePersonRowAction(person.id, flag.reset);

  return (
    <td>
      <span data-testid="person-flag-shown">{person.flag ?? ''}</span>{' '}
      <input
        data-testid="person-flag-reason"
        aria-label="Flag reason"
        placeholder="Reason"
        value={reason}
        onChange={(e) => {
          setReason(e.target.value);
          flag.reset();
        }}
      />{' '}
      <input
        type="date"
        data-testid="person-flag-until"
        aria-label="Flag until"
        value={until}
        onChange={(e) => {
          setUntil(e.target.value);
          flag.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-flag"
        disabled={flag.isPending}
        onClick={() => {
          announce();
          flag.reset();
          flag.mutate({ reason: reason.trim(), until: until.trim() });
        }}
      >
        Flag
      </button>
      {flag.isError && (
        <p role="alert" data-testid="person-error">
          The person could not be flagged.
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 46, Component: FlagHead }),
  PersonCells.fill({ order: 46, Component: PersonFlag }),
];
