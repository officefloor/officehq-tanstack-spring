import { useState } from 'react';
import { poolsKey } from '../pools/usePools';
import { periodsKey } from '../periods/usePeriods';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { SheetBody } from '../../slots/defs/sheetBody';
import { GRADES } from '../people/usePeople';
import { ratesKey } from '../rates/useRates';
import { delegationsKey, rolesKey, settingsKey, useDelegations, useRoles, useSettings, type DelegationView, type RoleView, type SettingsView } from './useAccess';

const ROLES = ['clerk', 'steward', 'viewer', 'restricted'];
const LIMIT = /^\d{1,12}(\.\d{1,2})?$/;

// The sheet's settings: its clerk limit (two decimals; blank for no limit) — a clerk settles a claim
// only when its due is at or below it — and its floor (two decimals): a claim's live due is at least
// the floor; its terms (whole days): a claim's due-by is its date plus the terms; and its late
// percent (two decimals): an overdue claim gains it of its figure per full 30 days overdue. Saving
// sends only the settings whose field was used (focused or typed in), so saving one
// leaves the other as it is.
// Its policy date (YYYY-MM-DD; blank: the sheet's today): a claim dated before it rounds half up,
// one dated on or after it half to even.
// Its period-numbering-from date (YYYY-MM-DD; blank: off): while the sheet's today is on or after it,
// a claim opened is numbered within its period (<period>-<n>; X-<n> for a claim in no period).
// Its entry date (YYYY-MM-DD; blank: off): while set, a new claim given no date (the claim form, the
// quick-add bar, a pasted line with a blank date, a correction) is dated it instead of the sheet's today.
// Each grade's own terms (whole days; blank: the sheet's terms). A claim's due-by is fixed when it is
// created: its date plus the terms of its person's grade on its date.
// Each grade's grace days (whole days; blank: none), dated like the floor: a claim whose person's grade
// on its date has grace in force on that date is overdue only once its due-by plus the grace is before
// the sheet's today, and its late charge's 30-day boundaries count from there. Its due-by is unchanged.
// Its parent sheet (a sheet id; blank: none; not dated): a grade with no rate in force on a date on this
// sheet takes the parent's rate for that grade and date, then the parent's parent's, up to three levels up.
// It must be a sheet that has been loaded, not this sheet, and not one that has this sheet as an ancestor.
// Its cap (two decimals; blank: none): a person's due-total is at most it, the rest shown as their excess.
// Its proof threshold (two decimals; blank: none): a claim whose due is above the threshold in force on
// its date cannot be settled or approved while it has no proofs.
// Each grade's own proof threshold (two decimals; blank: none), dated like the floor: for a claim, the
// threshold in force is its person's grade's threshold in force on the claim's date when one is set,
// else the sheet's.
// Its note threshold (two decimals; blank: none): a claim whose due is above the threshold in force on
// its date cannot be opened while its note is empty.
// Its review threshold (two decimals; blank: none): a claim whose due is above the threshold in force on
// its date goes to REVIEW when opened, for a steward to review before it is OPEN.
// Its review SLA (whole days; blank: none; not dated): a REVIEW claim whose review day plus the SLA is
// before the sheet's today is late for review.
// Its pending SLA (whole days; blank: none; not dated): a PENDING claim whose pending day (the sheet's
// today when it last went to PENDING) plus the SLA is before the sheet's today is late pending.
// The settings that carry a figure are dated: each is saved from a from-date (blank: the sheet's
// today), keeping the values recorded from other dates; the panel shows the value in force on the
// sheet's today. The policy date, the period-numbering-from date, the entry date and the grace days are not dated.
// Its fiscal year start month (1 to 12; 1 unless set; not dated): each period shows the fiscal year its
// from-date falls in, FY<yyyy> by the calendar year of that fiscal year's first day.
// Its grace days (whole days; blank: off): when the sheet's today changes, each open period whose
// to-date plus the grace days is before the new today closes, as a close by hand would.
type Dated = 'rounding' | 'clerkLimit' | 'clerkLimitA' | 'clerkLimitB' | 'clerkLimitC' | 'floor' | 'terms' | 'latePct' | 'termsA' | 'termsB' | 'termsC' | 'cap' | 'proofThreshold' | 'proofThresholdA' | 'proofThresholdB' | 'proofThresholdC' | 'noteThreshold' | 'reviewThreshold' | 'graceA' | 'graceB' | 'graceC';
const DATED: Dated[] = ['clerkLimit', 'clerkLimitA', 'clerkLimitB', 'clerkLimitC', 'floor', 'terms', 'termsA', 'termsB', 'termsC', 'latePct', 'cap', 'proofThreshold', 'proofThresholdA', 'proofThresholdB', 'proofThresholdC', 'noteThreshold', 'reviewThreshold', 'graceA', 'graceB', 'graceC', 'rounding'];
// Its rounding mode (half-up or half-even; blank: none; dated): a claim whose date has one in force rounds
// every live figure by it; one with none rounds by the policy date.
const ROUNDING = /^(half-up|half-even)$/;
// Proof kinds: a comma separated list of receipt and photo.
const PROOF_KINDS = /^\s*(receipt|photo)\s*(,\s*(receipt|photo)\s*)*$/;
// Default grade (not dated): the grade quick-add gives a new person, and an import line with a blank
// grade takes; one of the grades; blank: A.
const DEFAULT_GRADE = /^[A-Z]{1,3}$/;
// Its permission matrix (not dated): for each of open, settle, void, reassign, close, reopen and today, the
// roles that may take it, comma separated (e.g. clerk,steward); blank keeps the standing rule (open,
// settle, void and close by clerk and steward; reassign and reopen by steward). It also covers who may
// change the sheet's today (standing rule: anyone but a viewer).
type Perm = 'permOpen' | 'permSettle' | 'permVoid' | 'permReassign' | 'permClose' | 'permReopen' | 'permToday';
const PERMS: { key: Perm; action: string; standing: string }[] = [
  { key: 'permOpen', action: 'open', standing: 'clerk,steward' },
  { key: 'permSettle', action: 'settle', standing: 'clerk,steward' },
  { key: 'permVoid', action: 'void', standing: 'clerk,steward' },
  { key: 'permReassign', action: 'reassign', standing: 'steward' },
  { key: 'permClose', action: 'close', standing: 'clerk,steward' },
  { key: 'permReopen', action: 'reopen', standing: 'steward' },
  { key: 'permToday', action: 'today', standing: 'clerk,restricted,steward' },
];
const PERM_ROLES = /^\s*(clerk|steward|viewer|restricted)\s*(,\s*(clerk|steward|viewer|restricted)\s*)*$/;
type FromKey = `${Dated}From`;
const fromKey = (k: Dated) => `${k}From` as FromKey;
type SettingFields = { clerkLimit: string | null; clerkLimitA: string | null; clerkLimitB: string | null; clerkLimitC: string | null; floor: string | null; terms: string | null; latePct: string | null; policyDate: string | null; periodNumberingFrom: string | null; entryDate: string | null; graceDays: string | null; escalateAfter: string | null; reviewSla: string | null; pendingSla: string | null; maxOpen: string | null; scoreLog: string | null; scoreMid: string | null; scoreHigh: string | null; proofKinds: string | null; defaultGrade: string | null; pot: string | null; alertThreshold: string | null; fiscalStartMonth: string | null; termsA: string | null; termsB: string | null; termsC: string | null; cap: string | null; proofThreshold: string | null; proofThresholdA: string | null; proofThresholdB: string | null; proofThresholdC: string | null; noteThreshold: string | null; reviewThreshold: string | null; graceA: string | null; graceB: string | null; graceC: string | null; rounding: string | null; parent: string | null } & Record<FromKey, string> & Record<Perm, string | null>;
const UNTOUCHED: SettingFields = {
  clerkLimit: null, clerkLimitA: null, clerkLimitB: null, clerkLimitC: null, floor: null, terms: null, latePct: null, policyDate: null, periodNumberingFrom: null, entryDate: null, graceDays: null, escalateAfter: null, reviewSla: null, pendingSla: null, maxOpen: null, scoreLog: null, scoreMid: null, scoreHigh: null, proofKinds: null, defaultGrade: null, pot: null, alertThreshold: null, fiscalStartMonth: null, termsA: null, termsB: null, termsC: null, cap: null, proofThreshold: null, proofThresholdA: null, proofThresholdB: null, proofThresholdC: null, noteThreshold: null, reviewThreshold: null, graceA: null, graceB: null, graceC: null, rounding: null, parent: null,
  permOpen: null, permSettle: null, permVoid: null, permReassign: null, permClose: null, permReopen: null, permToday: null,
  clerkLimitFrom: '', clerkLimitAFrom: '', clerkLimitBFrom: '', clerkLimitCFrom: '', floorFrom: '', termsFrom: '', latePctFrom: '', termsAFrom: '', termsBFrom: '', termsCFrom: '', capFrom: '', proofThresholdFrom: '', proofThresholdAFrom: '', proofThresholdBFrom: '', proofThresholdCFrom: '', noteThresholdFrom: '', reviewThresholdFrom: '', graceAFrom: '', graceBFrom: '', graceCFrom: '', roundingFrom: '',
};
const gradeTermsKey = (g: string) => `terms${g}` as 'termsA' | 'termsB' | 'termsC';
const DATE = /^\d{4}-\d{2}-\d{2}$/;
const TERMS = /^\d{1,5}$/;
const WHOLE = /^-?\d{1,9}$/;
const MONTH = /^(0?[1-9]|1[0-2])$/;
const gradeGraceKey = (g: string) => `grace${g}` as 'graceA' | 'graceB' | 'graceC';
const gradeClerkLimitKey = (g: string) => `clerkLimit${g}` as 'clerkLimitA' | 'clerkLimitB' | 'clerkLimitC';
const gradeProofKey = (g: string) => `proofThreshold${g}` as 'proofThresholdA' | 'proofThresholdB' | 'proofThresholdC';

function Settings({ sheetId, user }: { sheetId: string; user: string }) {
  const settings = useSettings(sheetId);
  const [fields, setFields] = useState<SettingFields>(UNTOUCHED);
  const queryClient = useQueryClient();
  const save = useSingleFlightMutation({
    mutationFn: (f: SettingFields) => {
      const values: (keyof SettingFields)[] = [...DATED, 'policyDate', 'periodNumberingFrom', 'entryDate', 'graceDays', 'escalateAfter', 'reviewSla', 'pendingSla', 'maxOpen', 'scoreLog', 'scoreMid', 'scoreHigh', 'proofKinds', 'defaultGrade', 'pot', 'alertThreshold', 'fiscalStartMonth', 'parent', ...PERMS.map((p) => p.key)];
      if (values.every((k) => f[k] === null)) return Promise.reject(new Error('nothing to save'));
      if (f.clerkLimit !== null && f.clerkLimit !== '' && !LIMIT.test(f.clerkLimit)) return Promise.reject(new Error('invalid limit'));
      if (GRADES.some((g) => { const v = f[gradeClerkLimitKey(g)]; return v !== null && v !== '' && !LIMIT.test(v); })) return Promise.reject(new Error('invalid grade clerk limit'));
      if (f.floor !== null && !LIMIT.test(f.floor)) return Promise.reject(new Error('invalid floor'));
      if (f.terms !== null && !TERMS.test(f.terms)) return Promise.reject(new Error('invalid terms'));
      if (GRADES.some((g) => { const v = f[gradeTermsKey(g)]; return v !== null && v !== '' && !TERMS.test(v); })) return Promise.reject(new Error('invalid grade terms'));
      if (GRADES.some((g) => { const v = f[gradeGraceKey(g)]; return v !== null && v !== '' && !TERMS.test(v); })) return Promise.reject(new Error('invalid grade grace days'));
      if (f.latePct !== null && !LIMIT.test(f.latePct)) return Promise.reject(new Error('invalid late percent'));
      if (f.cap !== null && f.cap !== '' && !LIMIT.test(f.cap)) return Promise.reject(new Error('invalid cap'));
      if (f.proofThreshold !== null && f.proofThreshold !== '' && !LIMIT.test(f.proofThreshold)) return Promise.reject(new Error('invalid proof threshold'));
      if (GRADES.some((g) => { const v = f[gradeProofKey(g)]; return v !== null && v !== '' && !LIMIT.test(v); })) return Promise.reject(new Error('invalid grade proof threshold'));
      if (f.noteThreshold !== null && f.noteThreshold !== '' && !LIMIT.test(f.noteThreshold)) return Promise.reject(new Error('invalid note threshold'));
      if (f.reviewThreshold !== null && f.reviewThreshold !== '' && !LIMIT.test(f.reviewThreshold)) return Promise.reject(new Error('invalid review threshold'));
      if (f.rounding !== null && f.rounding !== '' && !ROUNDING.test(f.rounding)) return Promise.reject(new Error('invalid rounding mode: half-up or half-even'));
      if (f.policyDate !== null && f.policyDate !== '' && !DATE.test(f.policyDate)) return Promise.reject(new Error('invalid policy date'));
      if (f.periodNumberingFrom !== null && f.periodNumberingFrom !== '' && !DATE.test(f.periodNumberingFrom)) return Promise.reject(new Error('invalid period numbering date'));
      if (f.entryDate !== null && f.entryDate !== '' && !DATE.test(f.entryDate)) return Promise.reject(new Error('invalid entry date'));
      if (f.graceDays !== null && f.graceDays !== '' && !TERMS.test(f.graceDays)) return Promise.reject(new Error('invalid grace days'));
      if (f.escalateAfter !== null && f.escalateAfter !== '' && !TERMS.test(f.escalateAfter)) return Promise.reject(new Error('invalid escalation gap'));
      if (f.reviewSla !== null && f.reviewSla !== '' && !TERMS.test(f.reviewSla)) return Promise.reject(new Error('invalid review SLA'));
      if (f.pendingSla !== null && f.pendingSla.trim() !== '' && !TERMS.test(f.pendingSla.trim())) return Promise.reject(new Error('invalid pending SLA: a whole number of days'));
      if (f.maxOpen !== null && f.maxOpen.trim() !== '' && !TERMS.test(f.maxOpen.trim())) return Promise.reject(new Error('invalid maximum of open claims: a whole number'));
      if (f.scoreLog !== null && f.scoreLog.trim() !== '' && f.scoreLog.trim() !== 'on') return Promise.reject(new Error('invalid score log: on or blank'));
      if (f.scoreMid !== null && f.scoreMid !== '' && !WHOLE.test(f.scoreMid)) return Promise.reject(new Error('invalid mid score threshold'));
      if (f.scoreHigh !== null && f.scoreHigh !== '' && !WHOLE.test(f.scoreHigh)) return Promise.reject(new Error('invalid high score threshold'));
      if (f.proofKinds !== null && f.proofKinds !== '' && !PROOF_KINDS.test(f.proofKinds)) return Promise.reject(new Error('invalid proof kinds'));
      if (f.defaultGrade !== null && f.defaultGrade !== '' && !DEFAULT_GRADE.test(f.defaultGrade)) return Promise.reject(new Error('invalid default grade'));
      if (f.pot !== null && f.pot !== '' && !LIMIT.test(f.pot)) return Promise.reject(new Error('invalid pot'));
      if (f.alertThreshold !== null && f.alertThreshold !== '' && !LIMIT.test(f.alertThreshold)) return Promise.reject(new Error('invalid alert threshold'));
      if (f.fiscalStartMonth !== null && !MONTH.test(f.fiscalStartMonth)) return Promise.reject(new Error('invalid fiscal start month'));
      if (PERMS.some(({ key }) => { const v = f[key]; return v !== null && v !== '' && !PERM_ROLES.test(v); })) return Promise.reject(new Error('invalid roles'));
      if (DATED.some((k) => f[fromKey(k)] !== '' && !DATE.test(f[fromKey(k)]))) return Promise.reject(new Error('invalid from-date'));
      const body: Record<string, string | null> = { ...f };
      // A from-date goes only with the value it dates.
      for (const k of DATED) if (f[k] === null || f[fromKey(k)] === '') body[fromKey(k)] = null;
      return postJson<SettingsView>(`/api/sheets/${encodeURIComponent(sheetId)}/settings`, { ...body, user });
    },
    onSuccess: async (res) => {
      setFields(UNTOUCHED);
      queryClient.setQueryData(settingsKey(sheetId), res);
      await queryClient.invalidateQueries({ queryKey: settingsKey(sheetId) });
      // The pools' cuts follow the pot.
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
      // Each period's fiscal year follows the fiscal start month.
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
      // The rates a grade falls back on follow the parent sheet.
      await queryClient.invalidateQueries({ queryKey: ratesKey(sheetId) });
    },
  });
  const touch = (key: keyof SettingFields) => () => {
    if (fields[key] === null) setFields((f) => ({ ...f, [key]: '' }));
  };
  const changeFrom = (key: Dated) => (e: React.ChangeEvent<HTMLInputElement>) => {
    const value = e.target.value;
    setFields((f) => ({ ...f, [fromKey(key)]: value }));
    save.reset();
  };
  const fromInput = (key: Dated, testid: string) => (
    <label>
      {' '}from{' '}
      <input
        data-testid={testid}
        placeholder="YYYY-MM-DD; blank: today"
        value={fields[fromKey(key)]}
        onChange={changeFrom(key)}
      />
    </label>
  );
  const change = (key: keyof SettingFields) => (e: React.ChangeEvent<HTMLInputElement>) => {
    const value = e.target.value;
    setFields((f) => ({ ...f, [key]: value }));
    save.reset();
  };

  return (
    <section data-testid="settings-panel">
      <h2>Settings</h2>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          save.reset();
          save.mutate({
            clerkLimit: fields.clerkLimit?.trim() ?? null,
            clerkLimitA: fields.clerkLimitA?.trim() ?? null,
            clerkLimitB: fields.clerkLimitB?.trim() ?? null,
            clerkLimitC: fields.clerkLimitC?.trim() ?? null,
            floor: fields.floor?.trim() ?? null,
            terms: fields.terms?.trim() ?? null,
            latePct: fields.latePct?.trim() ?? null,
            policyDate: fields.policyDate?.trim() ?? null,
            periodNumberingFrom: fields.periodNumberingFrom?.trim() ?? null,
            entryDate: fields.entryDate?.trim() ?? null,
            graceDays: fields.graceDays?.trim() ?? null,
            escalateAfter: fields.escalateAfter?.trim() ?? null,
            reviewSla: fields.reviewSla?.trim() ?? null,
            pendingSla: fields.pendingSla?.trim() ?? null,
            maxOpen: fields.maxOpen?.trim() ?? null,
            scoreLog: fields.scoreLog?.trim() ?? null,
            scoreMid: fields.scoreMid?.trim() ?? null,
            scoreHigh: fields.scoreHigh?.trim() ?? null,
            proofKinds: fields.proofKinds?.trim() ?? null,
            defaultGrade: fields.defaultGrade?.trim() ?? null,
            pot: fields.pot?.trim() ?? null,
            alertThreshold: fields.alertThreshold?.trim() ?? null,
            fiscalStartMonth: fields.fiscalStartMonth?.trim() ?? null,
            parent: fields.parent?.trim() ?? null,
            termsA: fields.termsA?.trim() ?? null,
            termsB: fields.termsB?.trim() ?? null,
            termsC: fields.termsC?.trim() ?? null,
            cap: fields.cap?.trim() ?? null,
            proofThreshold: fields.proofThreshold?.trim() ?? null,
            proofThresholdA: fields.proofThresholdA?.trim() ?? null,
            proofThresholdB: fields.proofThresholdB?.trim() ?? null,
            proofThresholdC: fields.proofThresholdC?.trim() ?? null,
            noteThreshold: fields.noteThreshold?.trim() ?? null,
            reviewThreshold: fields.reviewThreshold?.trim() ?? null,
            graceA: fields.graceA?.trim() ?? null,
            graceB: fields.graceB?.trim() ?? null,
            graceC: fields.graceC?.trim() ?? null,
            rounding: fields.rounding?.trim() ?? null,
            clerkLimitFrom: fields.clerkLimitFrom.trim(),
            clerkLimitAFrom: fields.clerkLimitAFrom.trim(),
            clerkLimitBFrom: fields.clerkLimitBFrom.trim(),
            clerkLimitCFrom: fields.clerkLimitCFrom.trim(),
            floorFrom: fields.floorFrom.trim(),
            termsFrom: fields.termsFrom.trim(),
            latePctFrom: fields.latePctFrom.trim(),
            termsAFrom: fields.termsAFrom.trim(),
            termsBFrom: fields.termsBFrom.trim(),
            termsCFrom: fields.termsCFrom.trim(),
            capFrom: fields.capFrom.trim(),
            proofThresholdFrom: fields.proofThresholdFrom.trim(),
            proofThresholdAFrom: fields.proofThresholdAFrom.trim(),
            proofThresholdBFrom: fields.proofThresholdBFrom.trim(),
            proofThresholdCFrom: fields.proofThresholdCFrom.trim(),
            noteThresholdFrom: fields.noteThresholdFrom.trim(),
            reviewThresholdFrom: fields.reviewThresholdFrom.trim(),
            graceAFrom: fields.graceAFrom.trim(),
            graceBFrom: fields.graceBFrom.trim(),
            graceCFrom: fields.graceCFrom.trim(),
            roundingFrom: fields.roundingFrom.trim(),
            permOpen: fields.permOpen?.trim() ?? null,
            permSettle: fields.permSettle?.trim() ?? null,
            permVoid: fields.permVoid?.trim() ?? null,
            permReassign: fields.permReassign?.trim() ?? null,
            permClose: fields.permClose?.trim() ?? null,
            permReopen: fields.permReopen?.trim() ?? null,
            permToday: fields.permToday?.trim() ?? null,
          });
        }}
      >
        <p>
          Policy version: <strong data-testid="policy-version">{settings.data ? (settings.data.policyVersions ?? []).length : ''}</strong>
          {' · '}
          Clerk limit: <strong data-testid="setting-clerk-limit-current">{settings.data?.clerkLimit ?? ''}</strong>
          {GRADES.map((g) => (
            <span key={g}>
              {' · '}
              Grade {g} clerk limit: <strong data-testid={`setting-clerk-limit-${g}-current`}>{settings.data?.[gradeClerkLimitKey(g)] ?? ''}</strong>
            </span>
          ))}
          {' · '}
          Floor: <strong data-testid="setting-floor-current">{settings.data?.floor ?? ''}</strong>
          {' · '}
          Terms (days): <strong data-testid="setting-terms-current">{settings.data?.terms ?? ''}</strong>
          {GRADES.map((g) => (
            <span key={g}>
              {' · '}
              Grade {g} terms: <strong data-testid={`setting-terms-${g}-current`}>{settings.data?.[gradeTermsKey(g)] ?? ''}</strong>
            </span>
          ))}
          {' · '}
          Late %: <strong data-testid="setting-late-pct-current">{settings.data?.latePct ?? ''}</strong>
          {' · '}
          Policy date: <strong data-testid="setting-policy-date-current">{settings.data?.policyDate ?? ''}</strong>
          {' · '}
          Period numbering from:{' '}
          <strong data-testid="setting-period-numbering-from-current">{settings.data?.periodNumberingFrom ?? ''}</strong>
          {' · '}
          Entry date: <strong data-testid="setting-entry-date-current">{settings.data?.entryDate ?? ''}</strong>
          {' · '}
          Grace days: <strong data-testid="setting-grace-days-current">{settings.data?.graceDays ?? ''}</strong>
          {' · '}
          Escalate after: <strong data-testid="setting-escalate-after-current">{settings.data?.escalateAfter ?? ''}</strong>
          {' · '}
          Review SLA: <strong data-testid="setting-review-sla-current">{settings.data?.reviewSla ?? ''}</strong>
          {' · '}
          Pending SLA: <strong data-testid="setting-pending-sla-current">{settings.data?.pendingSla ?? ''}</strong>
          {' · '}
          Max open claims: <strong data-testid="setting-max-open-current">{settings.data?.maxOpen ?? ''}</strong>
          {' · '}
          Score log: <strong data-testid="setting-score-log-current">{settings.data?.scoreLog ?? ''}</strong>
          {' · '}
          Score mid: <strong data-testid="setting-score-mid-current">{settings.data?.scoreMid ?? ''}</strong>
          {' · '}
          Score high: <strong data-testid="setting-score-high-current">{settings.data?.scoreHigh ?? ''}</strong>
          {' · '}
          Proof kinds: <strong data-testid="setting-proof-kinds-current">{settings.data?.proofKinds ?? ''}</strong>
          {' · '}
          Default grade: <strong data-testid="setting-default-grade-current">{settings.data?.defaultGrade ?? ''}</strong>
          {' · '}
          Pot: <strong data-testid="setting-pot-current">{settings.data?.pot ?? ''}</strong>
          {' · '}
          Alert threshold: <strong data-testid="setting-alert-threshold-current">{settings.data?.alertThreshold ?? ''}</strong>
          {' · '}
          Fiscal year starts in month:{' '}
          <strong data-testid="setting-fiscal-start-month-current">{settings.data?.fiscalStartMonth ?? ''}</strong>
          {' · '}
          Parent sheet: <strong data-testid="setting-parent-current">{settings.data?.parent ?? ''}</strong>
          {GRADES.map((g) => (
            <span key={g}>
              {' · '}
              Grade {g} grace: <strong data-testid={`setting-grace-${g}-current`}>{settings.data?.[gradeGraceKey(g)] ?? ''}</strong>
            </span>
          ))}
          {' · '}
          Cap: <strong data-testid="setting-cap-current">{settings.data?.cap ?? ''}</strong>
          {' · '}
          Proof threshold: <strong data-testid="setting-proof-threshold-current">{settings.data?.proofThreshold ?? ''}</strong>
          {GRADES.map((g) => (
            <span key={g}>
              {' · '}
              Grade {g} proof threshold: <strong data-testid={`setting-proof-threshold-${g}-current`}>{settings.data?.[gradeProofKey(g)] ?? ''}</strong>
            </span>
          ))}
          {' · '}
          Note threshold: <strong data-testid="setting-note-threshold-current">{settings.data?.noteThreshold ?? ''}</strong>
          {' · '}
          Review threshold: <strong data-testid="setting-review-threshold-current">{settings.data?.reviewThreshold ?? ''}</strong>
          {' · '}
          Rounding: <strong data-testid="setting-rounding-current">{settings.data?.rounding ?? ''}</strong>
        </p>
        <p>
          Who may (blank: the standing rule):
          {PERMS.map(({ key, action, standing }) => (
            <span key={key}>
              {' · '}
              {action}: <strong data-testid={`setting-perm-${action}-current`} title={`standing rule: ${standing}`}>{settings.data?.[key] ?? ''}</strong>
            </span>
          ))}
        </p>
        <label>
          New clerk limit{' '}
          <input
            data-testid="setting-clerk-limit"
            inputMode="decimal"
            placeholder="blank: no limit"
            value={fields.clerkLimit ?? ''}
            onFocus={touch('clerkLimit')}
            onChange={change('clerkLimit')}
          />
        </label>
        {fromInput('clerkLimit', 'setting-clerk-limit-from')}{' '}
        {GRADES.map((g) => (
          <span key={g}>
            <label>
              New grade {g} clerk limit{' '}
              <input
                data-testid={`setting-clerk-limit-${g}`}
                inputMode="decimal"
                placeholder="blank: none (the sheet's)"
                value={fields[gradeClerkLimitKey(g)] ?? ''}
                onFocus={touch(gradeClerkLimitKey(g))}
                onChange={change(gradeClerkLimitKey(g))}
              />
            </label>
            {fromInput(gradeClerkLimitKey(g), `setting-clerk-limit-${g}-from`)}{' '}
          </span>
        ))}
        <label>
          New floor{' '}
          <input
            data-testid="setting-floor"
            inputMode="decimal"
            value={fields.floor ?? ''}
            onFocus={touch('floor')}
            onChange={change('floor')}
          />
        </label>
        {fromInput('floor', 'setting-floor-from')}{' '}
        <label>
          New terms (days){' '}
          <input
            data-testid="setting-terms"
            inputMode="numeric"
            value={fields.terms ?? ''}
            onFocus={touch('terms')}
            onChange={change('terms')}
          />
        </label>
        {fromInput('terms', 'setting-terms-from')}{' '}
        {GRADES.map((g) => (
          <span key={g}>
            <label>
              New grade {g} terms (days){' '}
              <input
                data-testid={`setting-terms-${g}`}
                inputMode="numeric"
                placeholder="blank: the sheet's terms"
                value={fields[gradeTermsKey(g)] ?? ''}
                onFocus={touch(gradeTermsKey(g))}
                onChange={change(gradeTermsKey(g))}
              />
            </label>
            {fromInput(gradeTermsKey(g), `setting-terms-${g}-from`)}{' '}
          </span>
        ))}
        {GRADES.map((g) => (
          <span key={g}>
            <label>
              New grade {g} grace (days){' '}
              <input
                data-testid={`setting-grace-${g}`}
                inputMode="numeric"
                placeholder="blank: none"
                value={fields[gradeGraceKey(g)] ?? ''}
                onFocus={touch(gradeGraceKey(g))}
                onChange={change(gradeGraceKey(g))}
              />
            </label>
            {fromInput(gradeGraceKey(g), `setting-grace-${g}-from`)}{' '}
          </span>
        ))}
        <label>
          New late %{' '}
          <input
            data-testid="setting-late-pct"
            inputMode="decimal"
            value={fields.latePct ?? ''}
            onFocus={touch('latePct')}
            onChange={change('latePct')}
          />
        </label>
        {fromInput('latePct', 'setting-late-pct-from')}{' '}
        <label>
          New policy date{' '}
          <input
            data-testid="setting-policy-date"
            placeholder="YYYY-MM-DD; blank: today"
            value={fields.policyDate ?? ''}
            onFocus={touch('policyDate')}
            onChange={change('policyDate')}
          />
        </label>{' '}
        <label>
          New period numbering from{' '}
          <input
            data-testid="setting-period-numbering-from"
            placeholder="YYYY-MM-DD; blank: off"
            value={fields.periodNumberingFrom ?? ''}
            onFocus={touch('periodNumberingFrom')}
            onChange={change('periodNumberingFrom')}
          />
        </label>{' '}
        <label>
          New entry date{' '}
          <input
            data-testid="setting-entry-date"
            placeholder="YYYY-MM-DD; blank: off"
            value={fields.entryDate ?? ''}
            onFocus={touch('entryDate')}
            onChange={change('entryDate')}
          />
        </label>{' '}
        <label>
          New grace days{' '}
          <input
            data-testid="setting-grace-days"
            inputMode="numeric"
            placeholder="whole days; blank: off"
            value={fields.graceDays ?? ''}
            onFocus={touch('graceDays')}
            onChange={change('graceDays')}
          />
        </label>{' '}
        <label>
          New escalation gap{' '}
          <input
            data-testid="setting-escalate-after"
            inputMode="numeric"
            placeholder="whole days; blank: off"
            value={fields.escalateAfter ?? ''}
            onFocus={touch('escalateAfter')}
            onChange={change('escalateAfter')}
          />
        </label>{' '}
        <label>
          New review SLA{' '}
          <input
            data-testid="setting-review-sla"
            inputMode="numeric"
            placeholder="whole days; blank: none"
            value={fields.reviewSla ?? ''}
            onFocus={touch('reviewSla')}
            onChange={change('reviewSla')}
          />
        </label>{' '}
        <label>
          New pending SLA{' '}
          <input
            data-testid="setting-pending-sla"
            inputMode="numeric"
            placeholder="whole days; blank: none"
            value={fields.pendingSla ?? ''}
            onFocus={touch('pendingSla')}
            onChange={change('pendingSla')}
          />
        </label>{' '}
        <label>
          New max open claims{' '}
          <input
            data-testid="setting-max-open"
            inputMode="numeric"
            placeholder="per person; blank: none"
            value={fields.maxOpen ?? ''}
            onFocus={touch('maxOpen')}
            onChange={change('maxOpen')}
          />
        </label>{' '}
        <label>
          New score log{' '}
          <input
            data-testid="setting-score-log"
            placeholder="on; blank: off"
            value={fields.scoreLog ?? ''}
            onFocus={touch('scoreLog')}
            onChange={change('scoreLog')}
          />
        </label>{' '}
        <label>
          New mid score{' '}
          <input
            data-testid="setting-score-mid"
            inputMode="numeric"
            placeholder="whole number; blank: none"
            value={fields.scoreMid ?? ''}
            onFocus={touch('scoreMid')}
            onChange={change('scoreMid')}
          />
        </label>{' '}
        <label>
          New high score{' '}
          <input
            data-testid="setting-score-high"
            inputMode="numeric"
            placeholder="whole number; blank: none"
            value={fields.scoreHigh ?? ''}
            onFocus={touch('scoreHigh')}
            onChange={change('scoreHigh')}
          />
        </label>{' '}
        <label>
          New proof kinds{' '}
          <input
            data-testid="setting-proof-kinds"
            placeholder="receipt,photo; blank: none"
            value={fields.proofKinds ?? ''}
            onFocus={touch('proofKinds')}
            onChange={change('proofKinds')}
          />
        </label>{' '}
        <label>
          New default grade{' '}
          <input
            data-testid="setting-default-grade"
            placeholder="A, B or C; blank: A"
            value={fields.defaultGrade ?? ''}
            onFocus={touch('defaultGrade')}
            onChange={change('defaultGrade')}
          />
        </label>{' '}
        <label>
          New pot{' '}
          <input
            data-testid="setting-pot"
            inputMode="decimal"
            placeholder="blank: none"
            value={fields.pot ?? ''}
            onFocus={touch('pot')}
            onChange={change('pot')}
          />
        </label>{' '}
        <label>
          New alert threshold{' '}
          <input
            data-testid="setting-alert-threshold"
            inputMode="decimal"
            placeholder="blank: off"
            value={fields.alertThreshold ?? ''}
            onFocus={touch('alertThreshold')}
            onChange={change('alertThreshold')}
          />
        </label>{' '}
        <label>
          New fiscal start month{' '}
          <input
            data-testid="setting-fiscal-start-month"
            inputMode="numeric"
            placeholder="1 to 12"
            value={fields.fiscalStartMonth ?? ''}
            onFocus={touch('fiscalStartMonth')}
            onChange={change('fiscalStartMonth')}
          />
        </label>{' '}
        <label>
          New parent sheet{' '}
          <input
            data-testid="setting-parent"
            placeholder="sheet id; blank: none"
            value={fields.parent ?? ''}
            onFocus={touch('parent')}
            onChange={change('parent')}
          />
        </label>{' '}
        <label>
          New cap{' '}
          <input
            data-testid="setting-cap"
            inputMode="decimal"
            placeholder="blank: no cap"
            value={fields.cap ?? ''}
            onFocus={touch('cap')}
            onChange={change('cap')}
          />
        </label>
        {fromInput('cap', 'setting-cap-from')}{' '}
        <label>
          New proof threshold{' '}
          <input
            data-testid="setting-proof-threshold"
            inputMode="decimal"
            placeholder="blank: none"
            value={fields.proofThreshold ?? ''}
            onFocus={touch('proofThreshold')}
            onChange={change('proofThreshold')}
          />
        </label>
        {fromInput('proofThreshold', 'setting-proof-threshold-from')}{' '}
        {GRADES.map((g) => (
          <span key={g}>
            <label>
              New grade {g} proof threshold{' '}
              <input
                data-testid={`setting-proof-threshold-${g}`}
                inputMode="decimal"
                placeholder="blank: none"
                value={fields[gradeProofKey(g)] ?? ''}
                onFocus={touch(gradeProofKey(g))}
                onChange={change(gradeProofKey(g))}
              />
            </label>
            {fromInput(gradeProofKey(g), `setting-proof-threshold-${g}-from`)}{' '}
          </span>
        ))}
        <label>
          New note threshold{' '}
          <input
            data-testid="setting-note-threshold"
            inputMode="decimal"
            placeholder="blank: none"
            value={fields.noteThreshold ?? ''}
            onFocus={touch('noteThreshold')}
            onChange={change('noteThreshold')}
          />
        </label>
        {fromInput('noteThreshold', 'setting-note-threshold-from')}{' '}
        <label>
          New review threshold{' '}
          <input
            data-testid="setting-review-threshold"
            inputMode="decimal"
            placeholder="blank: none"
            value={fields.reviewThreshold ?? ''}
            onFocus={touch('reviewThreshold')}
            onChange={change('reviewThreshold')}
          />
        </label>
        {fromInput('reviewThreshold', 'setting-review-threshold-from')}{' '}
        <label>
          New rounding{' '}
          <input
            data-testid="setting-rounding"
            placeholder="half-up or half-even; blank: none"
            value={fields.rounding ?? ''}
            onFocus={touch('rounding')}
            onChange={change('rounding')}
          />
        </label>
        {fromInput('rounding', 'setting-rounding-from')}{' '}
        {PERMS.map(({ key, action, standing }) => (
          <span key={key}>
            <label>
              Who may {action}{' '}
              <input
                data-testid={`setting-perm-${action}`}
                placeholder={`roles, comma separated; blank: ${standing}`}
                value={fields[key] ?? ''}
                onFocus={touch(key)}
                onChange={change(key)}
              />
            </label>{' '}
          </span>
        ))}
        <button type="submit" data-testid="settings-save" disabled={save.isPending}>
          Save settings
        </button>
        {save.isError && (
          <p role="alert" data-testid="settings-error">
            The clerk limit is a number of 0.00 or more with at most two decimals, or blank for no limit; a grade's clerk limit is a number of 0.00 or more with at most two decimals, or blank for none (the sheet's); the floor
            is a number of 0.00 or more with at most two decimals; the terms are a whole number of days; a grade's terms are a whole number of days, or blank for the sheet's terms; a grade's grace is a whole number of days, or blank for none; the late percent is a number of 0.00 or more with at most two decimals; the policy date is a date (YYYY-MM-DD), or blank for the sheet's today; the period numbering from-date is a date (YYYY-MM-DD), or blank for off; the cap is a number of 0.00 or more with at most two decimals, or blank for no cap; the proof threshold is a number of 0.00 or more with at most two decimals, or blank for none; a grade's proof threshold is a number of 0.00 or more with at most two decimals, or blank for none (the sheet's); the note threshold is a number of 0.00 or more with at most two decimals, or blank for none; the review threshold is a number of 0.00 or more with at most two decimals, or blank for none; the proof kinds are a comma separated list of kinds (receipt, photo), or blank for none; who may take an action is a comma separated list of roles (clerk, steward), or blank for the standing rule; the parent sheet is a sheet that has been loaded, not this sheet nor one that has it as an ancestor, or blank for none; a from-date is a date (YYYY-MM-DD), or blank for the sheet's today.
          </p>
        )}
      </form>
    </section>
  );
}

// The sheet's roles: each user name given one, and a form that gives a name a role (clerk or
// steward). Any name not listed is a clerk. An unknown role is refused with the form's error.
function Roles({ sheetId, user }: { sheetId: string; user: string }) {
  const roles = useRoles(sheetId);
  const [fields, setFields] = useState({ name: '', role: '' });
  const queryClient = useQueryClient();
  const save = useSingleFlightMutation({
    mutationFn: (f: { name: string; role: string }) => {
      if (f.name === '' || !ROLES.includes(f.role)) return Promise.reject(new Error('invalid role'));
      return postJson<RoleView>(`/api/sheets/${encodeURIComponent(sheetId)}/roles`, { ...f, user });
    },
    onSuccess: async () => {
      setFields({ name: '', role: '' });
      await queryClient.invalidateQueries({ queryKey: rolesKey(sheetId) });
    },
  });
  const change = (key: 'name' | 'role') => (e: React.ChangeEvent<HTMLInputElement>) => {
    setFields({ ...fields, [key]: e.target.value });
    save.reset();
  };

  return (
    <section data-testid="roles-panel">
      <h2>Roles</h2>
      <table data-testid="role-list">
        <thead>
          <tr>
            <th>User</th>
            <th>Role</th>
          </tr>
        </thead>
        <tbody>
          {(roles.data ?? []).map((r) => (
            <tr key={r.name} data-testid={`role-row-${r.name}`}>
              <td data-testid="role-user">{r.name}</td>
              <td data-testid="role-value">{r.role}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <form
        data-testid="role-form"
        onSubmit={(e) => {
          e.preventDefault();
          save.reset();
          save.mutate({ name: fields.name.trim(), role: fields.role.trim() });
        }}
      >
        <label>
          User <input data-testid="role-form-user" value={fields.name} onChange={change('name')} />
        </label>{' '}
        <label>
          Role{' '}
          <input data-testid="role-form-role" list="role-options" value={fields.role} onChange={change('role')} />
          <datalist id="role-options">
            {ROLES.map((r) => (
              <option key={r} value={r} />
            ))}
          </datalist>
        </label>{' '}
        <button type="submit" data-testid="role-form-submit" disabled={save.isPending}>
          Set role
        </button>
        {save.isError && (
          <p role="alert" data-testid="role-form-error">
            A role needs a user name and is clerk, steward, viewer or restricted; a viewer may set no role.
          </p>
        )}
      </form>
    </section>
  );
}

// The sheet's delegations: a steward delegates the steward role to a user from a from-date to a
// to-date (inclusive; blank: the sheet's today); while the sheet's today is inside the range, the
// user acts as a steward in every rule. Anyone but a steward, or a to-date before the from-date, is
// refused with the form's error.
type DelegateFields = { name: string; from: string; to: string };
const NO_DELEGATE: DelegateFields = { name: '', from: '', to: '' };

function Delegations({ sheetId, user }: { sheetId: string; user: string }) {
  const delegations = useDelegations(sheetId);
  const [fields, setFields] = useState<DelegateFields>(NO_DELEGATE);
  const queryClient = useQueryClient();
  const save = useSingleFlightMutation({
    mutationFn: (f: DelegateFields) => {
      if (f.name === '') return Promise.reject(new Error('no user'));
      if ((f.from !== '' && !DATE.test(f.from)) || (f.to !== '' && !DATE.test(f.to))) return Promise.reject(new Error('invalid date'));
      if (f.from !== '' && f.to !== '' && f.to < f.from) return Promise.reject(new Error('to before from'));
      return postJson<DelegationView>(`/api/sheets/${encodeURIComponent(sheetId)}/delegations`, { ...f, user });
    },
    onSuccess: async () => {
      setFields(NO_DELEGATE);
      await queryClient.invalidateQueries({ queryKey: delegationsKey(sheetId) });
    },
  });
  const change = (key: keyof DelegateFields) => (e: React.ChangeEvent<HTMLInputElement>) => {
    const value = e.target.value;
    setFields((f) => ({ ...f, [key]: value }));
    save.reset();
  };

  return (
    <section data-testid="delegations-panel">
      <h2>Delegations</h2>
      <ul data-testid="delegate-list">
        {(delegations.data ?? []).map((d) => (
          <li key={d.id} data-testid="delegate-line">
            {d.by} delegates steward to {d.name} from {d.from} to {d.to}
          </li>
        ))}
      </ul>
      <form
        data-testid="delegate-form"
        onSubmit={(e) => {
          e.preventDefault();
          save.reset();
          save.mutate({ name: fields.name.trim(), from: fields.from.trim(), to: fields.to.trim() });
        }}
      >
        <label>
          User <input data-testid="delegate-user" value={fields.name} onChange={change('name')} />
        </label>{' '}
        <label>
          From <input data-testid="delegate-from" placeholder="YYYY-MM-DD; blank: today" value={fields.from} onChange={change('from')} />
        </label>{' '}
        <label>
          To <input data-testid="delegate-to" placeholder="YYYY-MM-DD; blank: today" value={fields.to} onChange={change('to')} />
        </label>{' '}
        <button type="submit" data-testid="delegate-submit" disabled={save.isPending}>
          Delegate
        </button>
        {save.isError && (
          <p role="alert" data-testid="delegate-error">
            Only a steward can delegate the steward role, to a user for a from-date to a to-date (YYYY-MM-DD) on or after it.
          </p>
        )}
      </form>
    </section>
  );
}

export const contributions = [
  SheetBody.fill({ order: 3, Component: Settings }),
  SheetBody.fill({ order: 4, Component: Roles }),
  SheetBody.fill({ order: 4.5, Component: Delegations }),
];
