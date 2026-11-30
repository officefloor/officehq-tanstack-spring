import { useState } from 'react';
import { SheetBody } from '../../slots/defs/sheetBody';
import { nameWithGrade, usePeople } from '../people/people';
import { type Crew, useAddCrew, useAddCrewMember, useCrews } from './crews';
import { Fig } from '../locale/Fig';

/** One crew: its lead, its due-total, its members and the entry to add one. */
function CrewRow({ sheet, crew }: { sheet: string; crew: Crew }) {
  const people = usePeople(sheet);
  const add = useAddCrewMember(sheet, crew.name);
  const [member, setMember] = useState('');
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    add.reset();
  };
  return (
    <li data-testid={`crew-row-${crew.name}`}>
      <strong data-testid="crew-name">{crew.name}</strong> — lead <span data-testid="crew-lead">
        {nameWithGrade(crew.lead, people.data?.find((p) => p.id === crew.leadId)?.grade)}
      </span>,
      due-total <span data-testid="crew-due-total"><Fig>{crew.dueTotal}</Fig></span>
      <ul data-testid="crew-members">
        {crew.members.map((m) => (
          <li key={m.personId} data-testid="crew-member-line">
            <span data-testid="crew-member-name">{m.name}</span>
          </li>
        ))}
      </ul>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          changed();
          if (member === '') {
            setInvalid(true);
            return;
          }
          add.mutate(Number(member), { onSuccess: () => setMember('') });
        }}
      >
        <select
          data-testid="crew-member-select"
          value={member}
          onChange={(e) => {
            setMember(e.target.value);
            changed();
          }}
        >
          <option value="">Choose a person…</option>
          {(people.data ?? []).map((p) => (
            <option key={p.id} value={String(p.id)}>
              {p.name}
            </option>
          ))}
        </select>{' '}
        <button type="submit" data-testid="crew-member-add" disabled={add.isPending}>
          Add member
        </button>
        {(invalid || add.isError) && (
          <p data-testid="crew-error">
            {invalid ? 'Choose a person to add.' : 'Could not add the member: do they lead the crew, or are they already in it?'}
          </p>
        )}
      </form>
    </li>
  );
}

/** The sheet's crews and the form to add one. */
function Crews({ sheet }: { sheet: string }) {
  const crews = useCrews(sheet);
  const people = usePeople(sheet);
  const add = useAddCrew(sheet);
  const [name, setName] = useState('');
  const [lead, setLead] = useState('');
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    add.reset();
  };
  return (
    <section data-testid="crews">
      <h2>Crews</h2>
      <form
        data-testid="crew-form"
        onSubmit={(e) => {
          e.preventDefault();
          changed();
          const value = name.trim();
          if (value === '' || lead === '') {
            setInvalid(true);
            return;
          }
          add.mutate(
            { name: value, leadId: Number(lead) },
            {
              onSuccess: () => {
                setName('');
                setLead('');
              },
            },
          );
        }}
      >
        <input
          data-testid="crew-form-name"
          placeholder="Crew name"
          size={16}
          maxLength={200}
          value={name}
          onChange={(e) => {
            setName(e.target.value);
            changed();
          }}
        />{' '}
        <select
          data-testid="crew-form-lead"
          value={lead}
          onChange={(e) => {
            setLead(e.target.value);
            changed();
          }}
        >
          <option value="">Choose a lead…</option>
          {(people.data ?? []).map((p) => (
            <option key={p.id} value={String(p.id)}>
              {p.name}
            </option>
          ))}
        </select>{' '}
        <button type="submit" data-testid="crew-form-submit" disabled={add.isPending}>
          Add crew
        </button>
        {(invalid || add.isError) && (
          <p data-testid="crew-form-error">
            {invalid ? 'A crew needs a name and a lead.' : 'Could not add the crew: is there a crew or pool by that name already?'}
          </p>
        )}
      </form>
      {crews.isError && <p data-testid="crews-error">Could not load the crews.</p>}
      <ul data-testid="crews-list">
        {(crews.data ?? []).map((c) => (
          <CrewRow key={c.name} sheet={sheet} crew={c} />
        ))}
      </ul>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 5.95, Component: Crews });
