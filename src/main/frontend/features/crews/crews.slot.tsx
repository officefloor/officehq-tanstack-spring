import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useSubmitOnce } from '../../query/submitOnce';
import { HomeMain } from '../../slots/defs/homeMain';
import { postJson } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { shownName, usePeople } from '../people/people';
import { useSheetToday } from '../sheet/sheet';
import { crewsKey, useCrews } from './crews';
import { poolsKey } from '../pools/pools';
import type { CrewRow } from './crews';
import { useFig } from '../locale/locale';

// Crews: a named crew (unique, trimmed, not blank) with a lead chosen from the people. Members are
// added from the crew's row; the lead, or a person already in the crew, is refused. Each crew shows
// its lead and its due-total: the lead's and the members' due-totals added up, n/a skipped. A crew is
// also listed among the pools (see pools), so its name cannot be a pool's.

function Crews() {
  const [sheet] = useCurrentSheet();
  // a fresh form (nothing typed, no old error) for each sheet loaded
  return <CrewsPanel key={sheet} />;
}

function CrewsPanel() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const people = usePeople();
  const crews = useCrews();
  const [name, setName] = useState('');
  const [lead, setLead] = useState('');

  const add = useMutation({
    mutationFn: (v: { name: string; lead: string }) =>
      postJson<void>(`/api/sheets/${encodeURIComponent(sheet)}/crews`, {
        name: v.name,
        leadId: v.lead === '' ? null : Number(v.lead),
        by: user,
      }),
    onSuccess: async () => {
      setName('');
      setLead('');
      // a crew is also a pool: the pools change with it
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: crewsKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: poolsKey(sheet) }),
      ]);
    },
  });
  const submitAdd = useSubmitOnce(add);

  if (!user || !sheet) return null;

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitAdd({ name, lead });
  };

  return (
    <section data-testid="crews">
      <h2>Crews</h2>
      <form onSubmit={submit} data-testid="crew-form">
        <input
          data-testid="crew-form-name"
          placeholder="Crew name"
          value={name}
          onChange={(e) => {
            setName(e.target.value);
            add.reset();
          }}
        />
        <select
          data-testid="crew-form-lead"
          value={lead}
          onChange={(e) => {
            setLead(e.target.value);
            add.reset();
          }}
        >
          <option value="">Choose a lead</option>
          {(people.data ?? []).map((p) => (
            <option key={p.id} value={String(p.id)}>
              {p.name}
            </option>
          ))}
        </select>
        <button type="submit" data-testid="crew-form-submit" disabled={add.isPending}>
          Add crew
        </button>
        {add.isError && <span data-testid="crew-form-error">Enter a crew name that is not blank and not already used by a crew or a pool, and choose a lead.</span>}
      </form>
      <ul data-testid="crew-rows">
        {(crews.data ?? []).map((c) => (
          <CrewItem key={c.id} crew={c} />
        ))}
      </ul>
    </section>
  );
}

function CrewItem({ crew }: { crew: CrewRow }) {
  const fig = useFig();
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const people = usePeople();
  const [member, setMember] = useState('');
  const today = useSheetToday();
  const leadPerson = (people.data ?? []).find((p) => p.id === crew.leadId);
  const leadShown = leadPerson ? shownName(leadPerson, today) : crew.lead;

  const add = useMutation({
    mutationFn: (m: string) =>
      postJson<void>(`/api/sheets/${encodeURIComponent(sheet)}/crews/${crew.id}/members`, {
        personId: m === '' ? null : Number(m),
        by: user,
      }),
    onSuccess: async () => {
      setMember('');
      // a crew is also a pool: the pools change with it
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: crewsKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: poolsKey(sheet) }),
      ]);
    },
  });
  const submitAdd = useSubmitOnce(add);

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitAdd(member);
  };

  return (
    <li data-testid={`crew-row-${crew.name}`}>
      <strong data-testid="crew-name">{crew.name}</strong> — lead <span data-testid="crew-lead">{leadShown}</span>, due-total{' '}
      <span data-testid="crew-due-total">{fig(crew.dueTotal)}</span>
      <ul>
        {crew.members.map((m) => (
          <li key={m.personId} data-testid="crew-member-line">
            <span data-testid="crew-member-name">{m.name}</span>
          </li>
        ))}
      </ul>
      <form onSubmit={submit}>
        <select
          data-testid="crew-member-select"
          value={member}
          onChange={(e) => {
            setMember(e.target.value);
            add.reset();
          }}
        >
          <option value="">Choose a person</option>
          {(people.data ?? []).map((p) => (
            <option key={p.id} value={String(p.id)}>
              {p.name}
            </option>
          ))}
        </select>
        <button type="submit" data-testid="crew-member-add" disabled={add.isPending}>
          Add member
        </button>
        {add.isError && <span data-testid="crew-error">Choose a person who is not the crew's lead and not already in the crew.</span>}
      </form>
    </li>
  );
}

export const contribution = HomeMain.fill({ order: 7.86, Component: Crews });
