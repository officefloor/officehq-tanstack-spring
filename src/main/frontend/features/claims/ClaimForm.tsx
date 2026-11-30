import { useState } from 'react';
import { HttpError } from '../../api/http';
import { useClaimFromTemplate, useClaimTemplates } from '../templates/templates';
import { CLAIM_NUMBER, type Claim, DATE, SIGNED_AMOUNT, useSaveClaim } from './claims';

/** A person's claim form: adds a claim, or, when `editing` is given, saves that claim's editor. A saved
 *  editor releases the claim's lock, so the claims re-read after the save closes it. */
export function ClaimForm({
  sheet,
  personId,
  editing,
}: {
  sheet: string;
  personId: number;
  editing?: Claim;
}) {
  const save = useSaveClaim(sheet, personId);
  const [amount, setAmount] = useState(editing?.amount ?? '');
  const [date, setDate] = useState(editing?.date ?? '');
  const [note, setNote] = useState(editing?.note ?? '');
  const [corrects, setCorrects] = useState(editing?.corrects == null ? '' : String(editing.corrects));
  const [ref, setRef] = useState(editing?.ref ?? '');
  const [tags, setTags] = useState((editing?.tags ?? []).join(', '));
  const [invalid, setInvalid] = useState(false);
  // a DRAFT claim from one of the sheet's templates, by the same rules (and the same error) as the form
  const templates = useClaimTemplates(sheet);
  const fromTemplate = useClaimFromTemplate(sheet, personId);
  const [template, setTemplate] = useState('');
  const [noTemplate, setNoTemplate] = useState(false);
  const changed = () => {
    setInvalid(false);
    setNoTemplate(false);
    save.reset();
    fromTemplate.reset();
  };
  const error = save.error ?? fromTemplate.error;
  return (
    <form
      data-testid="claim-form"
      onSubmit={(e) => {
        e.preventDefault();
        changed();
        const f = { amount: amount.trim(), date: date.trim(), note, corrects: corrects.trim(), ref: ref.trim(), tags };
        if (!SIGNED_AMOUNT.test(f.amount) || !DATE.test(f.date) || !CLAIM_NUMBER.test(f.corrects)) {
          setInvalid(true);
          return;
        }
        save.mutate(
          { id: editing?.id, ...f },
          {
            onSuccess: () => {
              if (!editing) {
                setAmount('');
                setDate('');
                setNote('');
                setCorrects('');
                setRef('');
                setTags('');
              }
            },
          },
        );
      }}
    >
      <input
        data-testid="claim-form-amount"
        placeholder="Amount"
        size={8}
        value={amount}
        onChange={(e) => {
          setAmount(e.target.value);
          changed();
        }}
      />{' '}
      <input
        data-testid="claim-form-date"
        placeholder="YYYY-MM-DD (today)"
        size={12}
        value={date}
        onChange={(e) => {
          setDate(e.target.value);
          changed();
        }}
      />{' '}
      <input
        data-testid="claim-form-note"
        placeholder="Note"
        value={note}
        onChange={(e) => {
          setNote(e.target.value);
          changed();
        }}
      />{' '}
      <input
        data-testid="claim-form-corrects"
        placeholder="Corrects no."
        size={6}
        value={corrects}
        onChange={(e) => {
          setCorrects(e.target.value);
          changed();
        }}
      />{' '}
      <input
        data-testid="claim-form-ref"
        placeholder="Reference"
        size={10}
        maxLength={200}
        value={ref}
        onChange={(e) => {
          setRef(e.target.value);
          changed();
        }}
      />{' '}
      <input
        data-testid="claim-form-tags"
        placeholder="Tags (comma separated)"
        size={14}
        maxLength={1000}
        value={tags}
        onChange={(e) => {
          setTags(e.target.value);
          changed();
        }}
      />{' '}
      <button type="submit" data-testid="claim-form-submit" disabled={save.isPending}>
        {editing ? 'Save claim' : 'Add claim'}
      </button>
      <select
        data-testid="claim-template-select"
        value={template}
        onChange={(e) => {
          setTemplate(e.target.value);
          changed();
        }}
      >
        <option value="">Template…</option>
        {(templates.data ?? []).map((t) => (
          <option key={t.name} value={t.name}>
            {t.name}
          </option>
        ))}
      </select>{' '}
      <button
        type="button"
        data-testid="claim-template-add"
        disabled={fromTemplate.isPending}
        onClick={() => {
          changed();
          if (template === '') {
            setNoTemplate(true);
            return;
          }
          fromTemplate.mutate(template);
        }}
      >
        Add from template
      </button>
      {(invalid || noTemplate || save.isError || fromTemplate.isError) && (
        <p data-testid="claim-form-error">
          {noTemplate
            ? 'Choose a template to add a claim from.'
            : invalid
            ? 'An amount with up to two decimals is required; a date is YYYY-MM-DD; a corrected claim is given by its number.'
              : error instanceof HttpError && error.status === 400 && (editing?.lines ?? []).length > 0
                ? 'The claim has lines: its amount is its lines added up and cannot be typed.'
              : error instanceof HttpError && error.status === 400
                ? 'A negative amount is a correction: it must name, by number, a SETTLED claim of the same person (and only a correction names one).'
            : error instanceof HttpError && error.status === 423
              ? 'A claim whose due-by is inside a closed period cannot be added or changed.'
              : error instanceof HttpError && error.status === 422
                ? 'The person is retired; a claim cannot be dated after their retirement date.'
              : error instanceof HttpError && error.status === 409
                ? 'Only a DRAFT claim can be edited (to change it, void it and add a new one), and a reference may be used only once on the sheet.'
              : error instanceof HttpError && error.status === 404
                ? 'There is no such template (or person) on the sheet.'
                : 'Could not save the claim.'}
        </p>
      )}
    </form>
  );
}
