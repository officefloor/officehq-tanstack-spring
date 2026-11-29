import { useColumnShown } from '../columns/columns';
import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { usePersonRowAction } from './rowAction';
import { liveKey } from '../../api/liveReads';
import { poolsKey } from '../pools/pools';
import { peopleKey, usePeople, type Person } from './people';

function HoldHead() {
  return <th>Hold</th>;
}

// Whether the person has any hold, a line per hold, and the form that adds one from a date (blank: the sheet's today)
// to an optional date (blank: open-ended). Only their OPEN claims dated within a hold count in no live total (their
// own, the sheet's, a period's); a claim bound by a statement still does. A hold ends on its to-date.
function PersonHold({ sheet, personId }: { sheet: string; personId: number }) {
  const showHold = useColumnShown('hold');
  const qc = useQueryClient();
  const people = usePeople(sheet);
  const person = people.data?.find((p) => p.id === personId);
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const once = useSubmitOnce();
  const hold = useMutation({
    mutationFn: (body: { from: string; to: string }) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheet)}/people/${personId}/hold`, body),
    onSuccess: async () => {
      setFrom('');
      setTo('');
      // A hold in force on the sheet's today changes the pools' cuts. Re-read them, then the live people, and the
      // people the list shows last, so the new hold shows only once nothing it changes is still being read.
      await qc.invalidateQueries({ queryKey: poolsKey(sheet) });
      await qc.invalidateQueries({ queryKey: liveKey(peopleKey(sheet), true) });
      await qc.invalidateQueries({ queryKey: peopleKey(sheet), exact: true });
    },
  });
  const rowActionTaken = usePersonRowAction(sheet, personId, hold.reset);
  const holds = person?.holds ?? [];

  return (
    <td>
      {showHold && <span data-testid="person-hold">{holds.length > 0 ? 'yes' : 'no'}</span>}
      {holds.length > 0 && (
        <ul>
          {holds.map((h, i) => (
            <li key={i} data-testid="person-hold-line">
              {h.from ?? '…'} – {h.to ?? '…'}
            </li>
          ))}
        </ul>
      )}{' '}
      <input
        data-testid="person-hold-from"
        placeholder="from YYYY-MM-DD"
        value={from}
        onChange={(e) => {
          setFrom(e.target.value);
          hold.reset();
        }}
      />
      <input
        data-testid="person-hold-to"
        placeholder="to YYYY-MM-DD"
        value={to}
        onChange={(e) => {
          setTo(e.target.value);
          hold.reset();
        }}
      />
      <button
        type="button"
        data-testid="person-hold-toggle"
        disabled={hold.isPending}
        onClick={() =>
          once(() => {
            hold.reset();
            rowActionTaken();
            return hold.mutateAsync({ from: from.trim(), to: to.trim() });
          })
        }
      >
        Hold
      </button>
      {hold.isError && (
        <span data-testid="person-error" role="alert">
          {' '}Enter real dates as YYYY-MM-DD, the to-date not before the from-date.
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 35, Component: HoldHead }),
  PersonCells.fill({ order: 35, Component: PersonHold }),
];
