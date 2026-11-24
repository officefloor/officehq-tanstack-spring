import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HttpError } from '../../api/http';
import { HomeMain } from '../../slots/defs/homeMain';
import { asNumber, useSearchParam } from '../../url/useSearchParam';
import { useCurrentUser } from '../session/session';
import { useSheetToday } from '../sheet/sheet';
import { GRADES, addPerson, peopleKey, updatePerson, usePeople } from './people';
import type { Person, PersonInput } from './people';
import { claimed, useClaims } from '../claims/claims';
import { PersonClaims } from '../claims/PersonClaims';
import { dueCents, rateOn, showDue, useRates } from '../rates/rates';

const EMPTY: PersonInput = { name: '', grade: 'A' };

// The people on the sheet: one form adds a person, or, with a person's editor open, saves their
// changes. The list shows everyone in the order they were added.
function People({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const people = usePeople(sheetId);
  const claims = useClaims(sheetId);
  const rates = useRates(sheetId).data;
  const today = useSheetToday();
  const [editingId, setEditingId] = useSearchParam('editPerson', asNumber);
  const [form, setForm] = useState<PersonInput>(EMPTY);

  const save = useMutation({
    mutationFn: (p: PersonInput) =>
      editingId !== undefined ? updatePerson(sheetId, editingId, p, user) : addPerson(sheetId, p, user),
    onSuccess: async () => {
      setForm(EMPTY);
      setEditingId(undefined);
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
  });

  const change = (patch: Partial<PersonInput>) => {
    setForm((f) => ({ ...f, ...patch }));
    save.reset();
  };

  const openEditor = (p: Person) => {
    save.reset();
    setForm({ name: p.name, grade: p.grade });
    setEditingId(p.id);
  };

  const cancel = () => {
    save.reset();
    setForm(EMPTY);
    setEditingId(undefined);
  };

  return (
    <section data-testid="people">
      <h2>People</h2>
      <form
        data-testid="person-form"
        onSubmit={(e) => {
          e.preventDefault();
          save.reset();
          // The server refuses a blank name (400) or a name already in use on the sheet (409),
          // either of which shows the form's error.
          save.mutate(form);
        }}
      >
        <label>
          Name{' '}
          <input data-testid="person-form-name" value={form.name} onChange={(e) => change({ name: e.target.value })} />
        </label>{' '}
        <label>
          Grade{' '}
          <select data-testid="person-form-grade" value={form.grade} onChange={(e) => change({ grade: e.target.value })}>
            {GRADES.map((g) => (
              <option key={g} value={g}>
                {g}
              </option>
            ))}
          </select>
        </label>{' '}
        <button type="submit" data-testid="person-form-submit" disabled={save.isPending}>
          {editingId !== undefined ? 'Save' : 'Add person'}
        </button>
        {editingId !== undefined && (
          <button type="button" data-testid="person-form-cancel" onClick={cancel}>
            Cancel
          </button>
        )}
        {save.isError && (
          <span data-testid="person-form-error" role="alert">
            {save.error instanceof HttpError && save.error.status === 409
              ? 'That name is already in use on this sheet.'
              : 'A person needs a name and a grade of A, B or C.'}
          </span>
        )}
      </form>
      <table data-testid="people-list">
        <thead>
          <tr>
            <th>Name</th>
            <th>Grade</th>
            <th>Claimed</th>
            <th>Due total</th>
            <th />
            <th>Claims</th>
          </tr>
        </thead>
        <tbody>
          {(people.data ?? []).map((p) => {
            const own = (claims.data ?? []).filter((c) => c.personId === p.id);
            // The due-total is the claimed sum at the grade's rate in force on the sheet's today.
            const rate = rateOn(rates, p.grade, today);
            return (
            <tr key={p.id} data-testid={`person-row-${p.id}`}>
              <td data-testid="person-name" style={{ whiteSpace: 'pre' }}>{p.name}</td>
              <td data-testid="person-grade">{p.grade}</td>
              <td data-testid="person-claimed">{claimed(own)}</td>
              <td data-testid="person-due-total">{showDue(dueCents(claimed(own), rate))}</td>
              <td>
                <button type="button" data-testid={`person-edit-${p.id}`} onClick={() => openEditor(p)}>
                  Edit
                </button>
              </td>
              <td>
                <PersonClaims sheetId={sheetId} personId={p.id} claims={own} rates={rates} grade={p.grade} />
              </td>
            </tr>
            );
          })}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 10, Component: People });
