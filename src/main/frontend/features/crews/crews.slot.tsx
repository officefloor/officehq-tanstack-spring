import { useState, type FormEvent } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetView } from '../../slots/defs/sheetView';
import { usePeople } from '../people/usePeople';
import { useDueTotals } from '../rates/rates.slot';
import { money } from '../rates/useRates';
import { Fig } from '../locale/Fig';
import { useAddCrew, useAddCrewMember, useCrews, type Crew } from './useCrews';

/** A crew's due-total in hundredths: its lead's and its members' due-totals as their rows show them, added up, n/a skipped. */
export function useCrewDueTotal(sheetId: string): (crew: Crew) => bigint {
  const dueOf = useDueTotals(sheetId);
  return (crew) =>
    [crew.lead, ...crew.members].reduce((sum, p) => sum + (p === null ? 0n : (dueOf(p.id) ?? 0n)), 0n);
}

/** One crew: its lead, its due-total, its members and the entry adding one. */
function CrewRow({ sheetId, crew }: { sheetId: string; crew: Crew }) {
  const people = usePeople(sheetId).data ?? [];
  const dueTotal = useCrewDueTotal(sheetId)(crew);
  const add = useAddCrewMember(sheetId, crew.id);
  const submitOnce = useSubmitOnce(add);
  const [member, setMember] = useState('');
  const leadGrade = crew.lead === null ? undefined : people.find((p) => p.id === crew.lead!.id)?.grade;
  const leadLabel = crew.lead === null ? '' : leadGrade ? `${crew.lead.name} (${leadGrade})` : crew.lead.name;

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitOnce(member === '' ? null : Number(member), { onSuccess: () => setMember('') });
  };

  return (
    <li data-testid={`crew-row-${crew.name}`}>
      <strong data-testid="crew-name">{crew.name}</strong> — lead{' '}
      <span data-testid="crew-lead">{leadLabel}</span>, due-total{' '}
      <span data-testid="crew-due-total"><Fig v={money(dueTotal)} /></span>
      <ul>
        {crew.members.map((m) => (
          <li key={m.id} data-testid="crew-member-line">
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
          <p role="alert" data-testid="crew-error">
            Choose a person who is not the crew's lead and not already in the crew.
          </p>
        )}
      </form>
    </li>
  );
}

/** The sheet's crews and the form that adds one. */
function Crews({ sheetId }: { sheetId: string }) {
  const crews = useCrews(sheetId).data ?? [];
  const people = usePeople(sheetId).data ?? [];
  const add = useAddCrew(sheetId);
  const submitOnce = useSubmitOnce(add);
  const [name, setName] = useState('');
  const [lead, setLead] = useState('');

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitOnce({ name, leadId: lead === '' ? null : Number(lead) }, { onSuccess: () => setName('') });
  };

  return (
    <section data-testid="crews">
      <h2>Crews</h2>
      <form data-testid="crew-form" onSubmit={submit}>
        <label>
          Name{' '}
          <input
            data-testid="crew-form-name"
            value={name}
            onChange={(e) => {
              setName(e.target.value);
              add.reset();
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
              add.reset();
            }}
          >
            <option value="">Choose the lead</option>
            {people.map((p) => (
              <option key={p.id} value={String(p.id)}>
                {p.name}
              </option>
            ))}
          </select>
        </label>{' '}
        <button type="submit" data-testid="crew-form-submit" disabled={add.isPending}>
          Add crew
        </button>
        {add.isError && (
          <p role="alert" data-testid="crew-form-error">
            Enter a crew name that is not blank and not already used, and choose its lead.
          </p>
        )}
      </form>
      <ul data-testid="crew-list">
        {crews.map((c) => (
          <CrewRow key={c.id} sheetId={sheetId} crew={c} />
        ))}
      </ul>
    </section>
  );
}

export const contribution = SheetView.fill({ order: 6.9, Component: Crews });
