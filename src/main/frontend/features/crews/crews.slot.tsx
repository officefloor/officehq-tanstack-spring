import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { SheetBody } from '../../slots/defs/sheetBody';
import { nameWithGrade, usePeople, type PersonView } from '../people/usePeople';
import { crewsKey, useCrews, type CrewView } from './useCrews';
import { poolsKey } from '../pools/usePools';

// The crew's lead as the screen shows names: with the grade in force on the sheet's today.
function leadShown(crew: CrewView, people: PersonView[]): string {
  const lead = people.find((p) => p.id === crew.leadId);
  return lead ? nameWithGrade(lead) : crew.lead;
}

// One crew's row: its lead, members and due-total, and an entry that adds a member. The crew's lead, or a
// person already in the crew, is refused, shown on the crew.
function CrewRow({ sheetId, user, crew, people }: { sheetId: string; user: string; crew: CrewView; people: PersonView[] }) {
  const [member, setMember] = useState('');
  const queryClient = useQueryClient();

  const add = useSingleFlightMutation({
    mutationFn: (m: string) => {
      if (m === '') return Promise.reject(new Error('no member'));
      const personId = Number(m);
      if (personId === crew.leadId) return Promise.reject(new Error('the lead'));
      if (crew.members.some((x) => x.personId === personId)) return Promise.reject(new Error('already in crew'));
      return postJson<CrewView>(
        `/api/sheets/${encodeURIComponent(sheetId)}/crews/${encodeURIComponent(crew.name)}/members`,
        { personId, user },
      );
    },
    onSuccess: async () => {
      setMember('');
      await queryClient.invalidateQueries({ queryKey: crewsKey(sheetId) });
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
    },
  });

  return (
    <tr data-testid={`crew-row-${crew.name}`}>
      <td data-testid="crew-name">{crew.name}</td>
      <td data-testid="crew-lead">{leadShown(crew, people)}</td>
      <td>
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
            add.reset();
            add.mutate(member);
          }}
        >
          <select
            data-testid="crew-member-select"
            aria-label={`Member to add to ${crew.name}`}
            value={member}
            onChange={(e) => {
              setMember(e.target.value);
              add.reset();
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
          {add.isError && (
            <span role="alert" data-testid="crew-error">
              {' '}A member is a person who is neither the crew's lead nor already in it.
            </span>
          )}
        </form>
      </td>
      <td data-testid="crew-due-total">{crew.dueTotal}</td>
    </tr>
  );
}

type CrewFields = { name: string; lead: string };
const EMPTY: CrewFields = { name: '', lead: '' };

// The sheet's crews and a form that adds one with its lead. A blank name, or one the sheet already has (after
// trimming), or no lead, is refused, shown beside the form.
function Crews({ sheetId, user }: { sheetId: string; user: string }) {
  const crews = useCrews(sheetId);
  const people = usePeople(sheetId);
  const [fields, setFields] = useState<CrewFields>(EMPTY);
  const queryClient = useQueryClient();

  const add = useSingleFlightMutation({
    mutationFn: (f: CrewFields) => {
      const name = f.name.trim();
      if (name === '') return Promise.reject(new Error('blank name'));
      if (f.lead === '') return Promise.reject(new Error('no lead'));
      return postJson<CrewView>(`/api/sheets/${encodeURIComponent(sheetId)}/crews`, {
        name,
        leadId: Number(f.lead),
        user,
      });
    },
    onSuccess: async () => {
      setFields(EMPTY);
      await queryClient.invalidateQueries({ queryKey: crewsKey(sheetId) });
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
    },
  });

  const change = (f: Partial<CrewFields>) => {
    setFields((prev) => ({ ...prev, ...f }));
    add.reset();
  };

  return (
    <section data-testid="crews-panel">
      <h2>Crews</h2>
      <table>
        <thead>
          <tr>
            <th>Name</th>
            <th>Lead</th>
            <th>Members</th>
            <th>Due-total</th>
          </tr>
        </thead>
        <tbody>
          {(crews.data ?? []).map((c) => (
            <CrewRow key={c.id} sheetId={sheetId} user={user} crew={c} people={people.data ?? []} />
          ))}
        </tbody>
      </table>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          add.reset();
          add.mutate(fields);
        }}
      >
        <input
          data-testid="crew-form-name"
          aria-label="Crew name"
          placeholder="Name"
          value={fields.name}
          onChange={(e) => change({ name: e.target.value })}
        />{' '}
        <select
          data-testid="crew-form-lead"
          aria-label="Crew lead"
          value={fields.lead}
          onChange={(e) => change({ lead: e.target.value })}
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
          <span role="alert" data-testid="crew-form-error">
            {' '}A crew needs a name the sheet does not already have, and a lead.
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 7.85, Component: Crews });
