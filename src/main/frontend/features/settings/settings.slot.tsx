import { Fig } from '../locale/locale';
import { useRef, useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { useSubmitOnce } from '../../api/once';
import { useCurrentUser } from '../session/session';
import { poolsKey } from '../pools/pools';
import { sheetKey } from '../sheet/sheet';
import { periodsKey } from '../periods/periods';
import { PERM_ACTIONS, PERM_PATTERN, rolesKey, setCap, setPermission, setProofKinds, setDefaultGrade, setScoreLog, setProofThreshold, setNoteThreshold, setReviewThreshold, setClerkLimit, setFloor, setGraceDays, setEscalateAfter, setMaxOpen, setReviewSla, setPendingSla, setScoreThreshold, setGradeGrace, setGradeProofThreshold, setGradeClerkLimit, setGradeTerms, setLatePct, setPeriodNumberingFrom, setEntryDate, setPolicyDate, setRounding, setPot, setAlertThreshold, setParent, setFiscalStartMonth, setRole, setTerms, settingsKey, useRoles, useSettings, usePolicyVersions, delegate, delegationsKey, useDelegations, type DelegateInput } from './settings';
import { useSheetGrades } from '../grades/grades';

// The policy versions, one line each, oldest first: shown (and re-read) when the button is pressed.
function PolicyViewer({ sheetId }: { sheetId: string }) {
  const [shown, setShown] = useState(false);
  const policy = usePolicyVersions(sheetId, shown);
  return (
    <div>
      <button
        type="button"
        data-testid="policy-show"
        onClick={() => {
          if (shown) void policy.refetch();
          else setShown(true);
        }}
      >
        Show policy versions
      </button>
      {shown && !policy.isFetching && (
        <ul data-testid="policy-lines">
          {(policy.data ?? []).map((v) => (
            <li key={v.version} data-testid="policy-line">
              {`${v.version} ${v.from ?? 'start'} ${v.key}=${v.value ?? ''} ${v.claims}`}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

// The sheet's settings (the clerk limit: the highest due a clerk may settle; blank for no limit;
// and the floor: every live due is at least it) and the roles it gives user names (clerk, the default, or steward).
function Settings({ sheetId }: { sheetId: string }) {
  const sheetGrades = useSheetGrades(sheetId);
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const settings = useSettings(sheetId);
  const [limit, setLimit] = useState('');
  const [floor, setFloorValue] = useState('');
  const [terms, setTermsValue] = useState('');
  // The terms typed in per grade ('' or missing: not typed).
  const [gradeTerms, setGradeTermsValue] = useState<Record<string, string>>({});
  // The grace days typed in per grade; missing while untouched (as the cap): blank sets none.
  const [gradeGrace, setGradeGraceValue] = useState<Record<string, string>>({});
  const [latePct, setLatePctValue] = useState('');
  // The policy date typed in; null while untouched, when the field shows the date in force (so
  // clearing it is a change: blank sets the policy date back to the sheet's today).
  const [policy, setPolicy] = useState<string | null>(null);
  // The rounding mode typed in; null while untouched (as the cap): blank sets none.
  const [rounding, setRoundingValue] = useState<string | null>(null);
  // The period-numbering-from date typed in; null while untouched (as the policy date).
  const [numbering, setNumbering] = useState<string | null>(null);
  // The entry date typed in; null while untouched (as the policy date): blank turns it off.
  const [entry, setEntry] = useState<string | null>(null);
  // The grace days typed in; null while untouched (as the policy date): blank turns them off.
  const [grace, setGrace] = useState<string | null>(null);
  // The escalation gap typed in; null while untouched (as the grace days): blank turns it off.
  const [escalate, setEscalate] = useState<string | null>(null);
  // The maximum of open claims per person typed in; null while untouched: blank sets none.
  const [maxOpen, setMaxOpenInput] = useState<string | null>(null);
  // The review SLA typed in; null while untouched (as the escalation gap): blank sets none.
  const [reviewSla, setReviewSlaValue] = useState<string | null>(null);
  const [pendingSla, setPendingSlaValue] = useState<string | null>(null);
  // The score thresholds typed in; null while untouched (as the review SLA): blank sets none.
  const [scoreMid, setScoreMidValue] = useState<string | null>(null);
  const [scoreHigh, setScoreHighValue] = useState<string | null>(null);
  // The pot typed in; null while untouched (as the grace days): blank sets no pot.
  const [pot, setPotValue] = useState<string | null>(null);
  // The alert threshold typed in; null while untouched (as the pot): blank turns it off.
  const [alertThreshold, setAlertThresholdValue] = useState<string | null>(null);
  // The proof kinds typed in; null while untouched (as the pot): blank sets none.
  const [proofKinds, setProofKindsValue] = useState<string | null>(null);
  // The default grade typed in; null while untouched (as the pot): blank means A.
  const [defaultGrade, setDefaultGradeValue] = useState<string | null>(null);
  // The score log switch typed in; null while untouched (as the default grade): blank turns it off.
  const [scoreLog, setScoreLogValue] = useState<string | null>(null);
  // The parent sheet id typed in; null while untouched (as the pot): blank sets no parent.
  const [parent, setParentValue] = useState<string | null>(null);
  // The fiscal year start month typed in; null while untouched (as the pot).
  const [fiscal, setFiscalValue] = useState<string | null>(null);
  // The cap typed in; null while untouched, when the field shows the cap in force (so clearing it
  // is a change: blank removes the cap).
  const [cap, setCapValue] = useState<string | null>(null);
  // The proof threshold typed in; null while untouched (as the cap): blank removes it.
  const [proofThreshold, setProofThresholdValue] = useState<string | null>(null);
  // The note threshold typed in; null while untouched (as the cap): blank removes it.
  const [noteThreshold, setNoteThresholdValue] = useState<string | null>(null);
  // The review threshold typed in; null while untouched (as the cap): blank removes it.
  const [reviewThreshold, setReviewThresholdValue] = useState<string | null>(null);
  // The proof threshold typed in per grade; missing while untouched (as the cap): blank sets none.
  const [gradeProof, setGradeProofValue] = useState<Record<string, string>>({});
  // The clerk limit typed in per grade; missing while untouched (as the cap): blank sets none.
  const [gradeLimit, setGradeLimitValue] = useState<Record<string, string>>({});
  // The permission matrix entries typed in per action; missing while untouched (as the cap): blank
  // keeps the standing rule.
  const [perms, setPermsValue] = useState<Record<string, string>>({});
  // The from-dates typed in per dated setting key ('' or missing: the sheet's today).
  const [from, setFromValue] = useState<Record<string, string>>({});
  // The save in flight and the values it sends: the same values submitted again meanwhile (a double
  // click) are dropped; other values are saved once it has settled.
  const inFlight = useRef<{ values: string; done: Promise<unknown> } | null>(null);

  // One save for the form: a floor, terms, late percent or policy date typed in is saved (with the
  // clerk limit when one is typed too); with none of them typed, the clerk limit is saved (blank: no limit).
  const save = useMutation({
    mutationFn: async (f: { limit: string; floor: string; terms: string; gradeTerms: Record<string, string>; gradeGrace: Record<string, string>; latePct: string; policy: string | null; rounding: string | null; numbering: string | null; entry: string | null; grace: string | null; escalate: string | null; maxOpen: string | null; reviewSla: string | null; pendingSla: string | null; scoreMid: string | null; scoreHigh: string | null; pot: string | null; alertThreshold: string | null; proofKinds: string | null; defaultGrade: string | null; scoreLog: string | null; parent: string | null; fiscal: string | null; cap: string | null; proofThreshold: string | null; noteThreshold: string | null; reviewThreshold: string | null; gradeProof: Record<string, string>; gradeLimit: Record<string, string>; perms: Record<string, string>; from: Record<string, string> }) => {
      const fromOf = (key: string) => f.from[key] ?? '';
      if (Object.values(f.from).some((d) => d.trim() !== '' && !validDate(d.trim()))) throw new Error('a from-date is blank or YYYY-MM-DD');
      const hasFloor = f.floor.trim() !== '';
      const hasTerms = f.terms.trim() !== '';
      const typedGradeTerms = sheetGrades.filter((g) => (f.gradeTerms[g] ?? '').trim() !== '');
      const hasGradeTerms = typedGradeTerms.length > 0;
      const typedGradeGrace = sheetGrades.filter((g) => f.gradeGrace[g] !== undefined);
      const hasGradeGrace = typedGradeGrace.length > 0;
      const hasLatePct = f.latePct.trim() !== '';
      const hasPolicy = f.policy !== null;
      const hasRounding = f.rounding !== null;
      const hasNumbering = f.numbering !== null;
      const hasEntry = f.entry !== null;
      const hasGrace = f.grace !== null;
      const hasEscalate = f.escalate !== null;
      const hasMaxOpen = f.maxOpen !== null;
      const hasReviewSla = f.reviewSla !== null;
      const hasPendingSla = f.pendingSla !== null;
      const hasScoreMid = f.scoreMid !== null;
      const hasScoreHigh = f.scoreHigh !== null;
      const hasPot = f.pot !== null;
      const hasAlertThreshold = f.alertThreshold !== null;
      const hasProofKinds = f.proofKinds !== null;
      const hasDefaultGrade = f.defaultGrade !== null;
      const hasScoreLog = f.scoreLog !== null;
      const hasParent = f.parent !== null;
      const hasFiscal = f.fiscal !== null;
      const hasCap = f.cap !== null;
      const hasProofThreshold = f.proofThreshold !== null;
      const hasNoteThreshold = f.noteThreshold !== null;
      const hasReviewThreshold = f.reviewThreshold !== null;
      const typedGradeProof = sheetGrades.filter((g) => f.gradeProof[g] !== undefined);
      const hasGradeProof = typedGradeProof.length > 0;
      const typedGradeLimit = sheetGrades.filter((g) => f.gradeLimit[g] !== undefined);
      const hasGradeLimit = typedGradeLimit.length > 0;
      const typedPerms = PERM_ACTIONS.filter((a) => f.perms[a] !== undefined);
      const hasPerms = typedPerms.length > 0;
      if (!hasFloor && !hasTerms && !hasGradeTerms && !hasGradeGrace && !hasLatePct && !hasPolicy && !hasRounding && !hasNumbering && !hasEntry && !hasGrace && !hasEscalate && !hasMaxOpen && !hasReviewSla && !hasPendingSla && !hasScoreMid && !hasScoreHigh && !hasPot && !hasAlertThreshold && !hasProofKinds && !hasDefaultGrade && !hasScoreLog && !hasParent && !hasFiscal && !hasCap && !hasProofThreshold && !hasNoteThreshold && !hasReviewThreshold && !hasGradeProof && !hasGradeLimit && !hasPerms) return setClerkLimit(sheetId, f.limit, fromOf('clerk-limit'), user);
      // Refuse a malformed value before saving anything, so a refused save writes nothing.
      if (hasFloor && !/^\d+(\.\d{1,2})?$/.test(f.floor.trim())) throw new Error('a floor is 0.00 or more with up to two decimals');
      if (hasTerms && !/^\d{1,5}$/.test(f.terms.trim())) throw new Error('terms are a whole number of days, 0 or more');
      if (typedGradeTerms.some((g) => !/^\d{1,5}$/.test(f.gradeTerms[g].trim()))) throw new Error('terms are a whole number of days, 0 or more');
      if (typedGradeGrace.some((g) => f.gradeGrace[g].trim() !== '' && !/^\d{1,5}$/.test(f.gradeGrace[g].trim()))) throw new Error('grace days are blank or a whole number of days, 0 or more');
      if (hasLatePct && !/^\d{1,5}(\.\d{1,2})?$/.test(f.latePct.trim())) throw new Error('a late percent is 0.00 or more with up to two decimals');
      if (hasPolicy && f.policy!.trim() !== '' && !validDate(f.policy!.trim())) throw new Error('a policy date is blank or YYYY-MM-DD');
      if (hasRounding && !/^\s*$|^\s*(half-up|half-even)\s*$/.test(f.rounding!)) throw new Error('a rounding mode is blank, half-up or half-even');
      if (hasNumbering && f.numbering!.trim() !== '' && !validDate(f.numbering!.trim())) throw new Error('a period-numbering-from date is blank or YYYY-MM-DD');
      if (hasEntry && f.entry!.trim() !== '' && !validDate(f.entry!.trim())) throw new Error('an entry date is blank or YYYY-MM-DD');
      if (hasGrace && f.grace!.trim() !== '' && !/^\d{1,5}$/.test(f.grace!.trim())) throw new Error('grace days are blank or a whole number of days, 0 or more');
      if (hasEscalate && f.escalate!.trim() !== '' && !/^\d{1,5}$/.test(f.escalate!.trim())) throw new Error('an escalation gap is blank or a whole number of days, 0 or more');
      if (hasMaxOpen && f.maxOpen!.trim() !== '' && !/^\d{1,6}$/.test(f.maxOpen!.trim())) throw new Error('a maximum of open claims is blank or a whole number, 0 or more');
      if (hasReviewSla && f.reviewSla!.trim() !== '' && !/^\d{1,5}$/.test(f.reviewSla!.trim())) throw new Error('a review SLA is blank or a whole number of days, 0 or more');
      if (hasPendingSla && f.pendingSla!.trim() !== '' && !/^\d{1,5}$/.test(f.pendingSla!.trim())) throw new Error('a pending SLA is blank or a whole number of days, 0 or more');
      if (hasScoreMid && f.scoreMid!.trim() !== '' && !/^-?\d{1,9}$/.test(f.scoreMid!.trim())) throw new Error('a score threshold is blank or a whole number');
      if (hasScoreHigh && f.scoreHigh!.trim() !== '' && !/^-?\d{1,9}$/.test(f.scoreHigh!.trim())) throw new Error('a score threshold is blank or a whole number');
      if (hasPot && f.pot!.trim() !== '' && !/^\d{1,12}(\.\d{1,2})?$/.test(f.pot!.trim())) throw new Error('a pot is blank or 0.00 or more with up to two decimals');
      if (hasProofKinds && !/^\s*$|^\s*(receipt|photo)\s*(,\s*(receipt|photo)\s*)*$/.test(f.proofKinds!)) throw new Error('proof kinds are blank or a comma separated list of receipt and photo');
      if (hasDefaultGrade && !(f.defaultGrade!.trim() === '' || sheetGrades.includes(f.defaultGrade!.trim()))) throw new Error('a default grade is blank or one of the grades');
      if (hasScoreLog && !/^\s*$|^\s*on\s*$/.test(f.scoreLog!)) throw new Error('the score log is on or blank');
      if (hasAlertThreshold && f.alertThreshold!.trim() !== '' && !/^\d{1,12}(\.\d{1,2})?$/.test(f.alertThreshold!.trim())) throw new Error('an alert threshold is blank or 0.00 or more with up to two decimals');
      if (hasParent && !/^[A-Za-z0-9_.-]{0,100}$/.test(f.parent!.trim())) throw new Error('a parent is blank or a sheet id');
      if (hasFiscal && !/^(0?[1-9]|1[0-2])$/.test(f.fiscal!.trim())) throw new Error('a fiscal start month is 1 to 12');
      if (hasCap && f.cap!.trim() !== '' && !/^\d{1,12}(\.\d{1,2})?$/.test(f.cap!.trim())) throw new Error('a cap is blank or 0.00 or more with up to two decimals');
      if (hasProofThreshold && f.proofThreshold!.trim() !== '' && !/^\d{1,12}(\.\d{1,2})?$/.test(f.proofThreshold!.trim())) throw new Error('a proof threshold is blank or 0.00 or more with up to two decimals');
      if (hasNoteThreshold && f.noteThreshold!.trim() !== '' && !/^\d{1,12}(\.\d{1,2})?$/.test(f.noteThreshold!.trim())) throw new Error('a note threshold is blank or 0.00 or more with up to two decimals');
      if (hasReviewThreshold && f.reviewThreshold!.trim() !== '' && !/^\d{1,12}(\.\d{1,2})?$/.test(f.reviewThreshold!.trim())) throw new Error('a review threshold is blank or 0.00 or more with up to two decimals');
      if (typedGradeProof.some((g) => f.gradeProof[g].trim() !== '' && !/^\d{1,12}(\.\d{1,2})?$/.test(f.gradeProof[g].trim()))) throw new Error('a proof threshold is blank or 0.00 or more with up to two decimals');
      if (typedGradeLimit.some((g) => f.gradeLimit[g].trim() !== '' && !/^\d{1,12}(\.\d{1,2})?$/.test(f.gradeLimit[g].trim()))) throw new Error('a clerk limit is blank or 0.00 or more with up to two decimals');
      if (typedPerms.some((a) => !PERM_PATTERN.test(f.perms[a]) || f.perms[a].trim().length > 30)) throw new Error('a permission is blank or a comma separated list of clerk and steward');
      if (f.limit.trim() !== '') await setClerkLimit(sheetId, f.limit, fromOf('clerk-limit'), user);
      let saved = hasFloor ? await setFloor(sheetId, f.floor, fromOf('floor'), user) : undefined;
      if (hasTerms) saved = await setTerms(sheetId, f.terms, fromOf('terms'), user);
      for (const g of typedGradeTerms) saved = await setGradeTerms(sheetId, g, f.gradeTerms[g], fromOf(`terms-${g}`), user);
      for (const g of typedGradeGrace) saved = await setGradeGrace(sheetId, g, f.gradeGrace[g], fromOf(`grace-${g}`), user);
      if (hasLatePct) saved = await setLatePct(sheetId, f.latePct, fromOf('late-pct'), user);
      if (hasPolicy) saved = await setPolicyDate(sheetId, f.policy!, user);
      if (hasRounding) saved = await setRounding(sheetId, f.rounding!, fromOf('rounding'), user);
      if (hasNumbering) saved = await setPeriodNumberingFrom(sheetId, f.numbering!, user);
      if (hasEntry) saved = await setEntryDate(sheetId, f.entry!, user);
      if (hasGrace) saved = await setGraceDays(sheetId, f.grace!, user);
      if (hasEscalate) saved = await setEscalateAfter(sheetId, f.escalate!, user);
      if (hasMaxOpen) saved = await setMaxOpen(sheetId, f.maxOpen!, user);
      if (hasReviewSla) saved = await setReviewSla(sheetId, f.reviewSla!, user);
      if (hasPendingSla) saved = await setPendingSla(sheetId, f.pendingSla!, user);
      if (hasScoreMid) saved = await setScoreThreshold(sheetId, 'score-mid', f.scoreMid!, user);
      if (hasScoreHigh) saved = await setScoreThreshold(sheetId, 'score-high', f.scoreHigh!, user);
      if (hasPot) saved = await setPot(sheetId, f.pot!, user);
      if (hasAlertThreshold) saved = await setAlertThreshold(sheetId, f.alertThreshold!, user);
      if (hasProofKinds) saved = await setProofKinds(sheetId, f.proofKinds!, user);
      if (hasDefaultGrade) saved = await setDefaultGrade(sheetId, f.defaultGrade!, user);
      if (hasScoreLog) saved = await setScoreLog(sheetId, f.scoreLog!, user);
      if (hasParent) saved = await setParent(sheetId, f.parent!, user);
      if (hasFiscal) saved = await setFiscalStartMonth(sheetId, f.fiscal!, user);
      if (hasCap) saved = await setCap(sheetId, f.cap!, fromOf('cap'), user);
      if (hasProofThreshold) saved = await setProofThreshold(sheetId, f.proofThreshold!, fromOf('proof-threshold'), user);
      if (hasNoteThreshold) saved = await setNoteThreshold(sheetId, f.noteThreshold!, fromOf('note-threshold'), user);
      if (hasReviewThreshold) saved = await setReviewThreshold(sheetId, f.reviewThreshold!, fromOf('review-threshold'), user);
      for (const g of typedGradeProof) saved = await setGradeProofThreshold(sheetId, g, f.gradeProof[g], fromOf(`proof-threshold-${g}`), user);
      for (const g of typedGradeLimit) saved = await setGradeClerkLimit(sheetId, g, f.gradeLimit[g], fromOf(`clerk-limit-${g}`), user);
      for (const a of typedPerms) saved = await setPermission(sheetId, a, f.perms[a], user);
      return saved;
    },
    onSuccess: async (_saved, f) => {
      // Clear only what was saved: a value typed since the save was sent stays for the next one.
      setLimit((v) => (v === f.limit ? '' : v));
      setFloorValue((v) => (v === f.floor ? '' : v));
      setTermsValue((v) => (v === f.terms ? '' : v));
      setGradeTermsValue((v) => Object.fromEntries(Object.entries(v).filter(([g, t]) => t !== (f.gradeTerms[g] ?? ''))));
      setGradeGraceValue((v) => Object.fromEntries(Object.entries(v).filter(([g, d]) => d !== f.gradeGrace[g])));
      setLatePctValue((v) => (v === f.latePct ? '' : v));
      setPolicy((v) => (v === f.policy ? null : v));
      setRoundingValue((v) => (v === f.rounding ? null : v));
      setNumbering((v) => (v === f.numbering ? null : v));
      setEntry((v) => (v === f.entry ? null : v));
      setGrace((v) => (v === f.grace ? null : v));
      setEscalate((v) => (v === f.escalate ? null : v));
      setMaxOpenInput((v) => (v === f.maxOpen ? null : v));
      setReviewSlaValue((v) => (v === f.reviewSla ? null : v));
      setPendingSlaValue((v) => (v === f.pendingSla ? null : v));
      setScoreMidValue((v) => (v === f.scoreMid ? null : v));
      setScoreHighValue((v) => (v === f.scoreHigh ? null : v));
      setPotValue((v) => (v === f.pot ? null : v));
      setAlertThresholdValue((v) => (v === f.alertThreshold ? null : v));
      setProofKindsValue((v) => (v === f.proofKinds ? null : v));
      setDefaultGradeValue((v) => (v === f.defaultGrade ? null : v));
      setScoreLogValue((v) => (v === f.scoreLog ? null : v));
      setParentValue((v) => (v === f.parent ? null : v));
      setFiscalValue((v) => (v === f.fiscal ? null : v));
      setCapValue((v) => (v === f.cap ? null : v));
      setProofThresholdValue((v) => (v === f.proofThreshold ? null : v));
      setNoteThresholdValue((v) => (v === f.noteThreshold ? null : v));
      setReviewThresholdValue((v) => (v === f.reviewThreshold ? null : v));
      setFromValue((v) => Object.fromEntries(Object.entries(v).filter(([k, d]) => d !== (f.from[k] ?? ''))));
      setGradeProofValue((v) => Object.fromEntries(Object.entries(v).filter(([g, t]) => t !== f.gradeProof[g])));
      setGradeLimitValue((v) => Object.fromEntries(Object.entries(v).filter(([g, t]) => t !== f.gradeLimit[g])));
      setPermsValue((v) => Object.fromEntries(Object.entries(v).filter(([a, r]) => r !== f.perms[a])));
      // Every due may have moved (a late percent or terms move late charges); re-read the settings.
      await queryClient.invalidateQueries({ queryKey: settingsKey(sheetId) });
      // The pot moves every balanced pool's cuts.
      if (f.pot !== null) await queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
      // The parent moves the rates the sheet takes and shows on the sheet: re-read all of it.
      if (f.parent !== null) await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
      // The fiscal start month moves the fiscal year each period shows.
      if (f.fiscal !== null) await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
  });

  return (
    <section data-testid="settings">
      <h2>Settings</h2>
      <p>
        Policy version: <span data-testid="policy-version">{settings.data?.policyVersion ?? 0}</span>
      </p>
      <PolicyViewer sheetId={sheetId} />
      <form
        data-testid="settings-form"
        onSubmit={(e) => {
          e.preventDefault();
          const f = { limit, floor, terms, gradeTerms, gradeGrace, latePct, policy, rounding, numbering, entry, grace, escalate, maxOpen, reviewSla, pendingSla, scoreMid, scoreHigh, pot, alertThreshold, proofKinds, defaultGrade, scoreLog, parent, fiscal, cap, proofThreshold, noteThreshold, reviewThreshold, gradeProof, gradeLimit, perms, from };
          const values = JSON.stringify(f);
          const prior = inFlight.current;
          if (prior && prior.values === values) return;
          const run = async () => {
            if (prior) await prior.done;
            save.reset();
            return save.mutateAsync(f);
          };
          const done: Promise<unknown> = run().catch(() => { /* the mutation shows its own error */ }).finally(() => {
            if (inFlight.current?.done === done) inFlight.current = null;
          });
          inFlight.current = { values, done };
        }}
      >
        <label>
          Clerk limit{' '}
          <input
            data-testid="setting-clerk-limit"
            inputMode="decimal"
            value={limit}
            onChange={(e) => {
              setLimit(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-clerk-limit-current"><Fig v={settings.data?.clerkLimit ?? ''} /></span>
        </span>{' '}
        <label>
          from{' '}
          <input
            data-testid="setting-clerk-limit-from"
            placeholder="YYYY-MM-DD (blank: today)"
            value={from['clerk-limit'] ?? ''}
            onChange={(e) => {
              const value = e.target.value;
              setFromValue((v) => ({ ...v, 'clerk-limit': value }));
              save.reset();
            }}
          />
        </label>{' '}
        {sheetGrades.map((g) => {
          const inForce = settings.data?.gradeClerkLimit?.[g] ?? '';
          return (
            <span key={`clerk-limit-${g}`}>
              <label>
                Clerk limit for grade {g} (blank: the sheet's){' '}
                <input
                  data-testid={`setting-clerk-limit-${g}`}
                  inputMode="decimal"
                  value={gradeLimit[g] ?? inForce}
                  onChange={(e) => {
                    const value = e.target.value;
                    setGradeLimitValue((v) => ({ ...v, [g]: value }));
                    save.reset();
                  }}
                  // As the cap: entering the field takes it into the next save; blank sets none.
                  onFocus={() => setGradeLimitValue((v) => (v[g] === undefined ? { ...v, [g]: inForce } : v))}
                />
              </label>{' '}
              <span>
                In force: <span data-testid={`setting-clerk-limit-${g}-current`}><Fig v={inForce} /></span>
              </span>{' '}
              <label>
                from{' '}
                <input
                  data-testid={`setting-clerk-limit-${g}-from`}
                  placeholder="YYYY-MM-DD (blank: today)"
                  value={from[`clerk-limit-${g}`] ?? ''}
                  onChange={(e) => {
                    const value = e.target.value;
                    setFromValue((v) => ({ ...v, [`clerk-limit-${g}`]: value }));
                    save.reset();
                  }}
                />
              </label>{' '}
            </span>
          );
        })}
        <label>
          Floor{' '}
          <input
            data-testid="setting-floor"
            inputMode="decimal"
            value={floor}
            onChange={(e) => {
              setFloorValue(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-floor-current"><Fig v={settings.data?.floor ?? ''} /></span>
        </span>{' '}
        <label>
          from{' '}
          <input
            data-testid="setting-floor-from"
            placeholder="YYYY-MM-DD (blank: today)"
            value={from['floor'] ?? ''}
            onChange={(e) => {
              const value = e.target.value;
              setFromValue((v) => ({ ...v, 'floor': value }));
              save.reset();
            }}
          />
        </label>{' '}
        <label>
          Terms (days){' '}
          <input
            data-testid="setting-terms"
            inputMode="numeric"
            value={terms}
            onChange={(e) => {
              setTermsValue(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-terms-current">{settings.data?.terms ?? ''}</span>
        </span>{' '}
        <label>
          from{' '}
          <input
            data-testid="setting-terms-from"
            placeholder="YYYY-MM-DD (blank: today)"
            value={from['terms'] ?? ''}
            onChange={(e) => {
              const value = e.target.value;
              setFromValue((v) => ({ ...v, 'terms': value }));
              save.reset();
            }}
          />
        </label>{' '}
        {sheetGrades.map((g) => (
          <span key={g}>
            <label>
              Terms for grade {g} (days; blank: the sheet's){' '}
              <input
                data-testid={`setting-terms-${g}`}
                inputMode="numeric"
                value={gradeTerms[g] ?? ''}
                onChange={(e) => {
                  const value = e.target.value;
                  setGradeTermsValue((v) => ({ ...v, [g]: value }));
                  save.reset();
                }}
              />
            </label>{' '}
            <span>
              In force:{' '}
              <span data-testid={`setting-terms-${g}-current`}>
                {settings.data ? (settings.data.gradeTerms?.[g] ?? settings.data.terms) : ''}
              </span>
            </span>{' '}
            <label>
              from{' '}
              <input
                data-testid={`setting-terms-${g}-from`}
                placeholder="YYYY-MM-DD (blank: today)"
                value={from[`terms-${g}`] ?? ''}
                onChange={(e) => {
                  const value = e.target.value;
                  setFromValue((v) => ({ ...v, [`terms-${g}`]: value }));
                  save.reset();
                }}
              />
            </label>{' '}
          </span>
        ))}
        {sheetGrades.map((g) => {
          const inForce = settings.data?.gradeGrace?.[g] == null ? '' : String(settings.data.gradeGrace[g]);
          return (
            <span key={`grace-${g}`}>
              <label>
                Grace days for grade {g} (blank: none){' '}
                <input
                  data-testid={`setting-grace-${g}`}
                  inputMode="numeric"
                  value={gradeGrace[g] ?? inForce}
                  onChange={(e) => {
                    const value = e.target.value;
                    setGradeGraceValue((v) => ({ ...v, [g]: value }));
                    save.reset();
                  }}
                  // Entering the field takes it into the next save even when left as it shows: blank
                  // sets no grace from the from-date.
                  onFocus={() => setGradeGraceValue((v) => (v[g] === undefined ? { ...v, [g]: inForce } : v))}
                />
              </label>{' '}
              <span>
                In force: <span data-testid={`setting-grace-${g}-current`}><Fig v={inForce} /></span>
              </span>{' '}
              <label>
                from{' '}
                <input
                  data-testid={`setting-grace-${g}-from`}
                  placeholder="YYYY-MM-DD (blank: today)"
                  value={from[`grace-${g}`] ?? ''}
                  onChange={(e) => {
                    const value = e.target.value;
                    setFromValue((v) => ({ ...v, [`grace-${g}`]: value }));
                    save.reset();
                  }}
                />
              </label>{' '}
            </span>
          );
        })}
        <label>
          Late percent{' '}
          <input
            data-testid="setting-late-pct"
            inputMode="decimal"
            value={latePct}
            onChange={(e) => {
              setLatePctValue(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-late-pct-current"><Fig v={settings.data?.latePct ?? ''} /></span>
        </span>{' '}
        <label>
          from{' '}
          <input
            data-testid="setting-late-pct-from"
            placeholder="YYYY-MM-DD (blank: today)"
            value={from['late-pct'] ?? ''}
            onChange={(e) => {
              const value = e.target.value;
              setFromValue((v) => ({ ...v, 'late-pct': value }));
              save.reset();
            }}
          />
        </label>{' '}
        <label>
          Rounding policy date{' '}
          <input
            data-testid="setting-policy-date"
            placeholder="YYYY-MM-DD (blank: today)"
            value={policy ?? settings.data?.policyDate ?? ''}
            onChange={(e) => {
              setPolicy(e.target.value);
              save.reset();
            }}
            // Entering the field takes it into the next save even when left as it shows (clearing a
            // field that already shows blank is no change React would report): blank sets it back
            // to its default.
            onFocus={() => setPolicy((was) => (was === null ? settings.data?.policyDate ?? '' : was))}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-policy-date-current">{settings.data?.policyDate ?? ''}</span>
        </span>{' '}
        <label>
          Period numbering from{' '}
          <input
            data-testid="setting-period-numbering-from"
            placeholder="YYYY-MM-DD (blank: off)"
            value={numbering ?? settings.data?.periodNumberingFrom ?? ''}
            onChange={(e) => {
              setNumbering(e.target.value);
              save.reset();
            }}
            // Entering the field takes it into the next save even when left as it shows (clearing a
            // field that already shows blank is no change React would report): blank sets it back
            // to its default.
            onFocus={() => setNumbering((was) => (was === null ? settings.data?.periodNumberingFrom ?? '' : was))}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-period-numbering-from-current">{settings.data?.periodNumberingFrom ?? ''}</span>
        </span>{' '}
        <label>
          Entry date{' '}
          <input
            data-testid="setting-entry-date"
            placeholder="YYYY-MM-DD (blank: off)"
            value={entry ?? settings.data?.entryDate ?? ''}
            onChange={(e) => {
              setEntry(e.target.value);
              save.reset();
            }}
            // Entering the field takes it into the next save even when left as it shows: blank turns
            // the entry date off (a new claim then defaults to the sheet's today).
            onFocus={() => setEntry((was) => (was === null ? settings.data?.entryDate ?? '' : was))}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-entry-date-current">{settings.data?.entryDate ?? ''}</span>
        </span>{' '}
        <label>
          Grace days{' '}
          <input
            data-testid="setting-grace-days"
            inputMode="numeric"
            placeholder="days (blank: off)"
            value={grace ?? (settings.data?.graceDays == null ? '' : String(settings.data.graceDays))}
            onChange={(e) => {
              setGrace(e.target.value);
              save.reset();
            }}
            // Entering the field takes it into the next save even when left as it shows: blank turns
            // grace days off.
            onFocus={() => setGrace((was) => (was === null ? (settings.data?.graceDays == null ? '' : String(settings.data.graceDays)) : was))}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-grace-days-current">{settings.data?.graceDays == null ? '' : String(settings.data.graceDays)}</span>
        </span>{' '}
        <label>
          Escalate after{' '}
          <input
            data-testid="setting-escalate-after"
            inputMode="numeric"
            placeholder="days (blank: off)"
            value={escalate ?? (settings.data?.escalateAfter == null ? '' : String(settings.data.escalateAfter))}
            onChange={(e) => {
              setEscalate(e.target.value);
              save.reset();
            }}
            // Entering the field takes it into the next save even when left as it shows: blank turns
            // escalation off.
            onFocus={() => setEscalate((was) => (was === null ? (settings.data?.escalateAfter == null ? '' : String(settings.data.escalateAfter)) : was))}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-escalate-after-current">{settings.data?.escalateAfter == null ? '' : String(settings.data.escalateAfter)}</span>
        </span>{' '}
        <label>
          Max open claims{' '}
          <input
            data-testid="setting-max-open"
            inputMode="numeric"
            placeholder="per person (blank: none)"
            value={maxOpen ?? (settings.data?.maxOpen == null ? '' : String(settings.data.maxOpen))}
            onChange={(e) => {
              setMaxOpenInput(e.target.value);
              save.reset();
            }}
            // Entering the field takes it into the next save even when left as it shows: blank sets none.
            onFocus={() => setMaxOpenInput((was) => (was === null ? (settings.data?.maxOpen == null ? '' : String(settings.data.maxOpen)) : was))}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-max-open-current">{settings.data?.maxOpen == null ? '' : String(settings.data.maxOpen)}</span>
        </span>{' '}
        <label>
          Review SLA{' '}
          <input
            data-testid="setting-review-sla"
            inputMode="numeric"
            placeholder="days (blank: none)"
            value={reviewSla ?? (settings.data?.reviewSla == null ? '' : String(settings.data.reviewSla))}
            onChange={(e) => {
              setReviewSlaValue(e.target.value);
              save.reset();
            }}
            // Entering the field takes it into the next save even when left as it shows: blank sets none.
            onFocus={() => setReviewSlaValue((was) => (was === null ? (settings.data?.reviewSla == null ? '' : String(settings.data.reviewSla)) : was))}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-review-sla-current">{(settings.data?.reviewSla == null ? '' : String(settings.data.reviewSla))}</span>
        </span>{' '}
        <label>
          Pending SLA{' '}
          <input
            data-testid="setting-pending-sla"
            inputMode="numeric"
            placeholder="days (blank: none)"
            value={pendingSla ?? (settings.data?.pendingSla == null ? '' : String(settings.data.pendingSla))}
            onChange={(e) => {
              setPendingSlaValue(e.target.value);
              save.reset();
            }}
            // Entering the field takes it into the next save even when left as it shows: blank sets none.
            onFocus={() => setPendingSlaValue((was) => (was === null ? (settings.data?.pendingSla == null ? '' : String(settings.data.pendingSla)) : was))}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-pending-sla-current">{(settings.data?.pendingSla == null ? '' : String(settings.data.pendingSla))}</span>
        </span>{' '}
        <label>
          Score mid{' '}
          <input
            data-testid="setting-score-mid"
            inputMode="numeric"
            placeholder="whole number (blank: none)"
            value={scoreMid ?? (settings.data?.scoreMid == null ? '' : String(settings.data.scoreMid))}
            onChange={(e) => {
              setScoreMidValue(e.target.value);
              save.reset();
            }}
            // Entering the field takes it into the next save even when left as it shows: blank sets none.
            onFocus={() => setScoreMidValue((was) => (was === null ? (settings.data?.scoreMid == null ? '' : String(settings.data.scoreMid)) : was))}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-score-mid-current">{settings.data?.scoreMid == null ? '' : String(settings.data.scoreMid)}</span>
        </span>{' '}
        <label>
          Score high{' '}
          <input
            data-testid="setting-score-high"
            inputMode="numeric"
            placeholder="whole number (blank: none)"
            value={scoreHigh ?? (settings.data?.scoreHigh == null ? '' : String(settings.data.scoreHigh))}
            onChange={(e) => {
              setScoreHighValue(e.target.value);
              save.reset();
            }}
            // Entering the field takes it into the next save even when left as it shows: blank sets none.
            onFocus={() => setScoreHighValue((was) => (was === null ? (settings.data?.scoreHigh == null ? '' : String(settings.data.scoreHigh)) : was))}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-score-high-current">{settings.data?.scoreHigh == null ? '' : String(settings.data.scoreHigh)}</span>
        </span>{' '}
        <label>
          Score log{' '}
          <input
            data-testid="setting-score-log"
            placeholder="on (blank: off)"
            value={scoreLog ?? settings.data?.scoreLog ?? ''}
            onChange={(e) => {
              setScoreLogValue(e.target.value);
              save.reset();
            }}
            // As the default grade: entering the field takes it into the next save; blank turns it off.
            onFocus={() => setScoreLogValue((was) => (was === null ? settings.data?.scoreLog ?? '' : was))}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-score-log-current">{settings.data?.scoreLog ?? ''}</span>
        </span>{' '}
        <label>
          Pot{' '}
          <input
            data-testid="setting-pot"
            inputMode="decimal"
            placeholder="blank: none"
            value={pot ?? settings.data?.pot ?? ''}
            onChange={(e) => {
              setPotValue(e.target.value);
              save.reset();
            }}
            // As the grace days: entering the field takes it into the next save; blank sets no pot.
            onFocus={() => setPotValue((was) => (was === null ? settings.data?.pot ?? '' : was))}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-pot-current"><Fig v={settings.data?.pot ?? ''} /></span>
        </span>{' '}
        <label>
          Alert threshold{' '}
          <input
            data-testid="setting-alert-threshold"
            inputMode="decimal"
            placeholder="blank: off"
            value={alertThreshold ?? settings.data?.alertThreshold ?? ''}
            onChange={(e) => {
              setAlertThresholdValue(e.target.value);
              save.reset();
            }}
            // As the pot: entering the field takes it into the next save; blank turns it off.
            onFocus={() => setAlertThresholdValue((was) => (was === null ? settings.data?.alertThreshold ?? '' : was))}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-alert-threshold-current"><Fig v={settings.data?.alertThreshold ?? ''} /></span>
        </span>{' '}
        <label>
          Proof kinds{' '}
          <input
            data-testid="setting-proof-kinds"
            placeholder="receipt,photo (blank: none)"
            value={proofKinds ?? settings.data?.proofKinds ?? ''}
            onChange={(e) => {
              setProofKindsValue(e.target.value);
              save.reset();
            }}
            // As the pot: entering the field takes it into the next save; blank sets none.
            onFocus={() => setProofKindsValue((was) => (was === null ? settings.data?.proofKinds ?? '' : was))}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-proof-kinds-current">{settings.data?.proofKinds ?? ''}</span>
        </span>{' '}
        <label>
          Default grade{' '}
          <input
            data-testid="setting-default-grade"
            placeholder="A, B or C (blank: A)"
            value={defaultGrade ?? settings.data?.defaultGrade ?? ''}
            onChange={(e) => {
              setDefaultGradeValue(e.target.value);
              save.reset();
            }}
            // As the pot: entering the field takes it into the next save; blank means A.
            onFocus={() => setDefaultGradeValue((was) => (was === null ? settings.data?.defaultGrade ?? '' : was))}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-default-grade-current">{settings.data?.defaultGrade ?? ''}</span>
        </span>{' '}
        <label>
          Parent sheet{' '}
          <input
            data-testid="setting-parent"
            placeholder="sheet id (blank: none)"
            value={parent ?? settings.data?.parent ?? ''}
            onChange={(e) => {
              setParentValue(e.target.value);
              save.reset();
            }}
            // As the pot: entering the field takes it into the next save; blank sets no parent.
            onFocus={() => setParentValue((was) => (was === null ? settings.data?.parent ?? '' : was))}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-parent-current">{settings.data?.parent ?? ''}</span>
        </span>{' '}
        <label>
          Fiscal year starts in month{' '}
          <input
            data-testid="setting-fiscal-start-month"
            inputMode="numeric"
            placeholder="1 to 12"
            value={fiscal ?? String(settings.data?.fiscalStartMonth ?? 1)}
            onChange={(e) => {
              setFiscalValue(e.target.value);
              save.reset();
            }}
            onFocus={() => setFiscalValue((was) => (was === null ? String(settings.data?.fiscalStartMonth ?? 1) : was))}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-fiscal-start-month-current">{String(settings.data?.fiscalStartMonth ?? 1)}</span>
        </span>{' '}
        <label>
          Rounding{' '}
          <input
            data-testid="setting-rounding"
            placeholder="half-up, half-even (blank: none)"
            value={rounding ?? settings.data?.rounding ?? ''}
            onChange={(e) => {
              setRoundingValue(e.target.value);
              save.reset();
            }}
            // Entering the field takes it into the next save even when left as it shows (as the cap).
            onFocus={() => setRoundingValue((was) => (was === null ? settings.data?.rounding ?? '' : was))}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-rounding-current">{settings.data?.rounding ?? ''}</span>
        </span>{' '}
        <label>
          from{' '}
          <input
            data-testid="setting-rounding-from"
            placeholder="YYYY-MM-DD (blank: today)"
            value={from['rounding'] ?? ''}
            onChange={(e) => {
              const value = e.target.value;
              setFromValue((v) => ({ ...v, 'rounding': value }));
              save.reset();
            }}
          />
        </label>{' '}
        <label>
          Cap{' '}
          <input
            data-testid="setting-cap"
            inputMode="decimal"
            placeholder="blank: no cap"
            value={cap ?? settings.data?.cap ?? ''}
            onChange={(e) => {
              setCapValue(e.target.value);
              save.reset();
            }}
            // Entering the field takes it into the next save even when left as it shows (clearing a
            // field that already shows blank is no change React would report): blank removes the cap.
            onFocus={() => setCapValue((was) => (was === null ? settings.data?.cap ?? '' : was))}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-cap-current"><Fig v={settings.data?.cap ?? ''} /></span>
        </span>{' '}
        <label>
          from{' '}
          <input
            data-testid="setting-cap-from"
            placeholder="YYYY-MM-DD (blank: today)"
            value={from['cap'] ?? ''}
            onChange={(e) => {
              const value = e.target.value;
              setFromValue((v) => ({ ...v, 'cap': value }));
              save.reset();
            }}
          />
        </label>{' '}
        <label>
          Proof threshold{' '}
          <input
            data-testid="setting-proof-threshold"
            inputMode="decimal"
            placeholder="blank: none"
            value={proofThreshold ?? settings.data?.proofThreshold ?? ''}
            onChange={(e) => {
              setProofThresholdValue(e.target.value);
              save.reset();
            }}
            // As the cap: entering the field takes it into the next save; blank removes the threshold.
            onFocus={() => setProofThresholdValue((was) => (was === null ? settings.data?.proofThreshold ?? '' : was))}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-proof-threshold-current"><Fig v={settings.data?.proofThreshold ?? ''} /></span>
        </span>{' '}
        <label>
          from{' '}
          <input
            data-testid="setting-proof-threshold-from"
            placeholder="YYYY-MM-DD (blank: today)"
            value={from['proof-threshold'] ?? ''}
            onChange={(e) => {
              const value = e.target.value;
              setFromValue((v) => ({ ...v, 'proof-threshold': value }));
              save.reset();
            }}
          />
        </label>{' '}
        {sheetGrades.map((g) => {
          const inForce = settings.data?.gradeProofThreshold?.[g] ?? '';
          return (
            <span key={`proof-threshold-${g}`}>
              <label>
                Proof threshold for grade {g} (blank: the sheet's){' '}
                <input
                  data-testid={`setting-proof-threshold-${g}`}
                  inputMode="decimal"
                  value={gradeProof[g] ?? inForce}
                  onChange={(e) => {
                    const value = e.target.value;
                    setGradeProofValue((v) => ({ ...v, [g]: value }));
                    save.reset();
                  }}
                  // Entering the field takes it into the next save even when left as it shows: blank
                  // sets none from the from-date.
                  onFocus={() => setGradeProofValue((v) => (v[g] === undefined ? { ...v, [g]: inForce } : v))}
                />
              </label>{' '}
              <span>
                In force: <span data-testid={`setting-proof-threshold-${g}-current`}><Fig v={inForce} /></span>
              </span>{' '}
              <label>
                from{' '}
                <input
                  data-testid={`setting-proof-threshold-${g}-from`}
                  placeholder="YYYY-MM-DD (blank: today)"
                  value={from[`proof-threshold-${g}`] ?? ''}
                  onChange={(e) => {
                    const value = e.target.value;
                    setFromValue((v) => ({ ...v, [`proof-threshold-${g}`]: value }));
                    save.reset();
                  }}
                />
              </label>{' '}
            </span>
          );
        })}
        <label>
          Note threshold{' '}
          <input
            data-testid="setting-note-threshold"
            inputMode="decimal"
            placeholder="blank: none"
            value={noteThreshold ?? settings.data?.noteThreshold ?? ''}
            onChange={(e) => {
              setNoteThresholdValue(e.target.value);
              save.reset();
            }}
            // As the cap: entering the field takes it into the next save; blank removes the threshold.
            onFocus={() => setNoteThresholdValue((was) => (was === null ? settings.data?.noteThreshold ?? '' : was))}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-note-threshold-current"><Fig v={settings.data?.noteThreshold ?? ''} /></span>
        </span>{' '}
        <label>
          from{' '}
          <input
            data-testid="setting-note-threshold-from"
            placeholder="YYYY-MM-DD (blank: today)"
            value={from['note-threshold'] ?? ''}
            onChange={(e) => {
              const value = e.target.value;
              setFromValue((v) => ({ ...v, 'note-threshold': value }));
              save.reset();
            }}
          />
        </label>{' '}
        <label>
          Review threshold{' '}
          <input
            data-testid="setting-review-threshold"
            inputMode="decimal"
            placeholder="blank: none"
            value={reviewThreshold ?? settings.data?.reviewThreshold ?? ''}
            onChange={(e) => {
              setReviewThresholdValue(e.target.value);
              save.reset();
            }}
            // As the cap: entering the field takes it into the next save; blank removes the threshold.
            onFocus={() => setReviewThresholdValue((was) => (was === null ? settings.data?.reviewThreshold ?? '' : was))}
          />
        </label>{' '}
        <span>
          In force: <span data-testid="setting-review-threshold-current"><Fig v={settings.data?.reviewThreshold ?? ''} /></span>
        </span>{' '}
        <label>
          from{' '}
          <input
            data-testid="setting-review-threshold-from"
            placeholder="YYYY-MM-DD (blank: today)"
            value={from['review-threshold'] ?? ''}
            onChange={(e) => {
              const value = e.target.value;
              setFromValue((v) => ({ ...v, 'review-threshold': value }));
              save.reset();
            }}
          />
        </label>{' '}
        <fieldset data-testid="settings-perms">
          <legend>Permissions (roles, comma separated; blank: the standing rule)</legend>
          {PERM_ACTIONS.map((a) => (
            <span key={a}>
              <label>
                {a}{' '}
                <input
                  data-testid={`setting-perm-${a}`}
                  placeholder={`blank: ${a === 'today' ? 'anyone but a viewer' : a === 'reassign' || a === 'reopen' ? 'steward' : 'clerk,steward'}`}
                  value={perms[a] ?? settings.data?.perms?.[a] ?? ''}
                  onChange={(e) => {
                    const value = e.target.value;
      setPermsValue((v) => ({ ...v, [a]: value }));
                    save.reset();
                  }}
                  // As the cap: entering the field takes it into the next save; blank keeps the standing rule.
                  onFocus={() => setPermsValue((v) => (v[a] === undefined ? { ...v, [a]: settings.data?.perms?.[a] ?? '' } : v))}
                />
              </label>{' '}
              <span>
                In force: <span data-testid={`setting-perm-${a}-current`}>{settings.data?.perms?.[a] ?? ''}</span>
              </span>{' '}
            </span>
          ))}
        </fieldset>{' '}
        <button type="submit" data-testid="settings-save" disabled={save.isPending}>
          Save settings
        </button>
        {save.isError && (
          <span data-testid="settings-error" role="alert">
            A clerk limit is blank (no limit) or an amount of 0.00 or more with up to two decimals; a
            floor is an amount of 0.00 or more with up to two decimals; terms (the sheet's or a grade's) are a whole number of days, 0 or more; a late percent is 0.00 or more with up to two
            decimals; a from-date is blank (the sheet's today) or a date YYYY-MM-DD; a policy date is blank (the sheet's today) or a date YYYY-MM-DD; period numbering from is blank (off) or a date YYYY-MM-DD; grace days are blank (off) or a whole number of days, 0 or more; an escalation gap is blank (off) or a whole number of days, 0 or more; a maximum of open claims per person is blank (none) or a whole number, 0 or more; a pot is blank (none) or an amount of 0.00 or more with up to two decimals; an alert threshold is blank (off) or an amount of 0.00 or more with up to two decimals; a fiscal start month is a month 1 to 12; a parent sheet is blank (none) or the id of another sheet that has been loaded and does not have this sheet as an ancestor; a cap is blank (no cap) or an amount of 0.00 or more with up to two decimals; a proof threshold is blank (none) or an amount of 0.00 or more with up to two decimals; a permission is blank (the standing rule) or a comma separated list of clerk and steward.
          </span>
        )}
      </form>
      <Roles sheetId={sheetId} />
      <Delegate sheetId={sheetId} />
    </section>
  );
}

/** Whether a value is a real calendar date written YYYY-MM-DD. */
function validDate(value: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const d = new Date(`${value}T00:00:00Z`);
  return !Number.isNaN(d.getTime()) && d.toISOString().slice(0, 10) === value;
}

function Roles({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const roles = useRoles(sheetId);
  const [form, setForm] = useState({ name: '', role: '' });
  const submitOnce = useSubmitOnce();

  const save = useMutation({
    mutationFn: (f: { name: string; role: string }) => {
      if (f.name.trim() === '') return Promise.reject(new Error('a user name is required'));
      return setRole(sheetId, f.name, f.role, user);
    },
    onSuccess: async () => {
      setForm({ name: '', role: '' });
      await queryClient.invalidateQueries({ queryKey: rolesKey(sheetId) });
    },
  });

  const change = (patch: Partial<typeof form>) => {
    setForm((f) => ({ ...f, ...patch }));
    save.reset();
  };

  return (
    <>
      <h3>Roles</h3>
      <form
        data-testid="role-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            save.reset();
            return save.mutateAsync(form);
          });
        }}
      >
        <label>
          User{' '}
          <input data-testid="role-form-user" value={form.name} onChange={(e) => change({ name: e.target.value })} />
        </label>{' '}
        <label>
          Role{' '}
          <input
            data-testid="role-form-role"
            list="role-options"
            value={form.role}
            onChange={(e) => change({ role: e.target.value })}
          />
          <datalist id="role-options">
            <option value="clerk" />
            <option value="steward" />
            <option value="viewer" />
            <option value="restricted" />
          </datalist>
        </label>{' '}
        <button type="submit" data-testid="role-form-submit" disabled={save.isPending}>
          Set role
        </button>
        {save.isError && (
          <span data-testid="role-form-error" role="alert">
            A role needs a user name and a role of clerk, steward, viewer or restricted.
          </span>
        )}
      </form>
      <table data-testid="role-list">
        <thead>
          <tr>
            <th>User</th>
            <th>Role</th>
          </tr>
        </thead>
        <tbody>
          {(roles.data ?? []).map((r) => (
            <tr key={r.user} data-testid={`role-row-${r.user}`}>
              <td data-testid="role-user">{r.user}</td>
              <td data-testid="role-value">{r.role}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </>
  );
}

const NO_DELEGATION: DelegateInput = { user: '', from: '', to: '' };

// A steward delegates the steward role to a user from a date (blank: the sheet's today) to a date,
// both inclusive, by the sheet's today. Anyone but a steward, or a to-date before the from-date, is
// refused. The list shows every delegation made on the sheet.
function Delegate({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const delegations = useDelegations(sheetId);
  const [form, setForm] = useState<DelegateInput>(NO_DELEGATION);
  const submitOnce = useSubmitOnce();

  const save = useMutation({
    mutationFn: (f: DelegateInput) => {
      if (f.user.trim() === '') return Promise.reject(new Error('a user name is required'));
      if (f.to.trim() === '') return Promise.reject(new Error('a to-date is required'));
      return delegate(sheetId, f, user);
    },
    onSuccess: async () => {
      setForm(NO_DELEGATION);
      await queryClient.invalidateQueries({ queryKey: delegationsKey(sheetId) });
    },
  });

  const change = (patch: Partial<DelegateInput>) => {
    setForm((f) => ({ ...f, ...patch }));
    save.reset();
  };

  return (
    <>
      <h3>Delegations of the steward role</h3>
      <form
        data-testid="delegate-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            save.reset();
            return save.mutateAsync(form);
          });
        }}
      >
        <label>
          User{' '}
          <input data-testid="delegate-user" value={form.user} onChange={(e) => change({ user: e.target.value })} />
        </label>{' '}
        <label>
          From{' '}
          <input data-testid="delegate-from" placeholder="YYYY-MM-DD" value={form.from} onChange={(e) => change({ from: e.target.value })} />
        </label>{' '}
        <label>
          To{' '}
          <input data-testid="delegate-to" placeholder="YYYY-MM-DD" value={form.to} onChange={(e) => change({ to: e.target.value })} />
        </label>{' '}
        <button type="submit" data-testid="delegate-submit" disabled={save.isPending}>
          Delegate
        </button>
        {save.isError && (
          <span data-testid="delegate-error" role="alert">
            Only a steward may delegate, to a user, with a to-date on or after the from-date.
          </span>
        )}
      </form>
      <ul data-testid="delegate-list">
        {(delegations.data ?? []).map((d, i) => (
          <li key={i} data-testid="delegate-line">
            {d.steward} → {d.user}: {d.from} to {d.to}
          </li>
        ))}
      </ul>
    </>
  );
}

export const contribution = HomeMain.fill({ order: 7, Component: Settings });
