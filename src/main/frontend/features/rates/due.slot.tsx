import { HomePage } from '../../slots/defs/homePage';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { counts, useClaims, type Claim } from '../claims/claims';
import { usePeople, type Person } from '../people/people';
import { NA, dueOn, format, hundredths, rateByGrade, useRates } from './rates';

/** A person's due-total in hundredths — their claimed (OPEN and SETTLED claims) times their grade's rate now, rounded — or
 *  undefined when their grade has no rate. It stays live: a settled claim's fixed due is shown on the claim only. */
function personDue(person: Person, claims: Claim[], rates: Map<string, string>): bigint | undefined {
  const rate = rates.get(person.grade);
  if (rate === undefined) return undefined;
  const claimed = claims.filter((c) => c.personId === person.id && counts(c)).reduce((s, c) => s + hundredths(c.amount), 0n);
  return dueOn(claimed, rate);
}

function DueHead() {
  return <th>Due</th>;
}

// A person's due-total: n/a when their grade has no rate.
function PersonDue({ sheet, personId }: { sheet: string; personId: number }) {
  const people = usePeople(sheet);
  const claims = useClaims(sheet);
  const rates = useRates(sheet);
  const person = people.data?.find((p) => p.id === personId);
  const due = person && personDue(person, claims.data ?? [], rateByGrade(rates.data));
  return <td data-testid="person-due-total">{due === undefined ? NA : format(due)}</td>;
}

// The sheet's due-total: everyone's due-total added up, skipping those that are n/a.
function DueTotal({ sheet }: { sheet: string }) {
  const people = usePeople(sheet);
  const claims = useClaims(sheet);
  const rates = rateByGrade(useRates(sheet).data);
  const total = (people.data ?? []).reduce((s, p) => s + (personDue(p, claims.data ?? [], rates) ?? 0n), 0n);
  return (
    <p>
      Due total: <strong data-testid="rollup-due-total">{format(total)}</strong>
    </p>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 15, Component: DueHead }),
  PersonCells.fill({ order: 15, Component: PersonDue }),
  HomePage.fill({ order: 31, Component: DueTotal }),
];
