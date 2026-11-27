import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../query/submitOnce';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { peopleKey, usePeople } from '../people/people';
import type { Person } from '../people/people';
import { useClaims } from '../claims/claims';
import { sumKnown, useRateByGrade, useRates } from '../rates/rates';
import { personDueTotal } from '../rates/rates.slot';
import { useSheetFloor, useSheetLate, useSheetToday } from '../sheet/sheet';

// Patrons: a person may name other people on the sheet as their patrons, one at a time from their
// row (not themselves, not the same person twice). The row shows their patrons' names (sorted) and
// their backing: their patrons' due-totals added up, skipping n/a (0.00 with no patrons).

function PatronHeads() {
  return (
    <>
      <th>Patrons</th>
      <th>Backing</th>
      <th />
    </>
  );
}

function Backing({ patrons }: { patrons: Person[] }) {
  const claims = useClaims();
  const rates = useRates();
  const byGrade = useRateByGrade();
  const today = useSheetToday();
  const floor = useSheetFloor();
  const late = useSheetLate();
  if (!claims.isSuccess || !rates.isSuccess || !today || !floor || !late) return <td data-testid="person-backing" />;
  const total = sumKnown(patrons.map((p) => personDueTotal(p, claims.data, rates.data, byGrade, floor, late)));
  return <td data-testid="person-backing">{total}</td>;
}

function PersonPatrons({ person }: { person: Person }) {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const people = usePeople();
  const queryClient = useQueryClient();
  const [chosen, setChosen] = useState('');
  const everyone = people.data ?? [];
  const patrons = everyone.filter((p) => (person.patronIds ?? []).includes(p.id));
  const names = patrons.map((p) => p.name).sort((a, b) => (a < b ? -1 : a > b ? 1 : 0));

  const add = useMutation({
    mutationFn: (patronId: string) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheet)}/people/${person.id}/patrons`, {
        patronId: patronId === '' ? null : Number(patronId),
        by: user,
      }),
    onSuccess: async () => {
      setChosen('');
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheet) });
    },
  });
  const run = useSubmitOnce(add);

  return (
    <>
      <td data-testid="person-patrons">{names.join(', ')}</td>
      <Backing patrons={patrons} />
      <td>
        <select
          data-testid="person-patron-select"
          value={chosen}
          onChange={(e) => {
            setChosen(e.target.value);
            add.reset();
          }}
        >
          <option value="">Patron…</option>
          {everyone
            .filter((p) => p.id !== person.id)
            .map((p) => (
              <option key={p.id} value={String(p.id)}>
                {p.name}
              </option>
            ))}
        </select>
        <button type="button" data-testid="person-patron-add" disabled={add.isPending} onClick={() => run(chosen)}>
          Add patron
        </button>
        {add.isError && (
          <span data-testid="person-patron-error">
            That patron could not be added (choose someone else on the sheet, not already a patron).
          </span>
        )}
      </td>
    </>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 45, Component: PatronHeads }),
  PersonColumns.fill({ order: 45, Component: PersonPatrons }),
];
