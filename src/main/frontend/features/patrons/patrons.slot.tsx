import { useState } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { useAddPatron, usePeople } from '../people/usePeople';
import { useClaims } from '../claims/useClaims';
import { daysBetween, hundredths, money } from '../rates/useRates';
import { useSheetToday } from '../sheet/useSheet';
import { Fig } from '../locale/Fig';
import { useColumnShown } from '../columns/useColumns';

/** How many days, up to and including the sheet's today, a settled claim counts toward backing. */
const BACKING_WINDOW_DAYS = 90;

/** n / d (d > 0) rounded half to even. */
function divideHalfEven(n: bigint, d: bigint): bigint {
  const negative = n < 0n;
  const abs = negative ? -n : n;
  let q = abs / d;
  const r2 = (abs % d) * 2n;
  if (r2 > d || (r2 === d && q % 2n === 1n)) q += 1n;
  return negative ? -q : q;
}

function PatronsHead({ sheetId }: { sheetId: string }) {
  const showBacking = useColumnShown(sheetId, 'backing');
  return (
    <>
      <th>Patrons</th>
      {showBacking && <th>Backing</th>}
    </>
  );
}

/**
 * The person's patrons (each as name and share, sorted by name) and the control that names one more
 * from the other people on the sheet; then their backing: the sum over their patrons of the patron's
 * settled figure (the due frozen when each was settled, over their SETTLED claims dated within the 90
 * days up to and including the sheet's today) times their share / 100, rounded half to even; 0.00 with none. A refused addition shows the row's patron error, which the next choice or press clears.
 */
function PersonPatrons({ sheetId, personId }: { sheetId: string; personId: number }) {
  const people = usePeople(sheetId).data ?? [];
  const person = people.find((p) => p.id === personId);
  const claims = useClaims(sheetId).data ?? [];
  const today = useSheetToday(sheetId);
  const add = useAddPatron(sheetId, personId);
  const addOnce = useSubmitOnce(add);
  const [chosen, setChosen] = useState('');
  const patronShares = person?.patronShares ?? [];
  const showPatrons = useColumnShown(sheetId, 'patrons');
  const showBacking = useColumnShown(sheetId, 'backing');
  const idByName = new Map(people.map((p) => [p.name, p.id]));
  // each patron's settled figure (hundredths) over the window, times their share (hundredths)
  const figures = new Map<number, bigint>();
  for (const c of claims) {
    if (today === '' || c.status !== 'SETTLED' || c.settledDue === null) continue;
    const age = daysBetween(c.date, today);
    if (age >= 0 && age < BACKING_WINDOW_DAYS) {
      figures.set(c.personId, (figures.get(c.personId) ?? 0n) + hundredths(c.settledDue));
    }
  }
  // sum of figure × share in hundredths × hundredths, divided by 100 × 100 rounded half to even
  const scaled = patronShares.reduce((sum, ps) => {
    const id = idByName.get(ps.name);
    return id === undefined ? sum : sum + (figures.get(id) ?? 0n) * hundredths(ps.share);
  }, 0n);
  const backing = divideHalfEven(scaled, 10000n);
  const others = people.filter((p) => p.id !== personId);
  return (
    <>
      <td data-testid="person-patronage">
        {showPatrons && <span data-testid="person-patrons">{patronShares.map((ps) => `${ps.name}${ps.grade ? ` (${ps.grade})` : ''} ${ps.share}`).join(', ')}</span>}{' '}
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
      {showBacking && <td data-testid="person-backing"><Fig v={money(backing)} /></td>}
    </>
  );
}

export const contributions = [
  PersonHead.fill({ order: 55, Component: PatronsHead }),
  PersonRow.fill({ order: 55, Component: PersonPatrons }),
];
