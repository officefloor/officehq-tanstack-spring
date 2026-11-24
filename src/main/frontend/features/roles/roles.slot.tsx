import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetMain } from '../../slots/defs/sheetMain';
import { AMOUNT } from '../claims/claims';
import { PCT, ratesKey } from '../rates/rates';
import { useGradeCodes } from '../grades/grades';
import { DAYS, GRADES, PERM_ACTIONS, ROLES, ROUNDING_MODES, isRolesList, settingsKey, useSettings } from './roles';
import type { RoleView, Settings } from './roles';

/** A setting's field: null until the field is taken up (focused or typed in), showing the value in
 *  force until then; a save sends only the settings that were taken up. */
type Edits = { clerkLimit: string | null; floor: string | null; terms: string | null; latePct: string | null; policyDate: string | null;
  periodNumberingFrom: string | null; entryDate: string | null; graceDays: string | null; escalateAfter: string | null; reviewSla: string | null; pendingSla: string | null; maxOpen: string | null; scoreMid: string | null; scoreHigh: string | null; scoreLog: string | null; fiscalStartMonth: string | null; pot: string | null; alertThreshold: string | null; proofKinds: string | null; defaultGrade: string | null; parent: string | null; cap: string | null; proofThreshold: string | null; noteThreshold: string | null; reviewThreshold: string | null; rounding: string | null;
  /** Each grade's own terms as entered (blank: the grade uses the sheet's terms). */
  gradeTerms: Record<string, string | null>;
  /** Each grade's grace days as entered (blank: none). */
  gradeGrace: Record<string, string | null>;
  /** Each grade's proof threshold as entered (blank: none, the sheet's applies). */
  gradeProof: Record<string, string | null>;
  /** Each grade's clerk limit as entered (blank: none, the sheet's applies). */
  gradeClerk: Record<string, string | null>;
  /** Each action's roles as entered in the permission matrix (blank: the standing rule). */
  perms: Record<string, string | null>;
  /** Each dated setting's from-date as entered, by key (clerk-limit, floor, terms, terms-A.., late-pct,
   *  cap, proof-threshold, note-threshold, review-threshold, rounding); blank: from the sheet's today. */
  from: Record<string, string> };
const UNEDITED: Edits = { clerkLimit: null, floor: null, terms: null, latePct: null, policyDate: null,
  periodNumberingFrom: null, entryDate: null, graceDays: null, escalateAfter: null, reviewSla: null, pendingSla: null, maxOpen: null, scoreMid: null, scoreHigh: null, scoreLog: null, fiscalStartMonth: null, pot: null, alertThreshold: null, proofKinds: null, defaultGrade: null, parent: null, cap: null, proofThreshold: null, noteThreshold: null, reviewThreshold: null, rounding: null, gradeTerms: {}, gradeGrace: {}, gradeProof: {}, gradeClerk: {}, perms: {}, from: {} };
type Send = { clerkLimit?: string | null; floor?: string; terms?: number; latePct?: string; policyDate?: string | null;
  periodNumberingFrom?: string | null; entryDate?: string | null; graceDays?: number | null; escalateAfter?: number | null; reviewSla?: number | null; pendingSla?: number | null; maxOpen?: number | null; scoreMid?: number | null; scoreHigh?: number | null; scoreLog?: string; fiscalStartMonth?: number; pot?: string | null; alertThreshold?: string | null; proofKinds?: string | null; defaultGrade?: string | null; parent?: string | null; cap?: string | null; proofThreshold?: string | null; noteThreshold?: string | null; reviewThreshold?: string | null; rounding?: string | null; gradeTerms?: Record<string, number | null>; gradeGrace?: Record<string, number | null>;
  gradeProof?: Record<string, string | null>;
  gradeClerk?: Record<string, string | null>;
  /** Each action's roles to save (blank: the standing rule). */
  perms?: Record<string, string>;
  /** The from-date sent with each dated setting, by key; absent: the sheet's today. */
  from: Record<string, string> };

/** A grade's own terms as shown: its days, or blank when it uses the sheet's terms. */
const gradeTermsShown = (settings: Settings | undefined, grade: string): string => {
  const days = settings?.gradeTerms?.[grade];
  return days === null || days === undefined ? '' : String(days);
};

/** A grade's grace days as shown: its days in force on the sheet's today, or blank for none. */
const gradeGraceShown = (settings: Settings | undefined, grade: string): string => {
  const days = settings?.gradeGrace?.[grade];
  return days === null || days === undefined ? '' : String(days);
};

/** A grade's proof threshold as shown: in force on the sheet's today, or blank for none. */
const gradeProofShown = (settings: Settings | undefined, grade: string): string =>
  settings?.gradeProofThreshold?.[grade] ?? '';

/** A grade's clerk limit as shown: in force on the sheet's today, or blank for none. */
const gradeClerkShown = (settings: Settings | undefined, grade: string): string =>
  settings?.gradeClerkLimit?.[grade] ?? '';

/** A score threshold as entered: a whole number, possibly negative. */
const SCORE = /^-?\d{1,9}$/;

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
  const gradeCodes = useGradeCodes(sheetId);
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
        saved = await postJson<Settings>(`${base}/clerk-limit`, { user, value: send.clerkLimit, from: send.from['clerk-limit'] ?? null });
        setEdits((prev) => (prev.clerkLimit !== null && prev.clerkLimit.trim() === (send.clerkLimit ?? '') ? { ...prev, clerkLimit: null } : prev));
      }
      for (const [grade, value] of Object.entries(send.gradeClerk ?? {})) {
        saved = await postJson<Settings>(`${base}/clerk-limit/${grade}`,
          { user, value, from: send.from[`clerk-limit-${grade}`] ?? null });
        const sent = value ?? '';
        setEdits((prev) => {
          const now = prev.gradeClerk[grade];
          return now !== null && now !== undefined && now.trim() === sent
            ? { ...prev, gradeClerk: { ...prev.gradeClerk, [grade]: null } } : prev;
        });
      }
      if (send.floor !== undefined) {
        saved = await postJson<Settings>(`${base}/floor`, { user, value: send.floor, from: send.from['floor'] ?? null });
        setEdits((prev) => (prev.floor !== null && prev.floor.trim() === (send.floor ?? '') ? { ...prev, floor: null } : prev));
      }
      if (send.terms !== undefined) {
        saved = await postJson<Settings>(`${base}/terms`, { user, value: send.terms, from: send.from['terms'] ?? null });
        setEdits((prev) => (prev.terms !== null && prev.terms.trim() === String(send.terms) ? { ...prev, terms: null } : prev));
      }
      for (const [grade, value] of Object.entries(send.gradeTerms ?? {})) {
        saved = await postJson<Settings>(`${base}/terms/${grade}`, { user, value, from: send.from[`terms-${grade}`] ?? null });
        const sent = value === null ? '' : String(value);
        setEdits((prev) => {
          const now = prev.gradeTerms[grade];
          return now !== null && now !== undefined && now.trim() === sent
            ? { ...prev, gradeTerms: { ...prev.gradeTerms, [grade]: null } } : prev;
        });
      }
      for (const [grade, value] of Object.entries(send.gradeGrace ?? {})) {
        saved = await postJson<Settings>(`${base}/grace/${grade}`, { user, value, from: send.from[`grace-${grade}`] ?? null });
        const sent = value === null ? '' : String(value);
        setEdits((prev) => {
          const now = prev.gradeGrace[grade];
          return now !== null && now !== undefined && now.trim() === sent
            ? { ...prev, gradeGrace: { ...prev.gradeGrace, [grade]: null } } : prev;
        });
      }
      if (send.latePct !== undefined) {
        saved = await postJson<Settings>(`${base}/late-pct`, { user, value: send.latePct, from: send.from['late-pct'] ?? null });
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
      if (send.entryDate !== undefined) {
        saved = await postJson<Settings>(`${base}/entry-date`, { user, value: send.entryDate });
        setEdits((prev) => (prev.entryDate !== null && prev.entryDate.trim() === (send.entryDate ?? '')
          ? { ...prev, entryDate: null } : prev));
      }
      if (send.graceDays !== undefined) {
        saved = await postJson<Settings>(`${base}/grace-days`, { user, value: send.graceDays });
        const sent = send.graceDays === null ? '' : String(send.graceDays);
        setEdits((prev) => (prev.graceDays !== null && prev.graceDays.trim() === sent ? { ...prev, graceDays: null } : prev));
      }
      if (send.escalateAfter !== undefined) {
        saved = await postJson<Settings>(`${base}/escalate-after`, { user, value: send.escalateAfter });
        const sent = send.escalateAfter === null ? '' : String(send.escalateAfter);
        setEdits((prev) => (prev.escalateAfter !== null && prev.escalateAfter.trim() === sent ? { ...prev, escalateAfter: null } : prev));
      }
      if (send.reviewSla !== undefined) {
        saved = await postJson<Settings>(`${base}/review-sla`, { user, value: send.reviewSla });
        const sent = send.reviewSla === null ? '' : String(send.reviewSla);
        setEdits((prev) => (prev.reviewSla !== null && prev.reviewSla.trim() === sent ? { ...prev, reviewSla: null } : prev));
      }
      if (send.pendingSla !== undefined) {
        saved = await postJson<Settings>(`${base}/pending-sla`, { user, value: send.pendingSla });
        const sent = send.pendingSla === null ? '' : String(send.pendingSla);
        setEdits((prev) => (prev.pendingSla !== null && prev.pendingSla.trim() === sent ? { ...prev, pendingSla: null } : prev));
      }
      if (send.maxOpen !== undefined) {
        saved = await postJson<Settings>(`${base}/max-open`, { user, value: send.maxOpen });
        const sent = send.maxOpen === null ? '' : String(send.maxOpen);
        setEdits((prev) => (prev.maxOpen !== null && prev.maxOpen.trim() === sent ? { ...prev, maxOpen: null } : prev));
      }
      if (send.scoreMid !== undefined) {
        saved = await postJson<Settings>(`${base}/score-mid`, { user, value: send.scoreMid });
        const sent = send.scoreMid === null ? '' : String(send.scoreMid);
        setEdits((prev) => (prev.scoreMid !== null && prev.scoreMid.trim() === sent ? { ...prev, scoreMid: null } : prev));
      }
      if (send.scoreHigh !== undefined) {
        saved = await postJson<Settings>(`${base}/score-high`, { user, value: send.scoreHigh });
        const sent = send.scoreHigh === null ? '' : String(send.scoreHigh);
        setEdits((prev) => (prev.scoreHigh !== null && prev.scoreHigh.trim() === sent ? { ...prev, scoreHigh: null } : prev));
      }
      if (send.scoreLog !== undefined) {
        saved = await postJson<Settings>(`${base}/score-log`, { user, value: send.scoreLog });
        const sent = send.scoreLog;
        setEdits((prev) => (prev.scoreLog !== null && prev.scoreLog.trim() === sent ? { ...prev, scoreLog: null } : prev));
      }
      if (send.fiscalStartMonth !== undefined) {
        saved = await postJson<Settings>(`${base}/fiscal-start-month`, { user, value: send.fiscalStartMonth });
        const sent = String(send.fiscalStartMonth);
        setEdits((prev) => (prev.fiscalStartMonth !== null && prev.fiscalStartMonth.trim() === sent ? { ...prev, fiscalStartMonth: null } : prev));
      }
      if (send.pot !== undefined) {
        saved = await postJson<Settings>(`${base}/pot`, { user, value: send.pot });
        setEdits((prev) => (prev.pot !== null && prev.pot.trim() === (send.pot ?? '') ? { ...prev, pot: null } : prev));
      }
      if (send.alertThreshold !== undefined) {
        saved = await postJson<Settings>(`${base}/alert-threshold`, { user, value: send.alertThreshold });
        setEdits((prev) => (prev.alertThreshold !== null && prev.alertThreshold.trim() === (send.alertThreshold ?? '')
          ? { ...prev, alertThreshold: null } : prev));
      }
      if (send.proofKinds !== undefined) {
        saved = await postJson<Settings>(`${base}/proof-kinds`, { user, value: send.proofKinds });
        setEdits((prev) => (prev.proofKinds !== null && prev.proofKinds.trim() === (send.proofKinds ?? '')
          ? { ...prev, proofKinds: null } : prev));
      }
      if (send.defaultGrade !== undefined) {
        saved = await postJson<Settings>(`${base}/default-grade`, { user, value: send.defaultGrade });
        setEdits((prev) => (prev.defaultGrade !== null && prev.defaultGrade.trim() === (send.defaultGrade ?? '')
          ? { ...prev, defaultGrade: null } : prev));
      }
      if (send.parent !== undefined) {
        saved = await postJson<Settings>(`${base}/parent`, { user, value: send.parent });
        setEdits((prev) => (prev.parent !== null && prev.parent.trim() === (send.parent ?? '') ? { ...prev, parent: null } : prev));
      }
      if (send.cap !== undefined) {
        saved = await postJson<Settings>(`${base}/cap`, { user, value: send.cap, from: send.from['cap'] ?? null });
        setEdits((prev) => (prev.cap !== null && prev.cap.trim() === (send.cap ?? '') ? { ...prev, cap: null } : prev));
      }
      if (send.proofThreshold !== undefined) {
        saved = await postJson<Settings>(`${base}/proof-threshold`,
          { user, value: send.proofThreshold, from: send.from['proof-threshold'] ?? null });
        setEdits((prev) => (prev.proofThreshold !== null && prev.proofThreshold.trim() === (send.proofThreshold ?? '')
          ? { ...prev, proofThreshold: null } : prev));
      }
      for (const [grade, value] of Object.entries(send.gradeProof ?? {})) {
        saved = await postJson<Settings>(`${base}/proof-threshold/${grade}`,
          { user, value, from: send.from[`proof-threshold-${grade}`] ?? null });
        const sent = value ?? '';
        setEdits((prev) => {
          const now = prev.gradeProof[grade];
          return now !== null && now !== undefined && now.trim() === sent
            ? { ...prev, gradeProof: { ...prev.gradeProof, [grade]: null } } : prev;
        });
      }
      if (send.noteThreshold !== undefined) {
        saved = await postJson<Settings>(`${base}/note-threshold`,
          { user, value: send.noteThreshold, from: send.from['note-threshold'] ?? null });
        setEdits((prev) => (prev.noteThreshold !== null && prev.noteThreshold.trim() === (send.noteThreshold ?? '')
          ? { ...prev, noteThreshold: null } : prev));
      }
      if (send.reviewThreshold !== undefined) {
        saved = await postJson<Settings>(`${base}/review-threshold`,
          { user, value: send.reviewThreshold, from: send.from['review-threshold'] ?? null });
        setEdits((prev) => (prev.reviewThreshold !== null && prev.reviewThreshold.trim() === (send.reviewThreshold ?? '')
          ? { ...prev, reviewThreshold: null } : prev));
      }
      if (send.rounding !== undefined) {
        saved = await postJson<Settings>(`${base}/rounding`,
          { user, value: send.rounding, from: send.from['rounding'] ?? null });
        setEdits((prev) => (prev.rounding !== null && prev.rounding.trim() === (send.rounding ?? '')
          ? { ...prev, rounding: null } : prev));
      }
      for (const [action, value] of Object.entries(send.perms ?? {})) {
        saved = await postJson<Settings>(`${base}/perm/${action}`, { user, value });
        setEdits((prev) => {
          const now = prev.perms[action];
          return now !== null && now !== undefined && now.trim() === value
            ? { ...prev, perms: { ...prev.perms, [action]: null } } : prev;
        });
      }
      // A from-date sent goes back to blank, unless it was typed in again while the save ran.
      setEdits((prev) => {
        const from = { ...prev.from };
        for (const [key, sent] of Object.entries(send.from)) if ((from[key] ?? '').trim() === sent) delete from[key];
        return { ...prev, from };
      });
      return saved;
    },
    onSettled: async (saved) => {
      if (saved) queryClient.setQueryData(settingsKey(sheetId), saved);
      await queryClient.invalidateQueries({ queryKey: settingsKey(sheetId) });
      // The pot is shared out over the pools: their cuts follow it.
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId, 'pools'] });
      // A grade with no rate of its own takes the parent sheet's: the figures follow the parent.
      if (saved && saved.parent !== undefined) await queryClient.invalidateQueries({ queryKey: ratesKey(sheetId) });
    },
    onError: () => setError('That setting could not be saved.'),
  });

  const change = (e: Partial<Edits>) => {
    setEdits((prev) => ({ ...prev, ...e }));
    setError('');
  };

  const changeFrom = (key: string, value: string) => {
    setEdits((prev) => ({ ...prev, from: { ...prev.from, [key]: value } }));
    setError('');
  };

  /** A from-date field for a dated setting. */
  const fromField = (key: string) => (
    <label>
      from{' '}
      <input
        data-testid={`setting-${key}-from`}
        placeholder="yyyy-mm-dd (blank: today)"
        value={edits.from[key] ?? ''}
        onChange={(e) => changeFrom(key, e.target.value)}
      />
    </label>
  );

  const changeGradeTerms = (grade: string, value: string) => {
    setEdits((prev) => ({ ...prev, gradeTerms: { ...prev.gradeTerms, [grade]: value } }));
    setError('');
  };

  const changeGradeGrace = (grade: string, value: string) => {
    setEdits((prev) => ({ ...prev, gradeGrace: { ...prev.gradeGrace, [grade]: value } }));
    setError('');
  };

  const changeGradeProof = (grade: string, value: string) => {
    setEdits((prev) => ({ ...prev, gradeProof: { ...prev.gradeProof, [grade]: value } }));
    setError('');
  };

  const changeGradeClerk = (grade: string, value: string) => {
    setEdits((prev) => ({ ...prev, gradeClerk: { ...prev.gradeClerk, [grade]: value } }));
    setError('');
  };

  const changePerm = (action: string, value: string) => {
    setEdits((prev) => ({ ...prev, perms: { ...prev.perms, [action]: value } }));
    setError('');
  };

  const graceShown = settings?.graceDays === null || settings?.graceDays === undefined ? '' : String(settings.graceDays);

  const escalateShown = settings?.escalateAfter === null || settings?.escalateAfter === undefined ? '' : String(settings.escalateAfter);

  const maxOpenShown = settings?.maxOpen === null || settings?.maxOpen === undefined ? '' : String(settings.maxOpen);
  const reviewSlaShown = settings?.reviewSla === null || settings?.reviewSla === undefined ? '' : String(settings.reviewSla);
  const pendingSlaShown = settings?.pendingSla === null || settings?.pendingSla === undefined ? '' : String(settings.pendingSla);

  const scoreMidShown = settings?.scoreMid === null || settings?.scoreMid === undefined ? '' : String(settings.scoreMid);

  const scoreLogShown = settings?.scoreLog ?? '';
  const scoreHighShown = settings?.scoreHigh === null || settings?.scoreHigh === undefined ? '' : String(settings.scoreHigh);

  const fiscalShown = String(settings?.fiscalStartMonth ?? 1);

  const permShown = (action: string): string => settings?.permissions?.[action] ?? '';

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const send: Send = { from: {} };
    // A dated setting whose from-date is entered is saved too, at the value shown when left untouched.
    const fromOf = (key: string): string | null | undefined => {
      const v = (edits.from[key] ?? '').trim();
      if (v === '') return null;
      return isDate(v) ? v : undefined;
    };
    const dated: [string, string | null, string][] = [
      ['clerk-limit', edits.clerkLimit, settings?.clerkLimit ?? ''],
      ...GRADES.map((g): [string, string | null, string] => [`clerk-limit-${g}`, edits.gradeClerk[g] ?? null, gradeClerkShown(settings, g)]),
      ['floor', edits.floor, settings?.floor ?? ''],
      ['terms', edits.terms, String(settings?.terms ?? '')],
      ...GRADES.map((g): [string, string | null, string] => [`terms-${g}`, edits.gradeTerms[g] ?? null, gradeTermsShown(settings, g)]),
      ...GRADES.map((g): [string, string | null, string] => [`grace-${g}`, edits.gradeGrace[g] ?? null, gradeGraceShown(settings, g)]),
      ['late-pct', edits.latePct, settings?.latePct ?? ''],
      ['cap', edits.cap, settings?.cap ?? ''],
      ['proof-threshold', edits.proofThreshold, settings?.proofThreshold ?? ''],
      ...GRADES.map((g): [string, string | null, string] => [`proof-threshold-${g}`, edits.gradeProof[g] ?? null, gradeProofShown(settings, g)]),
      ['note-threshold', edits.noteThreshold, settings?.noteThreshold ?? ''],
      ['review-threshold', edits.reviewThreshold, settings?.reviewThreshold ?? ''],
      ['rounding', edits.rounding, settings?.rounding ?? ''],
    ];
    const taken: Record<string, string | null> = {};
    for (const [key, edited, shown] of dated) {
      const from = fromOf(key);
      if (from === undefined) {
        setError('Enter a from-date as yyyy-mm-dd, or leave it blank for the sheet\'s today.');
        return;
      }
      if (from !== null) send.from[key] = from;
      taken[key] = edited !== null ? edited : from !== null ? shown : null;
    }
    if (taken['clerk-limit'] !== null) {
      const value = taken['clerk-limit'].trim();
      if (value !== '' && !AMOUNT.test(value)) {
        setError('Enter a limit of 0.00 or more with up to two decimals, or leave it blank for no limit.');
        return;
      }
      send.clerkLimit = value === '' ? null : value;
    }
    for (const grade of GRADES) {
      const edited = taken[`clerk-limit-${grade}`];
      if (edited === null) continue;
      const value = edited.trim();
      if (value !== '' && !AMOUNT.test(value)) {
        setError(`Enter grade ${grade}'s clerk limit of 0.00 or more with up to two decimals, or leave it blank for the sheet's.`);
        return;
      }
      send.gradeClerk = { ...(send.gradeClerk ?? {}), [grade]: value === '' ? null : value };
    }
    if (taken['floor'] !== null) {
      const value = taken['floor'].trim();
      if (!AMOUNT.test(value)) {
        setError('Enter a floor of 0.00 or more with up to two decimals.');
        return;
      }
      send.floor = value;
    }
    if (taken['terms'] !== null) {
      const value = taken['terms'].trim();
      if (!DAYS.test(value)) {
        setError('Enter terms as a whole number of days, 0 or more.');
        return;
      }
      send.terms = Number(value);
    }
    for (const grade of GRADES) {
      const edited = taken[`terms-${grade}`];
      if (edited === null) continue;
      const value = edited.trim();
      if (value !== '' && !DAYS.test(value)) {
        setError(`Enter grade ${grade}'s terms as a whole number of days, 0 or more, or leave it blank for the sheet's terms.`);
        return;
      }
      send.gradeTerms = { ...(send.gradeTerms ?? {}), [grade]: value === '' ? null : Number(value) };
    }
    for (const grade of GRADES) {
      const edited = taken[`grace-${grade}`];
      if (edited === null) continue;
      const value = edited.trim();
      if (value !== '' && !DAYS.test(value)) {
        setError(`Enter grade ${grade}'s grace as a whole number of days, 0 or more, or leave it blank for none.`);
        return;
      }
      send.gradeGrace = { ...(send.gradeGrace ?? {}), [grade]: value === '' ? null : Number(value) };
    }
    if (taken['late-pct'] !== null) {
      const value = taken['late-pct'].trim();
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
    if (edits.entryDate !== null) {
      const value = edits.entryDate.trim();
      if (value !== '' && !isDate(value)) {
        setError('Enter an entry date as yyyy-mm-dd, or leave it blank for off (the sheet\'s today).');
        return;
      }
      send.entryDate = value === '' ? null : value;
    }
    if (edits.graceDays !== null) {
      const value = edits.graceDays.trim();
      if (value !== '' && !DAYS.test(value)) {
        setError('Enter grace days as a whole number of days, 0 or more, or leave it blank for off.');
        return;
      }
      send.graceDays = value === '' ? null : Number(value);
    }
    if (edits.escalateAfter !== null) {
      const value = edits.escalateAfter.trim();
      if (value !== '' && !DAYS.test(value)) {
        setError('Enter the escalation gap as a whole number of days, 0 or more, or leave it blank for off.');
        return;
      }
      send.escalateAfter = value === '' ? null : Number(value);
    }
    if (edits.reviewSla !== null) {
      const value = edits.reviewSla.trim();
      if (value !== '' && !DAYS.test(value)) {
        setError('Enter the review SLA as a whole number of days, 0 or more, or leave it blank for none.');
        return;
      }
      send.reviewSla = value === '' ? null : Number(value);
    }
    if (edits.pendingSla !== null) {
      const value = edits.pendingSla.trim();
      if (value !== '' && !DAYS.test(value)) {
        setError('Enter the pending SLA as a whole number of days, 0 or more, or leave it blank for none.');
        return;
      }
      send.pendingSla = value === '' ? null : Number(value);
    }
    if (edits.maxOpen !== null) {
      const value = edits.maxOpen.trim();
      if (value !== '' && !/^\d{1,6}$/.test(value)) {
        setError('Enter the maximum of open claims per person as a whole number, 0 or more, or leave it blank for none.');
        return;
      }
      send.maxOpen = value === '' ? null : Number(value);
    }
    if (edits.scoreMid !== null) {
      const value = edits.scoreMid.trim();
      if (value !== '' && !SCORE.test(value)) {
        setError('Enter the mid score threshold as a whole number, or leave it blank for none.');
        return;
      }
      send.scoreMid = value === '' ? null : Number(value);
    }
    if (edits.scoreHigh !== null) {
      const value = edits.scoreHigh.trim();
      if (value !== '' && !SCORE.test(value)) {
        setError('Enter the high score threshold as a whole number, or leave it blank for none.');
        return;
      }
      send.scoreHigh = value === '' ? null : Number(value);
    }
    if (edits.scoreLog !== null) {
      const value = edits.scoreLog.trim();
      if (value !== '' && value !== 'on') {
        setError('Enter the score log as on, or leave it blank for off.');
        return;
      }
      send.scoreLog = value;
    }
    if (edits.fiscalStartMonth !== null) {
      const value = edits.fiscalStartMonth.trim();
      if (!/^\d{1,2}$/.test(value) || Number(value) < 1 || Number(value) > 12) {
        setError('Enter the fiscal year start month as a whole number from 1 to 12.');
        return;
      }
      send.fiscalStartMonth = Number(value);
    }
    if (edits.pot !== null) {
      const value = edits.pot.trim();
      if (value !== '' && !AMOUNT.test(value)) {
        setError('Enter a pot of 0.00 or more with up to two decimals, or leave it blank for none.');
        return;
      }
      send.pot = value === '' ? null : value;
    }
    if (edits.alertThreshold !== null) {
      const value = edits.alertThreshold.trim();
      if (value !== '' && !AMOUNT.test(value)) {
        setError('Enter an alert threshold of 0.00 or more with up to two decimals, or leave it blank for off.');
        return;
      }
      send.alertThreshold = value === '' ? null : value;
    }
    if (edits.proofKinds !== null) {
      const value = edits.proofKinds.trim();
      const kinds = value === '' ? [] : value.split(',').map((k) => k.trim());
      if (kinds.some((k) => k !== 'receipt' && k !== 'photo')) {
        setError('Enter the proof kinds as receipt and photo separated by commas, or leave it blank for none.');
        return;
      }
      send.proofKinds = value === '' ? null : kinds.join(',');
    }
    if (edits.defaultGrade !== null) {
      const value = edits.defaultGrade.trim();
      if (value !== '' && !gradeCodes.includes(value)) {
        setError(`Enter a default grade of ${gradeCodes.join(', ')}, or leave it blank for A.`);
        return;
      }
      send.defaultGrade = value === '' ? null : value;
    }
    if (edits.parent !== null) {
      const value = edits.parent.trim();
      if (/\s/.test(value)) {
        setError('Enter a parent sheet id, or leave it blank for none.');
        return;
      }
      send.parent = value === '' ? null : value;
    }
    if (taken['cap'] !== null) {
      const value = taken['cap'].trim();
      if (value !== '' && !AMOUNT.test(value)) {
        setError('Enter a cap of 0.00 or more with up to two decimals, or leave it blank for no cap.');
        return;
      }
      send.cap = value === '' ? null : value;
    }
    if (taken['proof-threshold'] !== null) {
      const value = taken['proof-threshold'].trim();
      if (value !== '' && !AMOUNT.test(value)) {
        setError('Enter a proof threshold of 0.00 or more with up to two decimals, or leave it blank for none.');
        return;
      }
      send.proofThreshold = value === '' ? null : value;
    }
    for (const grade of GRADES) {
      const edited = taken[`proof-threshold-${grade}`];
      if (edited === null) continue;
      const value = edited.trim();
      if (value !== '' && !AMOUNT.test(value)) {
        setError(`Enter grade ${grade}'s proof threshold of 0.00 or more with up to two decimals, or leave it blank for the sheet's.`);
        return;
      }
      send.gradeProof = { ...(send.gradeProof ?? {}), [grade]: value === '' ? null : value };
    }
    if (taken['note-threshold'] !== null) {
      const value = taken['note-threshold'].trim();
      if (value !== '' && !AMOUNT.test(value)) {
        setError('Enter a note threshold of 0.00 or more with up to two decimals, or leave it blank for none.');
        return;
      }
      send.noteThreshold = value === '' ? null : value;
    }
    if (taken['review-threshold'] !== null) {
      const value = taken['review-threshold'].trim();
      if (value !== '' && !AMOUNT.test(value)) {
        setError('Enter a review threshold of 0.00 or more with up to two decimals, or leave it blank for none.');
        return;
      }
      send.reviewThreshold = value === '' ? null : value;
    }
    if (taken['rounding'] !== null) {
      const value = taken['rounding'].trim();
      if (value !== '' && !(ROUNDING_MODES as readonly string[]).includes(value)) {
        setError(`Enter a rounding mode (${ROUNDING_MODES.join(' or ')}), or leave it blank for none.`);
        return;
      }
      send.rounding = value === '' ? null : value;
    }
    for (const action of PERM_ACTIONS) {
      const edited = edits.perms[action] ?? null;
      if (edited === null) continue;
      const value = edited.trim();
      if (!isRolesList(value)) {
        setError(`Enter who may ${action} as roles separated by commas (${ROLES.join(', ')}), or leave it blank for the standing rule.`);
        return;
      }
      send.perms = { ...(send.perms ?? {}), [action]: value };
    }
    if (
      send.perms === undefined &&
      send.proofThreshold === undefined &&
      send.gradeProof === undefined &&
      send.noteThreshold === undefined &&
      send.reviewThreshold === undefined &&
      send.rounding === undefined &&
      send.cap === undefined &&
      send.periodNumberingFrom === undefined &&
      send.graceDays === undefined &&
      send.escalateAfter === undefined &&
      send.reviewSla === undefined &&
      send.pendingSla === undefined &&
      send.maxOpen === undefined &&
      send.scoreMid === undefined &&
      send.scoreHigh === undefined &&
      send.scoreLog === undefined &&
      send.fiscalStartMonth === undefined &&
      send.pot === undefined &&
      send.alertThreshold === undefined &&
      send.proofKinds === undefined &&
      send.defaultGrade === undefined &&
      send.parent === undefined &&
      send.entryDate === undefined &&
      send.policyDate === undefined &&
      send.clerkLimit === undefined &&
      send.gradeClerk === undefined &&
      send.floor === undefined &&
      send.terms === undefined &&
      send.gradeTerms === undefined &&
      send.gradeGrace === undefined &&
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
        {fromField('clerk-limit')}{' '}
        {GRADES.map((grade) => (
          <span key={`clerk-limit-${grade}`}>
            <label>
              Grade {grade} clerk limit (blank: the sheet's){' '}
              <input
                data-testid={`setting-clerk-limit-${grade}`}
                inputMode="decimal"
                value={edits.gradeClerk[grade] ?? gradeClerkShown(settings, grade)}
                onFocus={() => (edits.gradeClerk[grade] ?? null) === null && changeGradeClerk(grade, gradeClerkShown(settings, grade))}
                onChange={(e) => changeGradeClerk(grade, e.target.value)}
              />
            </label>{' '}
            <span>
              now: <span data-testid={`setting-clerk-limit-${grade}-current`}>{gradeClerkShown(settings, grade)}</span>
            </span>{' '}
            {fromField(`clerk-limit-${grade}`)}{' '}
          </span>
        ))}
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
        {fromField('floor')}{' '}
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
        {fromField('terms')}{' '}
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
            {fromField(`terms-${grade}`)}{' '}
          </span>
        ))}
        {GRADES.map((grade) => (
          <span key={`grace-${grade}`}>
            <label>
              Grade {grade} grace days (blank: none){' '}
              <input
                data-testid={`setting-grace-${grade}`}
                inputMode="numeric"
                value={edits.gradeGrace[grade] ?? gradeGraceShown(settings, grade)}
                onFocus={() => (edits.gradeGrace[grade] ?? null) === null && changeGradeGrace(grade, gradeGraceShown(settings, grade))}
                onChange={(e) => changeGradeGrace(grade, e.target.value)}
              />
            </label>{' '}
            <span>
              now: <span data-testid={`setting-grace-${grade}-current`}>{gradeGraceShown(settings, grade)}</span>
            </span>{' '}
            {fromField(`grace-${grade}`)}{' '}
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
        {fromField('late-pct')}{' '}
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
          Entry date (new claims default to it; blank: off, the sheet's today){' '}
          <input
            data-testid="setting-entry-date"
            placeholder="yyyy-mm-dd"
            value={edits.entryDate ?? settings?.entryDate ?? ''}
            onFocus={() => edits.entryDate === null && change({ entryDate: settings?.entryDate ?? '' })}
            onChange={(e) => change({ entryDate: e.target.value })}
          />
        </label>{' '}
        <span>
          now: <span data-testid="setting-entry-date-current">{settings?.entryDate ?? ''}</span>
        </span>{' '}
        <label>
          Grace days (periods close this many days after their end; blank: off){' '}
          <input
            data-testid="setting-grace-days"
            inputMode="numeric"
            value={edits.graceDays ?? graceShown}
            onFocus={() => edits.graceDays === null && change({ graceDays: graceShown })}
            onChange={(e) => change({ graceDays: e.target.value })}
          />
        </label>{' '}
        <span>
          now: <span data-testid="setting-grace-days-current">{graceShown}</span>
        </span>{' '}
        <label>
          Escalate after (days since the previous reminder; blank: off){' '}
          <input
            data-testid="setting-escalate-after"
            inputMode="numeric"
            value={edits.escalateAfter ?? escalateShown}
            onFocus={() => edits.escalateAfter === null && change({ escalateAfter: escalateShown })}
            onChange={(e) => change({ escalateAfter: e.target.value })}
          />
        </label>{' '}
        <span>
          now: <span data-testid="setting-escalate-after-current">{escalateShown}</span>
        </span>{' '}
        <label>
          Review SLA (days a claim may wait in REVIEW; blank: none){' '}
          <input
            data-testid="setting-review-sla"
            inputMode="numeric"
            value={edits.reviewSla ?? reviewSlaShown}
            onFocus={() => edits.reviewSla === null && change({ reviewSla: reviewSlaShown })}
            onChange={(e) => change({ reviewSla: e.target.value })}
          />
        </label>{' '}
        <span>
          now: <span data-testid="setting-review-sla-current">{reviewSlaShown}</span>
        </span>{' '}
        <label>
          Pending SLA (days a claim may wait in PENDING; blank: none){' '}
          <input
            data-testid="setting-pending-sla"
            inputMode="numeric"
            value={edits.pendingSla ?? pendingSlaShown}
            onFocus={() => edits.pendingSla === null && change({ pendingSla: pendingSlaShown })}
            onChange={(e) => change({ pendingSla: e.target.value })}
          />
        </label>{' '}
        <span>
          now: <span data-testid="setting-pending-sla-current">{pendingSlaShown}</span>
        </span>{' '}
        <label>
          Max open claims per person (OPEN or PENDING; blank: none){' '}
          <input
            data-testid="setting-max-open"
            inputMode="numeric"
            value={edits.maxOpen ?? maxOpenShown}
            onFocus={() => edits.maxOpen === null && change({ maxOpen: maxOpenShown })}
            onChange={(e) => change({ maxOpen: e.target.value })}
          />
        </label>{' '}
        <span>
          now: <span data-testid="setting-max-open-current">{maxOpenShown}</span>
        </span>{' '}
        <label>
          Score mid threshold (whole number; blank: none){' '}
          <input
            data-testid="setting-score-mid"
            inputMode="numeric"
            value={edits.scoreMid ?? scoreMidShown}
            onFocus={() => edits.scoreMid === null && change({ scoreMid: scoreMidShown })}
            onChange={(e) => change({ scoreMid: e.target.value })}
          />
        </label>{' '}
        <span>
          now: <span data-testid="setting-score-mid-current">{scoreMidShown}</span>
        </span>{' '}
        <label>
          Score high threshold (whole number; blank: none){' '}
          <input
            data-testid="setting-score-high"
            inputMode="numeric"
            value={edits.scoreHigh ?? scoreHighShown}
            onFocus={() => edits.scoreHigh === null && change({ scoreHigh: scoreHighShown })}
            onChange={(e) => change({ scoreHigh: e.target.value })}
          />
        </label>{' '}
        <span>
          now: <span data-testid="setting-score-high-current">{scoreHighShown}</span>
        </span>{' '}
        <label>
          Score log (on; blank: off){' '}
          <input
            data-testid="setting-score-log"
            value={edits.scoreLog ?? scoreLogShown}
            onFocus={() => edits.scoreLog === null && change({ scoreLog: scoreLogShown })}
            onChange={(e) => change({ scoreLog: e.target.value })}
          />
        </label>{' '}
        <span>
          now: <span data-testid="setting-score-log-current">{scoreLogShown}</span>
        </span>{' '}
        <label>
          Fiscal year start month (1 to 12){' '}
          <input
            data-testid="setting-fiscal-start-month"
            inputMode="numeric"
            value={edits.fiscalStartMonth ?? fiscalShown}
            onFocus={() => edits.fiscalStartMonth === null && change({ fiscalStartMonth: fiscalShown })}
            onChange={(e) => change({ fiscalStartMonth: e.target.value })}
          />
        </label>{' '}
        <span>
          now: <span data-testid="setting-fiscal-start-month-current">{fiscalShown}</span>
        </span>{' '}
        <label>
          Pot (shared out over each balanced pool; blank: none){' '}
          <input
            data-testid="setting-pot"
            inputMode="decimal"
            value={edits.pot ?? settings?.pot ?? ''}
            onFocus={() => edits.pot === null && change({ pot: settings?.pot ?? '' })}
            onChange={(e) => change({ pot: e.target.value })}
          />
        </label>{' '}
        <span>
          now: <span data-testid="setting-pot-current">{settings?.pot ?? ''}</span>
        </span>{' '}
        <label>
          Alert threshold (a due-total crossing above it is alerted; blank: off){' '}
          <input
            data-testid="setting-alert-threshold"
            inputMode="decimal"
            value={edits.alertThreshold ?? settings?.alertThreshold ?? ''}
            onFocus={() => edits.alertThreshold === null && change({ alertThreshold: settings?.alertThreshold ?? '' })}
            onChange={(e) => change({ alertThreshold: e.target.value })}
          />
        </label>{' '}
        <span>
          now: <span data-testid="setting-alert-threshold-current">{settings?.alertThreshold ?? ''}</span>
        </span>{' '}
        <label>
          Proof kinds (receipt, photo: a claim above the proof threshold needs a proof of each; blank: none){' '}
          <input
            data-testid="setting-proof-kinds"
            value={edits.proofKinds ?? settings?.proofKinds ?? ''}
            onFocus={() => edits.proofKinds === null && change({ proofKinds: settings?.proofKinds ?? '' })}
            onChange={(e) => change({ proofKinds: e.target.value })}
          />
        </label>{' '}
        <span>
          now: <span data-testid="setting-proof-kinds-current">{settings?.proofKinds ?? ''}</span>
        </span>{' '}
        <label>
          Default grade (a quick-added person, or an imported line with a blank grade, takes it; blank: A){' '}
          <input
            data-testid="setting-default-grade"
            value={edits.defaultGrade ?? settings?.defaultGrade ?? ''}
            onFocus={() => edits.defaultGrade === null && change({ defaultGrade: settings?.defaultGrade ?? '' })}
            onChange={(e) => change({ defaultGrade: e.target.value })}
          />
        </label>{' '}
        <span>
          now: <span data-testid="setting-default-grade-current">{settings?.defaultGrade ?? ''}</span>
        </span>{' '}
        <label>
          Parent sheet (rates stand in where this sheet has none; blank: none){' '}
          <input
            data-testid="setting-parent"
            value={edits.parent ?? settings?.parent ?? ''}
            onFocus={() => edits.parent === null && change({ parent: settings?.parent ?? '' })}
            onChange={(e) => change({ parent: e.target.value })}
          />
        </label>{' '}
        <span>
          now: <span data-testid="setting-parent-current">{settings?.parent ?? ''}</span>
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
        {fromField('cap')}{' '}
        <label>
          Proof threshold (a claim due above it needs a proof to settle; blank: none){' '}
          <input
            data-testid="setting-proof-threshold"
            inputMode="decimal"
            value={edits.proofThreshold ?? settings?.proofThreshold ?? ''}
            onFocus={() => edits.proofThreshold === null && change({ proofThreshold: settings?.proofThreshold ?? '' })}
            onChange={(e) => change({ proofThreshold: e.target.value })}
          />
        </label>{' '}
        <span>
          now: <span data-testid="setting-proof-threshold-current">{settings?.proofThreshold ?? ''}</span>
        </span>{' '}
        {fromField('proof-threshold')}{' '}
        {GRADES.map((grade) => (
          <span key={`proof-threshold-${grade}`}>
            <label>
              Grade {grade} proof threshold (blank: the sheet's){' '}
              <input
                data-testid={`setting-proof-threshold-${grade}`}
                inputMode="decimal"
                value={edits.gradeProof[grade] ?? gradeProofShown(settings, grade)}
                onFocus={() => (edits.gradeProof[grade] ?? null) === null && changeGradeProof(grade, gradeProofShown(settings, grade))}
                onChange={(e) => changeGradeProof(grade, e.target.value)}
              />
            </label>{' '}
            <span>
              now: <span data-testid={`setting-proof-threshold-${grade}-current`}>{gradeProofShown(settings, grade)}</span>
            </span>{' '}
            {fromField(`proof-threshold-${grade}`)}{' '}
          </span>
        ))}
        <label>
          Note threshold (a claim due above it needs a note to open; blank: none){' '}
          <input
            data-testid="setting-note-threshold"
            inputMode="decimal"
            value={edits.noteThreshold ?? settings?.noteThreshold ?? ''}
            onFocus={() => edits.noteThreshold === null && change({ noteThreshold: settings?.noteThreshold ?? '' })}
            onChange={(e) => change({ noteThreshold: e.target.value })}
          />
        </label>{' '}
        <span>
          now: <span data-testid="setting-note-threshold-current">{settings?.noteThreshold ?? ''}</span>
        </span>{' '}
        {fromField('note-threshold')}{' '}
        <label>
          Review threshold (a claim due above it goes to REVIEW when opened; blank: none){' '}
          <input
            data-testid="setting-review-threshold"
            inputMode="decimal"
            value={edits.reviewThreshold ?? settings?.reviewThreshold ?? ''}
            onFocus={() => edits.reviewThreshold === null && change({ reviewThreshold: settings?.reviewThreshold ?? '' })}
            onChange={(e) => change({ reviewThreshold: e.target.value })}
          />
        </label>{' '}
        <span>
          now: <span data-testid="setting-review-threshold-current">{settings?.reviewThreshold ?? ''}</span>
        </span>{' '}
        {fromField('review-threshold')}{' '}
        <label>
          Rounding mode ({ROUNDING_MODES.join(' or ')}; blank: none, the policy date decides){' '}
          <input
            data-testid="setting-rounding"
            value={edits.rounding ?? settings?.rounding ?? ''}
            onFocus={() => edits.rounding === null && change({ rounding: settings?.rounding ?? '' })}
            onChange={(e) => change({ rounding: e.target.value })}
          />
        </label>{' '}
        <span>
          now: <span data-testid="setting-rounding-current">{settings?.rounding ?? ''}</span>
        </span>{' '}
        {fromField('rounding')}{' '}
        <fieldset data-testid="settings-permissions">
          <legend>Who may (roles separated by commas; blank: the standing rule)</legend>
          {PERM_ACTIONS.map((action) => (
            <span key={action}>
              <label>
                {action}{' '}
                <input
                  data-testid={`setting-perm-${action}`}
                  placeholder={action === 'reassign' || action === 'reopen' ? 'steward' : action === 'today' ? 'clerk,steward,restricted' : 'clerk,steward'}
                  value={edits.perms[action] ?? permShown(action)}
                  onFocus={() => (edits.perms[action] ?? null) === null && changePerm(action, permShown(action))}
                  onChange={(e) => changePerm(action, e.target.value)}
                />
              </label>{' '}
              <span>
                now: <span data-testid={`setting-perm-${action}-current`}>{permShown(action)}</span>
              </span>{' '}
            </span>
          ))}
        </fieldset>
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
