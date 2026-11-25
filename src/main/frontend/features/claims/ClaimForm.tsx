import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson, putJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { claimsKey, tagsKey } from './useClaims';
import type { Claim } from './useClaims';
import { useTemplates } from '../templates/useTemplates';

/**
 * A person's claim form: adds a claim to them, or — given `editing` — saves that claim's changes.
 * Opening a claim's editor fills the form with its values (the form is keyed by what it edits).
 * A blank date takes the sheet's entry date when one is set, else its today.
 */
export function ClaimForm({ sheetId, user, personId, editing, onDone }: {
  sheetId: string;
  user: string;
  personId: number;
  editing?: Claim;
  onDone: () => void;
}) {
  const [amount, setAmount] = useState(editing?.amount ?? '');
  const [date, setDate] = useState(editing?.date ?? '');
  const [note, setNote] = useState(editing?.note ?? '');
  const [corrects, setCorrects] = useState(editing?.corrects != null ? String(editing.corrects) : '');
  const [ref, setRef] = useState(editing?.ref ?? '');
  const [tags, setTags] = useState(editing?.tags?.join(', ') ?? '');
  const queryClient = useQueryClient();
  const sheet = `/api/sheets/${encodeURIComponent(sheetId)}`;
  const [save, submit] = useSubmitOnce({
    mutationFn: (body: { amount: string; date: string | null; note: string; corrects: string | null; ref: string | null; tags: string; user: string }) =>
      editing
        ? putJson<Claim>(`${sheet}/claims/${editing.id}`, body)
        : postJson<Claim>(`${sheet}/people/${personId}/claims`, body),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: tagsKey(sheetId) }),
      ]);
      if (editing) {
        onDone();
      } else {
        setAmount('');
        setDate('');
        setNote('');
        setCorrects('');
        setRef('');
        setTags('');
      }
    },
  });
  // A claim from a template: a DRAFT with the template's amount and note as they are now, dated
  // like a claim with no date, refused by every rule of this form (with this form's error).
  const templates = useTemplates(sheetId).data ?? [];
  const [template, setTemplate] = useState('');
  const [fromTemplate, submitFromTemplate] = useSubmitOnce({
    mutationFn: (body: { template: string; user: string }) =>
      postJson<Claim>(`${sheet}/people/${personId}/claims/from-template`, body),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  const field = (set: (v: string) => void) => (e: React.ChangeEvent<HTMLInputElement>) => {
    set(e.target.value);
    save.reset();
    fromTemplate.reset();
  };

  return (
    <form
      data-testid="claim-form"
      onSubmit={(e) => {
        e.preventDefault();
        fromTemplate.reset();
        // An amount that is missing or with more than two decimals is refused (400) by the server,
        // as is a negative amount (a correction) that does not name, by number, a SETTLED claim of
        // the same person (422); the form then shows its error.
        submit({ amount: amount.trim(), date: date.trim() || null, note, corrects: corrects.trim() || null, ref: ref.trim() || null, tags, user });
      }}
    >
      <input data-testid="claim-form-amount" placeholder="Amount" inputMode="decimal" value={amount} onChange={field(setAmount)} />{' '}
      <input type="date" data-testid="claim-form-date" value={date} onChange={field(setDate)} />{' '}
      <input data-testid="claim-form-note" placeholder="Note" value={note} onChange={field(setNote)} />{' '}
      <input data-testid="claim-form-corrects" placeholder="Corrects #" value={corrects} onChange={field(setCorrects)} />{' '}
      <input data-testid="claim-form-ref" placeholder="Reference" value={ref} onChange={field(setRef)} />{' '}
      <input data-testid="claim-form-tags" placeholder="Tags (comma separated)" value={tags} onChange={field(setTags)} />{' '}
      <button type="submit" data-testid="claim-form-submit" disabled={save.isPending}>
        {editing ? 'Save claim' : 'Add claim'}
      </button>
      {!editing && (
        <>
          {' '}
          <select
            data-testid="claim-template-select"
            aria-label="Claim template"
            value={template}
            onChange={(e) => {
              setTemplate(e.target.value);
              save.reset();
              fromTemplate.reset();
            }}
          >
            <option value="">(template)</option>
            {templates.map((t) => (
              <option key={t.id} value={t.name}>{t.name}</option>
            ))}
          </select>{' '}
          <button
            type="button"
            data-testid="claim-template-add"
            disabled={fromTemplate.isPending}
            onClick={() => {
              save.reset();
              submitFromTemplate({ template, user });
            }}
          >
            Add from template
          </button>
        </>
      )}
      {(save.isError || fromTemplate.isError) && (
        <p role="alert" data-testid="claim-form-error">
          {save.error instanceof HttpError && save.error.status === 423
            ? 'Another user is editing this claim: it is locked until they save or cancel.'
            : save.error instanceof HttpError && save.error.status === 409 && !editing
            ? 'That reference is already used by another claim on this sheet.'
            : <>A claim needs an amount with at most two decimals, and a valid date outside any closed
          period and not after the person's retirement date. A negative amount is a correction: it
          must name the number of a SETTLED claim of the same person it corrects. A reference must not already be used on the sheet.{editing && ' Only a DRAFT claim can be edited.'}</>}
        </p>
      )}
    </form>
  );
}
