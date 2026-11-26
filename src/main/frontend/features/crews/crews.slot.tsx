import { useFigure } from '../locale/useLocale';
import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';
import { nameWithGrade, usePeople } from '../people/usePeople';
import { poolsKey } from '../pools/usePools';
import { crewDueTotalOf } from './crewDueTotal';
import { useClaims } from '../claims/useClaims';
import { showHundredths, useRates } from '../rates/useRates';
import { useFloor, useLate } from '../settings/useSettings';
import { useSheetToday } from '../sheet/useSheet';
import type { Crew } from './useCrews';
import { crewsKey, useCrews } from './useCrews';

/** A crew's due-total in hundredths ({@link crewDueTotalOf}). */
function useCrewDueTotal(sheetId: string, crew: Crew): bigint {
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const rates = useRates(sheetId).data;
  const today = useSheetToday(sheetId);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, today);
  return crewDueTotalOf(crew, people, claims, rates, today, floor, late);
}

/**
 * One crew's row: its lead, its members, its due-total, and the entry that adds a member. The lead, a
 * person already in the crew, or a user who may not edit is refused with the crew's error, which goes as
 * soon as the entry is changed or submitted again.
 */
function CrewRow({ sheetId, user, crew }: { sheetId: string; user: string; crew: Crew }) {
  const fig = useFigure();
  const people = usePeople(sheetId).data ?? [];
  const dueTotal = useCrewDueTotal(sheetId, crew);
  const today = useSheetToday(sheetId);
  const leadPerson = people.find((p) => p.id === crew.lead.id);
  const leadShown = leadPerson ? nameWithGrade(leadPerson, today) : crew.lead.name;
  const queryClient = useQueryClient();
  const [chosen, setChosen] = useState('');
  const [add, submit] = useSubmitOnce({
    mutationFn: (body: { personId: number | null; user: string }) =>
      postJson(`/api/sheets/${encodeURIComponent(sheetId)}/crews/${encodeURIComponent(crew.name)}/members`, body),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: crewsKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) }),
      ]);
      setChosen('');
    },
  });

  return (
    <tr data-testid={`crew-row-${crew.name}`}>
      <td data-testid="crew-name">{crew.name}</td>
      <td data-testid="crew-lead">{leadShown}</td>
      <td>
        <ul>
          {crew.members.map((m) => (
            <li key={m.id} data-testid="crew-member-line">
              {m.name}
            </li>
          ))}
        </ul>
      </td>
      <td data-testid="crew-due-total">{fig(showHundredths(dueTotal))}</td>
      <td>
        <select
          data-testid="crew-member-select"
          aria-label={`Member for ${crew.name}`}
          value={chosen}
          onChange={(e) => {
            add.reset();
            setChosen(e.target.value);
          }}
        >
          <option value="">Choose a person</option>
          {people.map((p) => (
            <option key={p.id} value={String(p.id)}>
              {p.name}
            </option>
          ))}
        </select>{' '}
        <button
          type="button"
          data-testid="crew-member-add"
          disabled={add.isPending}
          onClick={() => submit({ personId: chosen === '' ? null : Number(chosen), user })}
        >
          Add member
        </button>
        {add.isError && (
          <span role="alert" data-testid="crew-error">
            {' '}
            The member could not be added: choose a person who is neither the crew's lead nor already in it.
          </span>
        )}
      </td>
    </tr>
  );
}

/**
 * The sheet's crews (one row each, in the order added) and the form that adds one: a name and a lead
 * chosen from the people. A blank name, one already on the sheet (after trimming), no lead, or a user who
 * may not edit is refused with the form's error, which goes as soon as the form is changed or submitted again.
 */
function Crews({ sheetId, user }: { sheetId: string; user: string }) {
  const list = useCrews(sheetId);
  const people = usePeople(sheetId).data ?? [];
  const [name, setName] = useState('');
  const [lead, setLead] = useState('');
  const queryClient = useQueryClient();
  const [save, submit] = useSubmitOnce({
    mutationFn: (body: { name: string; leadId: number | null; user: string }) =>
      postJson<Crew>(`/api/sheets/${encodeURIComponent(sheetId)}/crews`, body),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: crewsKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) }),
      ]);
      setName('');
      setLead('');
    },
  });

  return (
    <section>
      <h2>Crews</h2>
      <table>
        <thead>
          <tr>
            <th>Crew</th>
            <th>Lead</th>
            <th>Members</th>
            <th>Due total</th>
            <th />
          </tr>
        </thead>
        <tbody>
          {(list.data ?? []).map((c) => (
            <CrewRow key={c.id} sheetId={sheetId} user={user} crew={c} />
          ))}
        </tbody>
      </table>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          submit({ name: name.trim(), leadId: lead === '' ? null : Number(lead), user });
        }}
      >
        <input
          data-testid="crew-form-name"
          aria-label="Crew name"
          placeholder="Crew name"
          value={name}
          onChange={(e) => {
            setName(e.target.value);
            save.reset();
          }}
        />{' '}
        <select
          data-testid="crew-form-lead"
          aria-label="Crew lead"
          value={lead}
          onChange={(e) => {
            setLead(e.target.value);
            save.reset();
          }}
        >
          <option value="">Choose a lead</option>
          {people.map((p) => (
            <option key={p.id} value={String(p.id)}>
              {p.name}
            </option>
          ))}
        </select>{' '}
        <button type="submit" data-testid="crew-form-submit" disabled={save.isPending}>
          Add crew
        </button>
        {save.isError && (
          <span role="alert" data-testid="crew-form-error">
            {' '}
            The crew could not be added: it needs a name not already on the sheet as a crew or a pool, and a lead.
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 9.65, Component: Crews });
