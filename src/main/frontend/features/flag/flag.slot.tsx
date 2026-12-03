import { useState, type ChangeEvent } from 'react';
import { HttpError } from '../../api/http';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { useFlagPerson, usePeople } from '../people/usePeople';
import { usePersonRowAction } from '../people/usePersonRowAction';

function FlagHead() {
  return <th>Flag</th>;
}

/**
 * The person's flag reason while it is in force on the sheet's today (blank otherwise), and the
 * control a steward uses to flag them with a reason until a date (blank: the sheet's today). A
 * refused flag shows the person's error, which the next press or a change of either field clears.
 */
function PersonFlag({ sheetId, personId }: { sheetId: string; personId: number }) {
  const person = (usePeople(sheetId).data ?? []).find((p) => p.id === personId);
  const flag = useFlagPerson(sheetId, personId);
  const flagOnce = useSubmitOnce(flag);
  const touchRow = usePersonRowAction(sheetId, personId, flag.reset);
  const [reason, setReason] = useState('');
  const [until, setUntil] = useState('');
  const field = (set: (v: string) => void) => (e: ChangeEvent<HTMLInputElement>) => {
    set(e.target.value);
    flag.reset();
  };
  return (
    <td data-testid="person-flagging">
      <span data-testid="person-flag-shown">{person?.flag ?? ''}</span>{' '}
      <input data-testid="person-flag-reason" placeholder="reason" value={reason} onChange={field(setReason)} />{' '}
      <input data-testid="person-flag-until" placeholder="until yyyy-mm-dd" value={until} onChange={field(setUntil)} />{' '}
      <button
        type="button"
        data-testid="person-flag"
        disabled={flag.isPending || person === undefined}
        onClick={() => {
          touchRow();
          flagOnce({ reason: reason.trim(), until: until.trim() }, {
            onSuccess: () => {
              setReason('');
              setUntil('');
            },
          });
        }}
      >
        Flag
      </button>
      {flag.isError && (
        <p role="alert" data-testid="person-error">
          {flag.error instanceof HttpError && flag.error.status === 403
            ? 'Only a steward may flag a person.'
            : flag.error instanceof HttpError && flag.error.status === 400
              ? 'Give a reason, and the until-date as yyyy-mm-dd.'
              : 'The person could not be flagged.'}
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 46, Component: FlagHead }),
  PersonRow.fill({ order: 46, Component: PersonFlag }),
];
