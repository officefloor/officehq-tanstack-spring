import { Col } from '../people/columns';
import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../query/submitOnce';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { peopleKey, shownName, usePeople } from '../people/people';
import type { Person } from '../people/people';
import { useClaims } from '../claims/claims';
import { equalShares, sumKnown, weightedSum } from '../rates/rates';
import { useSheetToday } from '../sheet/sheet';
import { useFig } from '../locale/locale';

// Patrons: a person may name other people on the sheet as their patrons, one at a time from their
// row (not themselves, not the same person twice). Patrons carry shares: 100.00 split equally among
// them in the order named (each rounded half to even, the remainder to the first-named). The row
// shows each patron as "<name> <share>" (sorted by name) and their backing: over the patrons, each
// patron's figure — their settled figures (each frozen when settled) over their SETTLED claims dated
// within the BACKING_DAYS days up to and including the sheet's today, added up — times their share
// divided by 100, summed and rounded half to even (0.00 with none).

/** A patron of a person, with their share of 100.00. */
type Patron = { person: Person; share: string };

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

function Backing({ patrons }: { patrons: Patron[] }) {
  const fig = useFig();
  const claims = useClaims();
  const today = useSheetToday();
  if (!claims.isSuccess || !today) return <Col k="backing"><td data-testid="person-backing" /></Col>;
  const from = plusDays(today, 1 - BACKING_DAYS);
  const counted = claims.data.filter(
    (c) => c.status === 'SETTLED' && c.settledDue !== null && c.date >= from && c.date <= today,
  );
  const parts = patrons.map(({ person, share }) => ({
    value: sumKnown(counted.filter((c) => c.personId === person.id).map((c) => c.settledDue as string)),
    pct: share,
  }));
  return <Col k="backing"><td data-testid="person-backing">{fig(weightedSum(parts))}</td></Col>;
}

function PersonPatrons({ person }: { person: Person }) {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const people = usePeople();
  const queryClient = useQueryClient();
  const [chosen, setChosen] = useState('');
  const everyone = people.data ?? [];
  // patronIds come in the order named; the shares follow that order
  const named = (person.patronIds ?? [])
    .map((id) => everyone.find((p) => p.id === id))
    .filter((p): p is Person => p !== undefined);
  const today = useSheetToday();
  const shares = equalShares(named.length);
  const patrons: Patron[] = named.map((p, i) => ({ person: p, share: shares[i] }));
  const shown = [...patrons]
    .sort((a, b) => (a.person.name < b.person.name ? -1 : a.person.name > b.person.name ? 1 : 0))
    .map((p) => `${shownName(p.person, today)} ${p.share}`);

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
      <Col k="patrons"><td data-testid="person-patrons">{shown.join(', ')}</td></Col>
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
