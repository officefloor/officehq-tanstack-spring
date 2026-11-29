import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';
import { shownName, usePeople } from '../people/people';
import { usePersonDues } from '../rates/due.slot';
import { format } from '../rates/rates';
import { useFigures } from '../locale/locale';
import { poolsKey, usePools } from '../pools/pools';
import { crewDue, crewsKey, useCrews, type Crew } from './crews';

// One crew's row: its lead, its due-total, its members, and the entry that adds a member (a person on the sheet, not
// the lead and not already in the crew).
function CrewRow({ sheet, crew, dues }: { sheet: string; crew: Crew; dues: Map<number, bigint | undefined> }) {
  const fig = useFigures();
  const qc = useQueryClient();
  const people = usePeople(sheet);
  const [personId, setPersonId] = useState('');
  const submitOnce = useSubmitOnce();
  const leadPerson = crew.lead ? (people.data ?? []).find((p) => p.id === crew.lead!.id) : undefined;
  const leadShown = crew.lead === null ? '' : leadPerson ? shownName(leadPerson) : crew.lead.name;

  const add = useMutation({
    mutationFn: (id: string) => {
      const n = Number(id);
      if (id === '' || crew.lead?.id === n || crew.members.some((m) => m.id === n)) {
        return Promise.reject(new Error('crew member'));
      }
      return postJson(`/api/sheets/${encodeURIComponent(sheet)}/crews/members`, { crew: crew.name, personId: n });
    },
    onSuccess: async () => {
      setPersonId('');
      await qc.invalidateQueries({ queryKey: crewsKey(sheet) });
      // a crew is also a pool: its members and shares show among the pools
      await qc.invalidateQueries({ queryKey: poolsKey(sheet) });
    },
  });

  return (
    <li data-testid={`crew-row-${crew.name}`}>
      <strong data-testid="crew-name">{crew.name}</strong>{' '}
      Lead: <span data-testid="crew-lead">{leadShown}</span>{' '}
      Due total: <span data-testid="crew-due-total">{fig(format(crewDue(crew, dues)))}</span>
      <ul>
        {crew.members.map((m) => (
          <li key={m.id} data-testid="crew-member-line">
            {m.name}
          </li>
        ))}
      </ul>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            add.reset();
            return add.mutateAsync(personId);
          });
        }}
      >
        <select
          data-testid="crew-member-select"
          value={personId}
          onChange={(e) => {
            setPersonId(e.target.value);
            add.reset();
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
        {add.isError && (
          <span data-testid="crew-error" role="alert">
            {' '}Choose a person who is not the crew's lead and not already in the crew.
          </span>
        )}
      </form>
    </li>
  );
}

// The sheet's crews, in the order they were added, and the form that adds one (a name, trimmed, not blank and not
// already on the sheet as a crew or a pool; and a lead chosen from the people).
function Crews({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const crews = useCrews(sheet);
  const people = usePeople(sheet);
  const dues = usePersonDues(sheet);
  const pools = usePools(sheet);
  const [name, setName] = useState('');
  const [leadId, setLeadId] = useState('');
  const submitOnce = useSubmitOnce();

  const add = useMutation({
    mutationFn: ({ n, lead }: { n: string; lead: string }) => {
      if (n === '' || lead === '' || (crews.data ?? []).some((c) => c.name === n)
          || (pools.data ?? []).some((p) => p.name === n)) {
        return Promise.reject(new Error('crew'));
      }
      return postJson(`/api/sheets/${encodeURIComponent(sheet)}/crews`, { name: n, leadId: Number(lead) });
    },
    onSuccess: async () => {
      setName('');
      setLeadId('');
      await qc.invalidateQueries({ queryKey: crewsKey(sheet) });
      // a crew is also a pool: its members and shares show among the pools
      await qc.invalidateQueries({ queryKey: poolsKey(sheet) });
    },
  });

  return (
    <section data-testid="crews">
      <h2>Crews</h2>
      <ul data-testid="crew-list">
        {(crews.data ?? []).map((c) => (
          <CrewRow key={c.id} sheet={sheet} crew={c} dues={dues} />
        ))}
      </ul>
      <form
        data-testid="crew-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            add.reset();
            return add.mutateAsync({ n: name.trim(), lead: leadId });
          });
        }}
      >
        <input
          data-testid="crew-form-name"
          placeholder="Crew name"
          value={name}
          onChange={(e) => {
            setName(e.target.value);
            add.reset();
          }}
        />{' '}
        <select
          data-testid="crew-form-lead"
          value={leadId}
          onChange={(e) => {
            setLeadId(e.target.value);
            add.reset();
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
        {add.isError && (
          <span data-testid="crew-form-error" role="alert">
            {' '}Enter a crew name that is not blank and not already on the sheet, and choose a lead.
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = HomePage.fill({ order: 21.7, Component: Crews });
