import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { nameWithGrade, usePeople } from '../people/people';
import type { Person } from '../people/people';
import { showHundredths } from '../rates/rates';
import { usePersonDueOf } from '../rates/rates.slot';
import { crewsKey, useCrews } from './crews';
import { poolsKey } from '../pools/pools';
import type { Crew } from './crews';

/** A crew's due-total: its lead's and its members' due-totals added up, n/a skipped. */
export function crewDueTotal(crew: Crew, people: Person[], dueOf: (p: Person) => bigint | null): bigint {
  let total = 0n;
  for (const id of [crew.lead.personId, ...crew.members.map((m) => m.personId)]) {
    const person = people.find((p) => p.id === id);
    const d = person ? dueOf(person) : null;
    if (d !== null) total += d;
  }
  return total;
}

function CrewDueTotal({ sheetId, user, crew }: { sheetId: string; user: string; crew: Crew }) {
  const people = usePeople(sheetId).data ?? [];
  const dueOf = usePersonDueOf(sheetId, user);
  return <span data-testid="crew-due-total">{showHundredths(crewDueTotal(crew, people, dueOf))}</span>;
}

/** One crew: its lead, its due-total, its members, and the control that adds a person to it. */
function CrewRow({ sheetId, user, crew }: { sheetId: string; user: string; crew: Crew }) {
  const people = usePeople(sheetId).data ?? [];
  const [chosen, setChosen] = useState('');
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();

  const add = useMutation({
    mutationFn: (personId: number) =>
      postJson(`/api/sheets/${encodeURIComponent(sheetId)}/crews/${encodeURIComponent(crew.name)}/members`, {
        user, personId }),
    onSuccess: async () => {
      setChosen('');
      // A crew is a pool too: its members and shares show among the pools.
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: crewsKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) }),
      ]);
    },
    onError: () => setError('That member could not be added.'),
  });

  const submit = () => {
    setError('');
    if (chosen === '') {
      setError('Choose a person first.');
      return;
    }
    const personId = Number(chosen);
    if (personId === crew.lead.personId) {
      setError('The lead is already in the crew.');
      return;
    }
    if (crew.members.some((m) => m.personId === personId)) {
      setError('That person is already in the crew.');
      return;
    }
    once(() => add.mutateAsync(personId));
  };

  const lead = people.find((p) => p.id === crew.lead.personId);
  const leadShown = lead ? nameWithGrade(lead) : crew.lead.name;

  return (
    <li data-testid={`crew-row-${crew.name}`}>
      <strong data-testid="crew-name">{crew.name}</strong> lead{' '}
      <span data-testid="crew-lead">{leadShown}</span> due total{' '}
      <CrewDueTotal sheetId={sheetId} user={user} crew={crew} />
      <ul>
        {crew.members.map((m) => (
          <li key={m.personId} data-testid="crew-member-line">
            <span data-testid="crew-member-name">{m.name}</span>
          </li>
        ))}
      </ul>
      <select aria-label="Crew member" data-testid="crew-member-select" value={chosen}
        onChange={(e) => { setChosen(e.target.value); setError(''); }}>
        <option value="">Person…</option>
        {people.map((p) => (
          <option key={p.id} value={String(p.id)}>
            {p.name}
          </option>
        ))}
      </select>{' '}
      <button type="button" data-testid="crew-member-add" disabled={add.isPending} onClick={submit}>
        Add member
      </button>
      {error && (
        <span role="alert" data-testid="crew-error">
          {error}
        </span>
      )}
    </li>
  );
}

/** The sheet's crews and the form that adds one: a name (trimmed, unique, not blank) and a lead. */
function Crews({ sheetId, user }: { sheetId: string; user: string }) {
  const crews = useCrews(sheetId).data ?? [];
  const people = usePeople(sheetId).data ?? [];
  const [name, setName] = useState('');
  const [lead, setLead] = useState('');
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();

  const add = useMutation({
    mutationFn: (f: { name: string; leadId: number }) =>
      postJson(`/api/sheets/${encodeURIComponent(sheetId)}/crews`, { user, name: f.name, leadId: f.leadId }),
    onSuccess: async () => {
      setName('');
      setLead('');
      // A crew is a pool too: its members and shares show among the pools.
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: crewsKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) }),
      ]);
    },
    onError: () => setError('That crew could not be added.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const n = name.trim();
    if (n === '') {
      setError('Enter a name for the crew.');
      return;
    }
    if (crews.some((c) => c.name === n)) {
      setError('A crew of that name already exists.');
      return;
    }
    if (lead === '') {
      setError('Choose a lead.');
      return;
    }
    once(() => add.mutateAsync({ name: n, leadId: Number(lead) }));
  };

  return (
    <section data-testid="crews-panel">
      <h2>Crews</h2>
      <ul>
        {crews.map((c) => (
          <CrewRow key={c.name} sheetId={sheetId} user={user} crew={c} />
        ))}
      </ul>
      <form onSubmit={submit}>
        <input aria-label="Crew name" placeholder="Name" data-testid="crew-form-name"
          value={name} onChange={(e) => { setName(e.target.value); setError(''); }} />{' '}
        <select aria-label="Crew lead" data-testid="crew-form-lead" value={lead}
          onChange={(e) => { setLead(e.target.value); setError(''); }}>
          <option value="">Lead…</option>
          {people.map((p) => (
            <option key={p.id} value={String(p.id)}>
              {p.name}
            </option>
          ))}
        </select>{' '}
        <button type="submit" data-testid="crew-form-submit" disabled={add.isPending}>
          Add crew
        </button>
        {error && (
          <span role="alert" data-testid="crew-form-error">
            {error}
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 11, Component: Crews });
