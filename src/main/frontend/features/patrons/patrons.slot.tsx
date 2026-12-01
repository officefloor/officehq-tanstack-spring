import { useState } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { useAddPatron, usePeople } from '../people/usePeople';
import { useClaims } from '../claims/useClaims';
import { daysBetween, hundredths, money } from '../rates/useRates';
import { useSheetToday } from '../sheet/useSheet';

/** How many days, up to and including the sheet's today, a settled claim counts toward backing. */
const BACKING_WINDOW_DAYS = 90;

function PatronsHead() {
  return (
    <>
      <th>Patrons</th>
      <th>Backing</th>
    </>
  );
}

/**
 * The person's patrons (names, sorted) and the control that names one more from the other people
 * on the sheet; then their backing: their patrons' settled figures (the due frozen when each was settled) over their
 * SETTLED claims dated within the 90 days up to and including the sheet's today, 0.00 with none. A refused addition shows the row's patron error, which the next choice or press clears.
 */
function PersonPatrons({ sheetId, personId }: { sheetId: string; personId: number }) {
  const people = usePeople(sheetId).data ?? [];
  const person = people.find((p) => p.id === personId);
  const claims = useClaims(sheetId).data ?? [];
  const today = useSheetToday(sheetId);
  const add = useAddPatron(sheetId, personId);
  const addOnce = useSubmitOnce(add);
  const [chosen, setChosen] = useState('');
  const patronNames = person?.patrons ?? [];
  const patronIds = new Set(
    patronNames.map((name) => people.find((p) => p.name === name)?.id).filter((id) => id !== undefined),
  );
  const backing = claims.reduce((sum, c) => {
    if (today === '' || !patronIds.has(c.personId) || c.status !== 'SETTLED' || c.settledDue === null) return sum;
    const age = daysBetween(c.date, today);
    return age >= 0 && age < BACKING_WINDOW_DAYS ? sum + hundredths(c.settledDue) : sum;
  }, 0n);
  const others = people.filter((p) => p.id !== personId);
  return (
    <>
      <td data-testid="person-patronage">
        <span data-testid="person-patrons">{patronNames.join(', ')}</span>{' '}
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
        </select>{' '}
        <button
          type="button"
          data-testid="person-patron-add"
          disabled={add.isPending || chosen === ''}
          onClick={() => addOnce(Number(chosen), { onSuccess: () => setChosen('') })}
        >
          Add patron
        </button>
        {add.isError && (
          <p role="alert" data-testid="person-patron-error">
            The patron could not be added.
          </p>
        )}
      </td>
      <td data-testid="person-backing">{money(backing)}</td>
    </>
  );
}

export const contributions = [
  PersonHead.fill({ order: 55, Component: PatronsHead }),
  PersonRow.fill({ order: 55, Component: PersonPatrons }),
];
