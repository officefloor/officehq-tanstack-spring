import { useColumnShown } from '../columns/columns';
import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { asFlag, useSearchParam } from '../../url/useSearchParam';
import { poolsKey } from '../pools/pools';
import { usePersonRowAction } from './rowAction';
import { SHOW_RETIRED_PARAM, peopleKey, usePeople, type Person } from './people';

// The "show retired" toggle: off when the screen is first opened; it lives in the URL, so loading a
// sheet leaves it as it is.
function ShowRetired() {
  const [on, setOn] = useSearchParam(SHOW_RETIRED_PARAM, asFlag);
  return (
    <p>
      <label>
        <input
          type="checkbox"
          data-testid="show-retired"
          checked={on}
          onChange={(e) => setOn(e.target.checked ? true : undefined)}
        />{' '}
        Show retired
      </label>
    </p>
  );
}

function RetiredHead() {
  return <th>Retired</th>;
}

// Whether the person is retired and from when, and the action that retires them from a date (blank: the sheet's
// today). A person with a retirement date counts as retired at once, whatever the date. A retired person can be
// unretired on the sheet's today: the retirement is then kept on the row as a past one, "<from> to <today>".
function PersonRetired({ sheet, personId }: { sheet: string; personId: number }) {
  const showRetired = useColumnShown('retired');
  const qc = useQueryClient();
  const people = usePeople(sheet);
  const person = people.data?.find((p) => p.id === personId);
  const [from, setFrom] = useState('');
  const once = useSubmitOnce();
  const retire = useMutation({
    mutationFn: (date: string) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheet)}/people/${personId}/retire`, { from: date }),
    onSuccess: async () => {
      setFrom('');
      // a retired member is left out of each pool's cuts: re-read the pools first, so the row shows the person
      // retired only once the cuts that follow from it are on screen too
      await qc.invalidateQueries({ queryKey: poolsKey(sheet) });
      await qc.invalidateQueries({ queryKey: peopleKey(sheet) });
    },
  });
  const unretire = useMutation({
    mutationFn: () =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheet)}/people/${personId}/unretire`, {}),
    onSuccess: async () => {
      // an unretired member takes a cut again: re-read the pools before the people, as a retirement does
      await qc.invalidateQueries({ queryKey: poolsKey(sheet) });
      await qc.invalidateQueries({ queryKey: peopleKey(sheet) });
    },
  });
  const rowActionTaken = usePersonRowAction(sheet, personId, () => {
    retire.reset();
    unretire.reset();
  });
  const retiredFrom = person?.retiredFrom ?? null;

  return (
    <td>
      {showRetired && <><span data-testid="person-retired">{retiredFrom !== null ? 'yes' : 'no'}</span>{' '}</>}
      <span data-testid="person-retired-from">{retiredFrom ?? ''}</span>{' '}
      <input
        data-testid="person-retire-date"
        placeholder="YYYY-MM-DD"
        value={from}
        onChange={(e) => {
          setFrom(e.target.value);
          retire.reset();
          unretire.reset();
        }}
      />
      <button
        type="button"
        data-testid="person-retire"
        disabled={retire.isPending}
        onClick={() =>
          once(() => {
            retire.reset();
            unretire.reset();
            rowActionTaken();
            return retire.mutateAsync(from.trim());
          })
        }
      >
        Retire
      </button>
      <button
        type="button"
        data-testid="person-unretire"
        disabled={unretire.isPending}
        onClick={() =>
          once(() => {
            retire.reset();
            unretire.reset();
            rowActionTaken();
            return unretire.mutateAsync();
          })
        }
      >
        Unretire
      </button>
      {(person?.retirements ?? []).map((r, i) => (
        <div key={i} data-testid="person-retirement-line">
          {r.from} to {r.to}
        </div>
      ))}
      {unretire.isError && (
        <span data-testid="person-error" role="alert">
          {' '}Only a retired person can be unretired.
        </span>
      )}
      {retire.isError && (
        <span data-testid="person-error" role="alert">
          {' '}Enter a real date as YYYY-MM-DD to retire from.
        </span>
      )}
    </td>
  );
}

export const contributions = [
  HomePage.fill({ order: 19, Component: ShowRetired }),
  PeopleHead.fill({ order: 30, Component: RetiredHead }),
  PersonCells.fill({ order: 30, Component: PersonRetired }),
];
