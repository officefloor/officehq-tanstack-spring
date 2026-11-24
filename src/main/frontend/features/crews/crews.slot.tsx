import { Fig } from '../locale/locale';
import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { useSubmitOnce } from '../../api/once';
import { useCurrentUser } from '../session/session';
import { nameWithGrade, usePeople, type Person } from '../people/people';
import { useSheetToday } from '../sheet/sheet';
import { usePeopleDue } from '../people/due';
import { fromCents } from '../rates/rates';
import { poolsKey } from '../pools/pools';
import { addCrew, addCrewMember, crewDueCents, crewsKey, useCrews, type Crew } from './crews';

// One crew's row: its lead, its due-total, its members, and a person select to add a member. A
// refused add shows the error on the crew.
function CrewRow({ sheetId, crew, people, due }: { sheetId: string; crew: Crew; people: Person[]; due: bigint }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const submitOnce = useSubmitOnce();
  const [member, setMember] = useState('');
  const today = useSheetToday();
  const leadPerson = crew.lead ? people.find((p) => p.id === crew.lead?.id) : undefined;

  const add = useMutation({
    mutationFn: (personId: string) => addCrewMember(sheetId, crew.id, personId === '' ? null : Number(personId), user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: crewsKey(sheetId) });
      // A crew is also a pool: its pool shows the new crew or member.
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
    },
  });

  return (
    <li data-testid={`crew-row-${crew.name}`}>
      <strong data-testid="crew-name">{crew.name}</strong>{' '}
      lead <span data-testid="crew-lead">{leadPerson ? nameWithGrade(leadPerson, today) : (crew.lead?.name ?? '')}</span>{' '}
      due-total <span data-testid="crew-due-total"><Fig v={fromCents(due)} /></span>
      <ul>
        {crew.members.map((m) => (
          <li key={m.id} data-testid="crew-member-line">
            <span data-testid="crew-member-name">{m.name}</span>
          </li>
        ))}
      </ul>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            add.reset();
            return add.mutateAsync(member);
          });
        }}
      >
        <select
          data-testid="crew-member-select"
          value={member}
          onChange={(e) => {
            setMember(e.target.value);
            add.reset();
          }}
        >
          <option value="">(member)</option>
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
          <span data-testid="crew-error" role="alert">
            Choose a person who is not the crew's lead and not already in the crew.
          </span>
        )}
      </form>
    </li>
  );
}

// The sheet's crews: a name and a lead to add one, and each crew's row.
function Crews({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const crews = useCrews(sheetId).data ?? [];
  const people = usePeople(sheetId).data ?? [];
  const { dueById } = usePeopleDue(sheetId);
  const [name, setName] = useState('');
  const [lead, setLead] = useState('');
  const submitOnce = useSubmitOnce();

  const save = useMutation({
    mutationFn: (v: { name: string; lead: string }) => addCrew(sheetId, v.name, v.lead === '' ? null : Number(v.lead), user),
    onSuccess: async () => {
      setName('');
      await queryClient.invalidateQueries({ queryKey: crewsKey(sheetId) });
      // A crew is also a pool: its pool shows the new crew or member.
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
    },
  });

  return (
    <section data-testid="crews">
      <h2>Crews</h2>
      <form
        data-testid="crew-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            save.reset();
            return save.mutateAsync({ name, lead });
          });
        }}
      >
        <label>
          Name{' '}
          <input
            data-testid="crew-form-name"
            type="text"
            value={name}
            onChange={(e) => {
              setName(e.target.value);
              save.reset();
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
              save.reset();
            }}
          >
            <option value="">(lead)</option>
            {people.map((p) => (
              <option key={p.id} value={String(p.id)}>
                {p.name}
              </option>
            ))}
          </select>
        </label>{' '}
        <button type="submit" data-testid="crew-form-submit" disabled={save.isPending}>
          Add crew
        </button>
        {save.isError && (
          <span data-testid="crew-form-error" role="alert">
            A crew needs a name not blank or already taken by a crew or a pool, and a lead.
          </span>
        )}
      </form>
      <ul data-testid="crew-list">
        {crews.map((c) => (
          <CrewRow key={c.id} sheetId={sheetId} crew={c} people={people} due={crewDueCents(c, dueById)} />
        ))}
      </ul>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 9.8, Component: Crews });
