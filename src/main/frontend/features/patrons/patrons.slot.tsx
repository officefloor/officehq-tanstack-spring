import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../query/submitOnce';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { peopleKey, usePeople } from '../people/people';
import type { Person } from '../people/people';
import { useClaims } from '../claims/claims';
import { sumKnown } from '../rates/rates';
import { useSheetToday } from '../sheet/sheet';

// Patrons: a person may name other people on the sheet as their patrons, one at a time from their
// row (not themselves, not the same person twice). The row shows their patrons' names (sorted) and
// their backing: their patrons' settled figures (each frozen when settled) over their SETTLED claims
// dated within the BACKING_DAYS days up to and including the sheet's today, added up (0.00 with none).

/** How many days back from the sheet's today (inclusive of it) a settled claim counts toward backing. */
const BACKING_DAYS = 90;

/** A yyyy-mm-dd date moved by a number of days. */
function plusDays(date: string, days: number): string {
  const d = new Date(`${date}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
}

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
  const today = useSheetToday();
  if (!claims.isSuccess || !today) return <td data-testid="person-backing" />;
  const from = plusDays(today, 1 - BACKING_DAYS);
  const ids = new Set(patrons.map((p) => p.id));
  const figures = claims.data
    .filter((c) => ids.has(c.personId) && c.status === 'SETTLED' && c.settledDue !== null && c.date >= from && c.date <= today)
    .map((c) => c.settledDue as string);
  return <td data-testid="person-backing">{sumKnown(figures)}</td>;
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
