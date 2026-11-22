import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { usePeople } from '../people/people';
import { dueKey, useDues } from '../due/due';
import { poolsKey, usePools } from '../pools/pools';
import { crewDueTotal, crewMembersPath, crewPersonLabel, crewPersonName, crewsKey, crewsPath, useCrews } from './crews';
import type { Crew } from './crews';

/** One crew: its lead, its members, its due-total, and a form to add a member. */
function CrewRow({ user, sheet, crew }: { user: string; sheet: string; crew: Crew }) {
  const people = usePeople(sheet);
  const dues = useDues(sheet);
  const queryClient = useQueryClient();
  const [personId, setPersonId] = useState('');
  const [error, setError] = useState('');

  const once = useSubmitOnce();
  const add = useMutation({
    onSettled: once.release,
    mutationFn: (id: number) => postJson<Crew[]>(crewMembersPath(sheet, crew.name), { user, personId: id }),
    onSuccess: (saved) => {
      queryClient.setQueryData(crewsKey(sheet), saved);
      // cuts count against the cap, so the due figures move with them
      void queryClient.invalidateQueries({ queryKey: dueKey(sheet) });
      void queryClient.invalidateQueries({ queryKey: poolsKey(sheet) });
      setPersonId('');
    },
    onError: () => setError('That member could not be added; they may lead the crew or already be in it.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    if (personId === '') {
      setError('Choose a person.');
      return;
    }
    const id = Number(personId);
    if (crew.lead.personId === id) {
      setError('That person leads the crew.');
      return;
    }
    if (crew.members.some((m) => m.personId === id)) {
      setError('That person is already in the crew.');
      return;
    }
    if (!once.take()) return;
    add.mutate(id);
  };

  return (
    <li data-testid={`crew-row-${crew.name}`}>
      <strong>{crew.name}</strong> — lead <span data-testid="crew-lead">{crewPersonLabel(crew.lead, people.data)}</span>
      {', due total '}
      <span data-testid="crew-due-total">{dues.data ? crewDueTotal(crew, dues.data.people) : ''}</span>
      <ul>
        {crew.members.map((m) => (
          <li key={m.personId} data-testid="crew-member-line">
            {crewPersonName(m, people.data)}
          </li>
        ))}
      </ul>
      <form onSubmit={submit}>
        <select
          data-testid="crew-member-select"
          value={personId}
          onChange={(e) => {
            setPersonId(e.target.value);
            setError('');
          }}
        >
          <option value="">Choose a person</option>
          {(people.data ?? []).map((p) => (
            <option key={p.id} value={String(p.id)}>
              {p.name}
            </option>
          ))}
        </select>{' '}
        <button type="submit" data-testid="crew-member-add" disabled={add.isPending}>
          Add member
        </button>
        {error && (
          <p role="alert" data-testid="crew-error">
            {error}
          </p>
        )}
      </form>
    </li>
  );
}

/** The sheet's crews and a form to add one. */
function Crews({ user, sheet }: { user: string; sheet: string }) {
  const crews = useCrews(sheet);
  const pools = usePools(sheet);
  const people = usePeople(sheet);
  const queryClient = useQueryClient();
  const [name, setName] = useState('');
  const [leadId, setLeadId] = useState('');
  const [error, setError] = useState('');

  const once = useSubmitOnce();
  const add = useMutation({
    onSettled: once.release,
    mutationFn: (body: { name: string; leadId: number }) => postJson<Crew[]>(crewsPath(sheet), { user, ...body }),
    onSuccess: (saved) => {
      queryClient.setQueryData(crewsKey(sheet), saved);
      // cuts count against the cap, so the due figures move with them
      void queryClient.invalidateQueries({ queryKey: dueKey(sheet) });
      void queryClient.invalidateQueries({ queryKey: poolsKey(sheet) });
      setName('');
      setLeadId('');
    },
    onError: () => setError('That crew could not be added; the name may already be taken.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const n = name.trim();
    if (n === '') {
      setError('Type a crew name.');
      return;
    }
    if ((crews.data ?? []).some((c) => c.name === n)) {
      setError(`${n} is already a crew.`);
      return;
    }
    if ((pools.data ?? []).some((p) => !p.crew && p.name === n)) {
      setError(`${n} is already a pool.`);
      return;
    }
    if (leadId === '') {
      setError('Choose a lead.');
      return;
    }
    if (!once.take()) return;
    add.mutate({ name: n, leadId: Number(leadId) });
  };

  return (
    <section data-testid="crews-panel">
      <h2>Crews</h2>
      <ul>
        {(crews.data ?? []).map((c) => (
          <CrewRow key={c.name} user={user} sheet={sheet} crew={c} />
        ))}
      </ul>
      <form onSubmit={submit}>
        <input
          data-testid="crew-form-name"
          placeholder="Crew name"
          value={name}
          onChange={(e) => {
            setName(e.target.value);
            setError('');
          }}
        />{' '}
        <select
          data-testid="crew-form-lead"
          value={leadId}
          onChange={(e) => {
            setLeadId(e.target.value);
            setError('');
          }}
        >
          <option value="">Choose a lead</option>
          {(people.data ?? []).map((p) => (
            <option key={p.id} value={String(p.id)}>
              {p.name}
            </option>
          ))}
        </select>{' '}
        <button type="submit" data-testid="crew-form-submit" disabled={add.isPending}>
          Add crew
        </button>
        {error && (
          <p role="alert" data-testid="crew-form-error">
            {error}
          </p>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetPanels.fill({ order: 6.8, Component: Crews });
