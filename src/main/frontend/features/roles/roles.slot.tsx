import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetMain } from '../../slots/defs/sheetMain';
import { AMOUNT } from '../claims/claims';
import { PCT } from '../rates/rates';
import { DAYS, GRADES, ROLES, settingsKey, useSettings } from './roles';
import type { RoleView, Settings } from './roles';

/** A setting's field: null until the field is taken up (focused or typed in), showing the value in
 *  force until then; a save sends only the settings that were taken up. */
type Edits = { clerkLimit: string | null; floor: string | null; terms: string | null; latePct: string | null; policyDate: string | null;
  periodNumberingFrom: string | null; cap: string | null;
  /** Each grade's own terms as entered (blank: the grade uses the sheet's terms). */
  gradeTerms: Record<string, string | null> };
const UNEDITED: Edits = { clerkLimit: null, floor: null, terms: null, latePct: null, policyDate: null,
  periodNumberingFrom: null, cap: null, gradeTerms: {} };
type Send = { clerkLimit?: string | null; floor?: string; terms?: number; latePct?: string; policyDate?: string | null;
  periodNumberingFrom?: string | null; cap?: string | null; gradeTerms?: Record<string, number | null> };

/** A grade's own terms as shown: its days, or blank when it uses the sheet's terms. */
const gradeTermsShown = (settings: Settings | undefined, grade: string): string => {
  const days = settings?.gradeTerms?.[grade];
  return days === null || days === undefined ? '' : String(days);
};

/** A date as entered: yyyy-mm-dd, a real day. */
function isDate(v: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(v)) return false;
  const d = new Date(`${v}T00:00:00Z`);
  return !Number.isNaN(d.getTime()) && d.toISOString().slice(0, 10) === v;
}

/** The sheet's settings: the clerk limit (blank for no limit), the floor (a claim's live due is at
 *  least it), the terms (days from a claim's date to its due-by) and the late percent (an overdue
 *  claim gains it of its figure per full 30 days) and the policy date (a claim dated before it rounds
 *  half up, one on or after it half to even; blank: the sheet's today) and period numbering from (blank:
 *  off). Saving sends each edited setting; one left untouched is not saved again. */
function SheetSettings({ sheetId, user }: { sheetId: string; user: string }) {
  const settings = useSettings(sheetId).data;
  const [edits, setEdits] = useState<Edits>(UNEDITED);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const base = `/api/sheets/${encodeURIComponent(sheetId)}/settings`;

  const save = useMutation({
    // Each saved field goes back to showing the value in force, unless it was typed in again while
    // the save ran: that newer entry is kept for the next save.
    mutationFn: async (send: Send) => {
      let saved: Settings | undefined;
      if (send.clerkLimit !== undefined) {
        saved = await postJson<Settings>(`${base}/clerk-limit`, { user, value: send.clerkLimit });
        setEdits((prev) => (prev.clerkLimit !== null && prev.clerkLimit.trim() === (send.clerkLimit ?? '') ? { ...prev, clerkLimit: null } : prev));
      }
      if (send.floor !== undefined) {
        saved = await postJson<Settings>(`${base}/floor`, { user, value: send.floor });
        setEdits((prev) => (prev.floor !== null && prev.floor.trim() === (send.floor ?? '') ? { ...prev, floor: null } : prev));
      }
      if (send.terms !== undefined) {
        saved = await postJson<Settings>(`${base}/terms`, { user, value: send.terms });
        setEdits((prev) => (prev.terms !== null && prev.terms.trim() === String(send.terms) ? { ...prev, terms: null } : prev));
      }
      for (const [grade, value] of Object.entries(send.gradeTerms ?? {})) {
        saved = await postJson<Settings>(`${base}/terms/${grade}`, { user, value });
        const sent = value === null ? '' : String(value);
        setEdits((prev) => {
          const now = prev.gradeTerms[grade];
          return now !== null && now !== undefined && now.trim() === sent
            ? { ...prev, gradeTerms: { ...prev.gradeTerms, [grade]: null } } : prev;
        });
      }
      if (send.latePct !== undefined) {
        saved = await postJson<Settings>(`${base}/late-pct`, { user, value: send.latePct });
        setEdits((prev) => (prev.latePct !== null && prev.latePct.trim() === (send.latePct ?? '') ? { ...prev, latePct: null } : prev));
      }
      if (send.policyDate !== undefined) {
        saved = await postJson<Settings>(`${base}/policy-date`, { user, value: send.policyDate });
        setEdits((prev) => (prev.policyDate !== null && prev.policyDate.trim() === (send.policyDate ?? '') ? { ...prev, policyDate: null } : prev));
      }
      if (send.periodNumberingFrom !== undefined) {
        saved = await postJson<Settings>(`${base}/period-numbering-from`, { user, value: send.periodNumberingFrom });
        setEdits((prev) => (prev.periodNumberingFrom !== null && prev.periodNumberingFrom.trim() === (send.periodNumberingFrom ?? '')
          ? { ...prev, periodNumberingFrom: null } : prev));
      }
      if (send.cap !== undefined) {
        saved = await postJson<Settings>(`${base}/cap`, { user, value: send.cap });
        setEdits((prev) => (prev.cap !== null && prev.cap.trim() === (send.cap ?? '') ? { ...prev, cap: null } : prev));
      }
      return saved;
    },
    onSettled: async (saved) => {
      if (saved) queryClient.setQueryData(settingsKey(sheetId), saved);
      await queryClient.invalidateQueries({ queryKey: settingsKey(sheetId) });
    },
    onError: () => setError('That setting could not be saved.'),
  });

  const change = (e: Partial<Edits>) => {
    setEdits((prev) => ({ ...prev, ...e }));
    setError('');
  };

  const changeGradeTerms = (grade: string, value: string) => {
    setEdits((prev) => ({ ...prev, gradeTerms: { ...prev.gradeTerms, [grade]: value } }));
    setError('');
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const send: Send = {};
    if (edits.clerkLimit !== null) {
      const value = edits.clerkLimit.trim();
      if (value !== '' && !AMOUNT.test(value)) {
        setError('Enter a limit of 0.00 or more with up to two decimals, or leave it blank for no limit.');
        return;
      }
      send.clerkLimit = value === '' ? null : value;
    }
    if (edits.floor !== null) {
      const value = edits.floor.trim();
      if (!AMOUNT.test(value)) {
        setError('Enter a floor of 0.00 or more with up to two decimals.');
        return;
      }
      send.floor = value;
    }
    if (edits.terms !== null) {
      const value = edits.terms.trim();
      if (!DAYS.test(value)) {
        setError('Enter terms as a whole number of days, 0 or more.');
        return;
      }
      send.terms = Number(value);
    }
    for (const grade of GRADES) {
      const edited = edits.gradeTerms[grade];
      if (edited === null || edited === undefined) continue;
      const value = edited.trim();
      if (value !== '' && !DAYS.test(value)) {
        setError(`Enter grade ${grade}'s terms as a whole number of days, 0 or more, or leave it blank for the sheet's terms.`);
        return;
      }
      send.gradeTerms = { ...(send.gradeTerms ?? {}), [grade]: value === '' ? null : Number(value) };
    }
    if (edits.latePct !== null) {
      const value = edits.latePct.trim();
      if (!PCT.test(value)) {
        setError('Enter a late percent of 0.00 or more with up to two decimals.');
        return;
      }
      send.latePct = value;
    }
    if (edits.policyDate !== null) {
      const value = edits.policyDate.trim();
      if (value !== '' && !isDate(value)) {
        setError('Enter a policy date as yyyy-mm-dd, or leave it blank for the sheet\'s today.');
        return;
      }
      send.policyDate = value === '' ? null : value;
    }
    if (edits.periodNumberingFrom !== null) {
      const value = edits.periodNumberingFrom.trim();
      if (value !== '' && !isDate(value)) {
        setError('Enter a period numbering date as yyyy-mm-dd, or leave it blank for off.');
        return;
      }
      send.periodNumberingFrom = value === '' ? null : value;
    }
    if (edits.cap !== null) {
      const value = edits.cap.trim();
      if (value !== '' && !AMOUNT.test(value)) {
        setError('Enter a cap of 0.00 or more with up to two decimals, or leave it blank for no cap.');
        return;
      }
      send.cap = value === '' ? null : value;
    }
    if (
      send.cap === undefined &&
      send.periodNumberingFrom === undefined &&
      send.policyDate === undefined &&
      send.clerkLimit === undefined &&
      send.floor === undefined &&
      send.terms === undefined &&
      send.gradeTerms === undefined &&
      send.latePct === undefined
    )
      return;
    once(() => save.mutateAsync(send));
  };

  return (
    <section data-testid="settings-panel">
      <h2>Settings</h2>
      <form onSubmit={submit}>
        <label>
          Clerk limit{' '}
          <input
            data-testid="setting-clerk-limit"
            inputMode="decimal"
            value={edits.clerkLimit ?? settings?.clerkLimit ?? ''}
            onFocus={() => edits.clerkLimit === null && change({ clerkLimit: settings?.clerkLimit ?? '' })}
            onChange={(e) => change({ clerkLimit: e.target.value })}
          />
        </label>{' '}
        <span>
          now: <span data-testid="setting-clerk-limit-current">{settings?.clerkLimit ?? ''}</span>
        </span>{' '}
        <label>
          Floor (live due is at least){' '}
          <input
            data-testid="setting-floor"
            inputMode="decimal"
            value={edits.floor ?? settings?.floor ?? ''}
            onFocus={() => edits.floor === null && change({ floor: settings?.floor ?? '' })}
            onChange={(e) => change({ floor: e.target.value })}
          />
        </label>{' '}
        <span>
          now: <span data-testid="setting-floor-current">{settings?.floor ?? ''}</span>
        </span>{' '}
        <label>
          Terms (days to due-by){' '}
          <input
            data-testid="setting-terms"
            inputMode="numeric"
            value={edits.terms ?? String(settings?.terms ?? '')}
            onFocus={() => edits.terms === null && change({ terms: String(settings?.terms ?? '') })}
            onChange={(e) => change({ terms: e.target.value })}
          />
        </label>{' '}
        <span>
          now: <span data-testid="setting-terms-current">{settings?.terms ?? ''}</span>
        </span>{' '}
        {GRADES.map((grade) => (
          <span key={grade}>
            <label>
              Grade {grade} terms (blank: the sheet's){' '}
              <input
                data-testid={`setting-terms-${grade}`}
                inputMode="numeric"
                value={edits.gradeTerms[grade] ?? gradeTermsShown(settings, grade)}
                onFocus={() => (edits.gradeTerms[grade] ?? null) === null && changeGradeTerms(grade, gradeTermsShown(settings, grade))}
                onChange={(e) => changeGradeTerms(grade, e.target.value)}
              />
            </label>{' '}
            <span>
              now: <span data-testid={`setting-terms-${grade}-current`}>{gradeTermsShown(settings, grade)}</span>
            </span>{' '}
          </span>
        ))}
        <label>
          Late percent (per full 30 days overdue){' '}
          <input
            data-testid="setting-late-pct"
            inputMode="decimal"
            value={edits.latePct ?? settings?.latePct ?? ''}
            onFocus={() => edits.latePct === null && change({ latePct: settings?.latePct ?? '' })}
            onChange={(e) => change({ latePct: e.target.value })}
          />
        </label>{' '}
        <span>
          now: <span data-testid="setting-late-pct-current">{settings?.latePct ?? ''}</span>
        </span>{' '}
        <label>
          Policy date (earlier claims round half up){' '}
          <input
            data-testid="setting-policy-date"
            placeholder="yyyy-mm-dd"
            value={edits.policyDate ?? settings?.policyDate ?? ''}
            onFocus={() => edits.policyDate === null && change({ policyDate: settings?.policyDate ?? '' })}
            onChange={(e) => change({ policyDate: e.target.value })}
          />
        </label>{' '}
        <span>
          now: <span data-testid="setting-policy-date-current">{settings?.policyDate ?? ''}</span>
        </span>{' '}
        <label>
          Period numbering from (blank: off){' '}
          <input
            data-testid="setting-period-numbering-from"
            placeholder="yyyy-mm-dd"
            value={edits.periodNumberingFrom ?? settings?.periodNumberingFrom ?? ''}
            onFocus={() => edits.periodNumberingFrom === null && change({ periodNumberingFrom: settings?.periodNumberingFrom ?? '' })}
            onChange={(e) => change({ periodNumberingFrom: e.target.value })}
          />
        </label>{' '}
        <span>
          now: <span data-testid="setting-period-numbering-from-current">{settings?.periodNumberingFrom ?? ''}</span>
        </span>{' '}
        <label>
          Cap (a due-total is at most; blank: none){' '}
          <input
            data-testid="setting-cap"
            inputMode="decimal"
            value={edits.cap ?? settings?.cap ?? ''}
            onFocus={() => edits.cap === null && change({ cap: settings?.cap ?? '' })}
            onChange={(e) => change({ cap: e.target.value })}
          />
        </label>{' '}
        <span>
          now: <span data-testid="setting-cap-current">{settings?.cap ?? ''}</span>
        </span>{' '}
        <button type="submit" data-testid="settings-save" disabled={save.isPending}>
          Save settings
        </button>
        {error && (
          <p role="alert" data-testid="settings-error">
            {error}
          </p>
        )}
      </form>
    </section>
  );
}

/** The roles given on the sheet, and the form that gives a user name a role. */
function Roles({ sheetId, user }: { sheetId: string; user: string }) {
  const roles = useSettings(sheetId).data?.roles ?? [];
  const [fields, setFields] = useState({ userName: '', role: '' });
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();

  const save = useMutation({
    mutationFn: (f: { userName: string; role: string }) =>
      postJson<RoleView>(`/api/sheets/${encodeURIComponent(sheetId)}/roles`, { user, ...f }),
    onSuccess: async () => {
      setFields({ userName: '', role: '' });
      await queryClient.invalidateQueries({ queryKey: settingsKey(sheetId) });
    },
    onError: () => setError('That role could not be set.'),
  });

  const change = (f: Partial<typeof fields>) => {
    setFields((prev) => ({ ...prev, ...f }));
    setError('');
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const userName = fields.userName.trim();
    const role = fields.role.trim().toLowerCase();
    if (!/^\S+$/.test(userName)) {
      setError('Enter a user name with no spaces.');
      return;
    }
    if (!(ROLES as readonly string[]).includes(role)) {
      setError(`Enter a role: ${ROLES.join(' or ')}.`);
      return;
    }
    once(() => save.mutateAsync({ userName, role }));
  };

  return (
    <section data-testid="roles-panel">
      <h2>Roles</h2>
      <form onSubmit={submit}>
        <label>
          User{' '}
          <input data-testid="role-form-user" value={fields.userName} onChange={(e) => change({ userName: e.target.value })} />
        </label>{' '}
        <label>
          Role{' '}
          <input
            data-testid="role-form-role"
            list="role-options"
            value={fields.role}
            onChange={(e) => change({ role: e.target.value })}
          />
          <datalist id="role-options">
            {ROLES.map((r) => (
              <option key={r} value={r} />
            ))}
          </datalist>
        </label>{' '}
        <button type="submit" data-testid="role-form-submit" disabled={save.isPending}>
          Set role
        </button>
        {error && (
          <p role="alert" data-testid="role-form-error">
            {error}
          </p>
        )}
      </form>
      <p>Anyone not listed is a clerk.</p>
      <table data-testid="role-list">
        <thead>
          <tr>
            <th>User</th>
            <th>Role</th>
          </tr>
        </thead>
        <tbody>
          {roles.map((r) => (
            <tr key={r.user} data-testid={`role-row-${r.user}`}>
              <td data-testid="role-user">{r.user}</td>
              <td data-testid="role-value">{r.role}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contributions = [
  SheetMain.fill({ order: 3, Component: SheetSettings }),
  SheetMain.fill({ order: 4, Component: Roles }),
];
