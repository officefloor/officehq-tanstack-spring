import { useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { HttpError } from '../../api/http';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { formatCents, toCents, useClaims } from '../claims/claimsQuery';
import type { Claim } from '../claims/claimsQuery';
import type { Late } from '../claims/overdue';
import { nameShown, usePeople } from '../people/peopleQuery';
import type { Person } from '../people/peopleQuery';
import { dueTotal } from '../rates/dueTotal';
import { NA, useRates } from '../rates/ratesQuery';
import type { Rate } from '../rates/ratesQuery';
import { useCurrentUser, useSheetId } from '../session/session';
import { useFloor, useLate } from '../settings/settingsQuery';
import { useSheet, useSheetToday } from '../sheet/sheetQuery';
import { poolsKey, usePools } from '../pools/poolsQuery';
import { addCrew, addCrewMember, crewsKey, useCrews } from './crewsQuery';
import type { Crew } from './crewsQuery';

/** A crew's due-total: its lead's and its members' due-totals added up, n/a skipped. */
export function crewDueTotal(crew: Crew, people: Person[], claims: Claim[], rates: Rate[], today: string,
  floor: string, late: Late): string {
  const byId = new Map(people.map((p) => [p.id, p]));
  let cents = 0;
  for (const id of [crew.leadId, ...crew.members.map((m) => m.personId)]) {
    const p = id === null ? undefined : byId.get(id);
    if (!p) continue;
    const d = dueTotal(p, claims, rates, today, floor, late, people);
    if (d !== NA) cents += toCents(d);
  }
  return formatCents(cents);
}

// One crew's row: its lead, its due-total, its members, and a select that adds a member. A
// refusal (the lead, or a person already in the crew) shows on the crew.
function CrewRow({ crew, people, sheetId, user }: { crew: Crew; people: Person[]; sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const claims = useClaims(sheetId, user);
  const rates = useRates(sheetId, user);
  const today = useSheetToday(sheetId, user);
  const floor = useFloor(sheetId, user);
  const late = useLate(sheetId, user);
  const [member, setMember] = useState('');
  const [error, setError] = useState('');

  const add = useSingleMutation({
    mutationFn: (personId: number) => addCrewMember(sheetId, crew.id, personId, user),
    onSuccess: async () => {
      // a crew is also a pool: its pool follows the crew
      await queryClient.invalidateQueries({ queryKey: crewsKey(sheetId) });
      await queryClient.invalidateQueries({ queryKey: peopleShownKey(sheetId) });
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 409
          ? 'That person is the lead or already in the crew.'
          : 'The member could not be added.',
      ),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const id = Number(member);
    if (member === '' || !people.some((p) => p.id === id)) {
      setError('Choose a person to add.');
      return;
    }
    if (id === crew.leadId) {
      setError('The lead is already in the crew.');
      return;
    }
    if (crew.members.some((m) => m.personId === id)) {
      setError('That person is already in the crew.');
      return;
    }
    add.mutate(id);
  };

  const due = claims.data && rates.data && today && floor && late
    ? crewDueTotal(crew, people, claims.data, rates.data, today, floor, late) : '';

  // The lead as the screen shows names (with their grade in force today); '' once the lead has left.
  const leadPerson = crew.leadId === null ? undefined : people.find((p) => p.id === crew.leadId);
  const leadShown = leadPerson ? nameShown(leadPerson) : crew.lead;

  return (
    <li data-testid={`crew-row-${crew.name}`}>
      <strong data-testid="crew-name">{crew.name}</strong> — lead <span data-testid="crew-lead">{leadShown}</span>,
      due-total <span data-testid="crew-due-total">{due}</span>
      <ul>
        {crew.members.map((m) => (
          <li key={m.personId} data-testid="crew-member-line">
            {m.name}
          </li>
        ))}
      </ul>
      <form onSubmit={submit}>
        <select
          data-testid="crew-member-select"
          aria-label="Member"
          value={member}
          onChange={(e) => {
            setMember(e.target.value);
            setError('');
          }}
        >
          <option value="">Choose a person</option>
          {people.map((p) => (
            <option key={p.id} value={String(p.id)}>
              {p.name}
            </option>
          ))}
        </select>{' '}
        <button type="submit" data-testid="crew-member-add" disabled={add.isPending}>
          Add member
        </button>
        {error && (
          <span data-testid="crew-error" role="alert">
            {error}
          </span>
        )}
      </form>
    </li>
  );
}

// The sheet's crews: a form that adds one (a name, trimmed, blank or taken refused; and a lead
// chosen from the people), and a row for each crew.
function Crews() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const crews = useCrews(sheetId, user, sheet.isSuccess);
  const pools = usePools(sheetId, user, sheet.isSuccess);
  const people = usePeople(sheetId, user, sheet.isSuccess);
  const queryClient = useQueryClient();
  const [name, setName] = useState('');
  const [lead, setLead] = useState('');
  const [error, setError] = useState('');

  const save = useSingleMutation({
    mutationFn: (v: { name: string; leadId: number }) => addCrew(sheetId, v.name, v.leadId, user),
    onSuccess: async () => {
      // a crew is also a pool: its pool follows the crew
      await queryClient.invalidateQueries({ queryKey: crewsKey(sheetId) });
      await queryClient.invalidateQueries({ queryKey: peopleShownKey(sheetId) });
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
      setName('');
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 409
          ? 'A crew or a pool already has that name.'
          : e instanceof HttpError && (e.status === 400 || e.status === 422)
            ? 'A crew needs a name and a lead.'
            : 'The crew could not be added.',
      ),
  });

  if (!user || !sheet.data) return null;

  const all = people.data ?? [];

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const n = name.trim();
    if (n === '') {
      setError('A crew needs a name.');
      return;
    }
    if ((crews.data ?? []).some((c) => c.name === n) || (pools.data ?? []).some((p) => p.name === n)) {
      setError('A crew or a pool already has that name.');
      return;
    }
    const leadId = Number(lead);
    if (lead === '' || !all.some((p) => p.id === leadId)) {
      setError('Choose a lead.');
      return;
    }
    save.mutate({ name: n, leadId });
  };

  return (
    <section data-testid="crews">
      <h2>Crews</h2>
      <form onSubmit={submit}>
        <label>
          Name{' '}
          <input
            data-testid="crew-form-name"
            value={name}
            onChange={(e) => {
              setName(e.target.value);
              setError('');
            }}
          />
        </label>{' '}
        <label>
          Lead{' '}
          <select
            data-testid="crew-form-lead"
            value={lead}
            onChange={(e) => {
              setLead(e.target.value);
              setError('');
            }}
          >
            <option value="">Choose a lead</option>
            {all.map((p) => (
              <option key={p.id} value={String(p.id)}>
                {p.name}
              </option>
            ))}
          </select>
        </label>{' '}
        <button type="submit" data-testid="crew-form-submit" disabled={save.isPending}>
          Add crew
        </button>
        {error && (
          <span data-testid="crew-form-error" role="alert">
            {error}
          </span>
        )}
      </form>
      {crews.isError && <p role="alert">The crews could not be loaded.</p>}
      <ul>
        {(crews.data ?? []).map((c) => (
          <CrewRow key={c.id} crew={c} people={all} sheetId={sheetId} user={user} />
        ))}
      </ul>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 7.9, Component: Crews });
