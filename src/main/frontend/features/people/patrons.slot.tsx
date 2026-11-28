import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { useClaims } from '../claims/claims';
import { personDue } from '../rates/due.slot';
import { format, useRates } from '../rates/rates';
import { useCap, useFloor, useLate } from '../settings/settings';
import { useSheetToday } from '../sheet/today';
import { peopleKey, usePeople, type Person } from './people';

function PatronsHead() {
  return (
    <>
      <th>Patrons</th>
      <th>Backing</th>
    </>
  );
}

// A person's patrons (names, sorted), and the action that names one more, one at a time: any other person on the
// sheet, not one already named. Their backing is their patrons' due-totals added up, skipping those that are n/a;
// 0.00 with no patrons.
function PersonPatrons({ sheet, personId }: { sheet: string; personId: number }) {
  const qc = useQueryClient();
  const people = usePeople(sheet);
  const claims = useClaims(sheet);
  const rates = useRates(sheet);
  const today = useSheetToday(sheet);
  const floor = useFloor(sheet);
  const late = useLate(sheet);
  const cap = useCap(sheet);
  const [chosen, setChosen] = useState('');
  const once = useSubmitOnce();
  const add = useMutation({
    mutationFn: (patronId: number) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheet)}/people/${personId}/patrons`, { patronId }),
    onSuccess: async () => {
      setChosen('');
      await qc.invalidateQueries({ queryKey: peopleKey(sheet) });
    },
  });

  const all = people.data ?? [];
  const person = all.find((p) => p.id === personId);
  const patrons = all.filter((p) => person?.patronIds.includes(p.id));
  const names = patrons.map((p) => p.name).sort((a, b) => (a < b ? -1 : a > b ? 1 : 0));
  const backing = patrons.reduce(
    (s, p) => s + (personDue(p, claims.data ?? [], rates.data, today, floor, late, cap) ?? 0n),
    0n,
  );
  const others = all.filter((p) => p.id !== personId);

  return (
    <>
      <td data-testid="person-patrons">{names.join(', ')}</td>
      <td>
        <span data-testid="person-backing">{format(backing)}</span>{' '}
        <select
          data-testid="person-patron-select"
          value={chosen}
          onChange={(e) => {
            setChosen(e.target.value);
            add.reset();
          }}
        >
          <option value="">Patron…</option>
          {others.map((p) => (
            <option key={p.id} value={String(p.id)}>
              {p.name}
            </option>
          ))}
        </select>
        <button
          type="button"
          data-testid="person-patron-add"
          disabled={add.isPending}
          onClick={() =>
            once(() => {
              add.reset();
              return add.mutateAsync(Number(chosen));
            })
          }
        >
          Add patron
        </button>
        {add.isError && (
          <span data-testid="person-patron-error" role="alert">
            {' '}Choose another person on the sheet who is not already a patron.
          </span>
        )}
      </td>
    </>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 37, Component: PatronsHead }),
  PersonCells.fill({ order: 37, Component: PersonPatrons }),
];
