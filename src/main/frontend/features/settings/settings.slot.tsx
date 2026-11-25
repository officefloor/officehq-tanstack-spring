import { useRef, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { putJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';
import { settingsKey, useSettings } from './useSettings';
import type { Settings } from './useSettings';

type GradeKey = 'terms-A' | 'terms-B' | 'terms-C';
type Key = 'clerk-limit' | 'floor' | 'terms' | 'late-pct' | 'policy-date' | 'period-numbering-from' | 'cap' | GradeKey;

/** The grades that may have terms of their own. */
const GRADE_TERMS: { key: GradeKey; grade: 'A' | 'B' | 'C' }[] = [
  { key: 'terms-A', grade: 'A' }, { key: 'terms-B', grade: 'B' }, { key: 'terms-C', grade: 'C' },
];

type SaveBody = {
  clerkLimit: string | null; floor: string | null; terms: string | null; latePct: string | null;
  policyDate: string | null; periodNumberingFrom: string | null;
  termsA: string | null; termsB: string | null; termsC: string | null; cap: string | null; keys: Key[]; user: string;
};

/**
 * The sheet's settings, each with the value in force and a field that edits it:
 * - the clerk limit (blank: no limit). A clerk settles only a claim whose due is at or below it;
 *   a steward settles anything.
 * - the floor (starts at 1.00): a claim's live due is at least it. Figures already fixed (settled,
 *   bound by a statement, a closed period's total) are left as they are.
 * - the terms (starts at 14): a claim's due-by is its date plus this many days; an OPEN claim
 *   whose due-by is before the sheet's today is overdue. A claim's due-by is fixed when it is
 *   created; changing the terms later leaves it as it is.
 * - the terms of each grade (blank: the grade uses the sheet's terms): take the sheet's terms'
 *   place for a claim whose person has that grade on the claim's date.
 * - the late percent (starts at 0.00): an overdue claim's due gains this percent of its figure for
 *   every full 30 days it is overdue.
 * - the policy date (blank: the sheet's today): a claim dated before it rounds its live figures
 *   half up, one dated on or after it half to even (a correction by the date of the claim it
 *   corrects). Settled and stated figures are left as they are.
 * - period numbering from (blank: off): while it is a date and the sheet's today is on or after it,
 *   a claim opened is numbered within the period containing its date (<period>-<n>; X-<n> when none
 *   does). Claims opened before keep their sheet-wide numbers, which continue if it is cleared.
 * - the cap (blank: none): a person's due-total is at most it; what their figures add up to above
 *   it shows as their excess. Everything that adds up due-totals uses the capped figure.
 * Each field starts at the value in force; Save settings saves the fields that were typed in
 * (even when typed to the same value), and leaves the others as they are. A value below 0.00 or
 * with more than two decimals, a blank floor, or terms that are not a whole number of days (0 or
 * more), is refused (400). A save pressed while the last is still answering is kept and made once
 * it has: fields typed meanwhile are not lost, and a double press saves once.
 */
function SheetSettings({ sheetId, user }: { sheetId: string; user: string }) {
  const settings = useSettings(sheetId);
  // What was typed in each field since the last save; undefined: untouched (shows the value in force).
  const [drafts, setDraftsState] = useState<Partial<Record<Key, string>>>({});
  // The drafts as last set, for a save made after another one settles (outside a render).
  const draftsRef = useRef(drafts);
  const setDrafts = (next: (d: Partial<Record<Key, string>>) => Partial<Record<Key, string>>) => {
    draftsRef.current = next(draftsRef.current);
    setDraftsState(draftsRef.current);
  };
  // A save pressed while the last one was still answering: made once that one has settled.
  const queued = useRef(false);
  const queryClient = useQueryClient();
  const [save, submit] = useSubmitOnce({
    mutationFn: (body: SaveBody) =>
      putJson<Settings>(`/api/sheets/${encodeURIComponent(sheetId)}/settings`, body),
    onSuccess: async (_data, body) => {
      await queryClient.invalidateQueries({ queryKey: settingsKey(sheetId) });
      // Clear the fields this save stored; one typed again since stays to be saved.
      setDrafts((d) => {
        const left: Partial<Record<Key, string>> = {};
        for (const k of Object.keys(d) as Key[]) {
          if (!(body.keys.includes(k) && d[k]?.trim() === sent(body, k))) left[k] = d[k];
        }
        return left;
      });
    },
    onSettled: (_data, error) => {
      if (!queued.current) return;
      queued.current = false;
      if (!error && Object.keys(draftsRef.current).length > 0) submit(bodyOf(draftsRef.current));
    },
  });
  const bodyOf = (d: Partial<Record<Key, string>>): SaveBody => ({
    clerkLimit: d['clerk-limit']?.trim() || null,
    floor: d.floor?.trim() || null,
    terms: d.terms?.trim() || null,
    latePct: d['late-pct']?.trim() || null,
    policyDate: d['policy-date']?.trim() || null,
    periodNumberingFrom: d['period-numbering-from']?.trim() || null,
    termsA: d['terms-A']?.trim() || null,
    termsB: d['terms-B']?.trim() || null,
    termsC: d['terms-C']?.trim() || null,
    cap: d.cap?.trim() || null,
    keys: (Object.keys(d) as Key[]).filter((k) => d[k] !== undefined),
    user,
  });

  const current: Record<Key, string> = {
    'clerk-limit': settings.data?.clerkLimit ?? '',
    floor: settings.data?.floor ?? '',
    terms: settings.data === undefined ? '' : String(settings.data.terms),
    'late-pct': settings.data?.latePct ?? '',
    'policy-date': settings.data?.policyDate ?? '',
    'period-numbering-from': settings.data?.periodNumberingFrom ?? '',
    'terms-A': gradeTerms(settings.data, 'A'),
    'terms-B': gradeTerms(settings.data, 'B'),
    'terms-C': gradeTerms(settings.data, 'C'),
    cap: settings.data?.cap ?? '',
  };
  const type = (key: Key) => (e: { currentTarget: HTMLInputElement }) => {
    const value = e.currentTarget.value;
    setDrafts((d) => ({ ...d, [key]: value }));
    save.reset();
  };
  const field = (key: Key, placeholder: string, inputMode: 'decimal' | 'numeric' | 'text' = 'decimal') => (
    <input
      data-testid={`setting-${key}`}
      placeholder={placeholder}
      inputMode={inputMode}
      value={drafts[key] ?? current[key]}
      onChange={type(key)}
      // Typing a field's own value again (no change React reports) still marks it to be saved.
      onInput={type(key)}
      // Clearing a field that is already empty fires no input event; the key press still marks it.
      onKeyDown={(e) => {
        if (e.key === 'Delete' || e.key === 'Backspace') type(key)(e);
      }}
    />
  );

  return (
    <section data-testid="settings">
      <h2>Settings</h2>
      <form
        data-testid="settings-form"
        onSubmit={(e) => {
          e.preventDefault();
          if (save.isPending) {
            queued.current = true;
            return;
          }
          submit(bodyOf(draftsRef.current));
        }}
      >
        Clerk limit: <strong data-testid="setting-clerk-limit-current">{settings.data?.clerkLimit ?? ''}</strong>{' '}
        {field('clerk-limit', 'No limit')}{' '}
        Floor: <strong data-testid="setting-floor-current">{settings.data?.floor ?? ''}</strong>{' '}
        {field('floor', '1.00')}{' '}
        Terms (days): <strong data-testid="setting-terms-current">{settings.data?.terms ?? ''}</strong>{' '}
        {field('terms', '14', 'numeric')}{' '}
        {GRADE_TERMS.map(({ key, grade }) => (
          <span key={key}>
            Terms grade {grade}: <strong data-testid={`setting-${key}-current`}>{current[key]}</strong>{' '}
            {field(key, 'Sheet terms', 'numeric')}{' '}
          </span>
        ))}
        Late percent: <strong data-testid="setting-late-pct-current">{settings.data?.latePct ?? ''}</strong>{' '}
        {field('late-pct', '0.00')}{' '}
        Policy date: <strong data-testid="setting-policy-date-current">{settings.data?.policyDate ?? ''}</strong>{' '}
        {field('policy-date', 'Today (yyyy-mm-dd)', 'text')}{' '}
        Period numbering from: <strong data-testid="setting-period-numbering-from-current">{settings.data?.periodNumberingFrom ?? ''}</strong>{' '}
        {field('period-numbering-from', 'Off (yyyy-mm-dd)', 'text')}{' '}
        Cap: <strong data-testid="setting-cap-current">{settings.data?.cap ?? ''}</strong>{' '}
        {field('cap', 'No cap')}{' '}
        <button type="submit" data-testid="settings-save">
          Save settings
        </button>
        {save.isError && (
          <p role="alert" data-testid="settings-error">
            The clerk limit is blank (no limit) or an amount of 0.00 or more; the floor and the late
            percent are amounts of 0.00 or more; each with at most two decimals. The terms are a whole number of days, 0
            or more; a grade's terms are blank (the sheet's terms) or a whole number of days, 0 or more. The policy date is blank (the sheet's today) or a date, yyyy-mm-dd; period numbering from is blank (off) or a date, yyyy-mm-dd. The cap is blank (no cap) or an amount of 0.00 or more, with at most two decimals.
          </p>
        )}
      </form>
      {settings.isError && <p role="alert" data-testid="settings-read-error">The settings could not be read.</p>}
    </section>
  );
}

/** A grade's own terms as shown; '' when it has none (it uses the sheet's terms). */
function gradeTerms(settings: Settings | undefined, grade: string): string {
  const days = settings?.gradeTerms?.[grade];
  return days === null || days === undefined ? '' : String(days);
}

/** The value a save sent for a setting, as typed (trimmed); '' when it sent none. */
function sent(body: SaveBody, key: Key): string {
  const v = {
    'clerk-limit': body.clerkLimit, floor: body.floor, terms: body.terms, 'late-pct': body.latePct,
    'policy-date': body.policyDate, 'period-numbering-from': body.periodNumberingFrom,
    'terms-A': body.termsA, 'terms-B': body.termsB, 'terms-C': body.termsC, cap: body.cap,
  }[key];
  return v ?? '';
}

export const contribution = SheetBody.fill({ order: 6, Component: SheetSettings });
