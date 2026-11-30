import { useState } from 'react';
import { PersonRow } from '../../slots/defs/personRow';
import { useSettings } from '../access/access';
import { capped, type Late, live, personDue, useClaims } from '../claims/claims';
import { fromHundredths, rateOf, useRates } from '../rates/rates';
import { useSheetToday } from '../session/session';
import { useAddPatron, usePeople } from './people';

/**
 * A person's patrons (their names, sorted, comma and space separated), their backing — the
 * patrons' due-totals added up, skipping any that is n/a — and the picker that names another patron.
 */
function PersonPatrons({ sheet, personId }: { sheet: string; personId: number }) {
  const people = usePeople(sheet);
  const claims = useClaims(sheet);
  const rates = useRates(sheet);
  const settings = useSettings(sheet).data;
  const today = useSheetToday();
  const add = useAddPatron(sheet, personId);
  const [chosen, setChosen] = useState('');
  const all = people.data ?? [];
  const person = all.find((p) => p.id === personId);
  const patrons = all.filter((p) => person?.patrons.includes(p.id));
  const names = patrons.map((p) => p.name).sort((a, b) => a.localeCompare(b)).join(', ');
  const lateOn: Late = { terms: settings?.terms, today, pct: settings?.latePct, policy: settings?.policyDate, cap: settings?.cap };
  const counted = live(claims.data ?? [], people.data);
  let backing = 0n;
  for (const p of patrons) {
    backing += capped(personDue(counted.filter((c) => c.personId === p.id), rateOf(rates.data, p.grade, today), rates.data,
      p.grades, settings?.floor, lateOn), lateOn.cap) ?? 0n;
  }
  return (
    <td>
      Patrons <span data-testid="person-patrons">{names}</span>{' '}
      Backing <span data-testid="person-backing">{fromHundredths(backing)}</span>{' '}
      {/* every other person is offered: naming oneself or a patron twice is refused with the row's error */}
      <select
        data-testid="person-patron-select"
        value={chosen}
        onChange={(e) => {
          add.reset();
          setChosen(e.target.value);
        }}
      >
        <option value="">Patron…</option>
        {all.map((p) => (
          <option key={p.id} value={String(p.id)}>{p.name}</option>
        ))}
      </select>{' '}
      <button
        type="button"
        data-testid="person-patron-add"
        disabled={add.isPending}
        onClick={() => {
          add.reset();
          if (chosen !== '') add.mutate(Number(chosen));
        }}
      >
        Add patron
      </button>
      {add.isError && <p data-testid="person-patron-error">Could not add that patron.</p>}
    </td>
  );
}

export const contribution = PersonRow.fill({ order: 45, Component: PersonPatrons });
