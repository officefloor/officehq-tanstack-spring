import { useState } from 'react';
import { SheetBody } from '../../slots/defs/sheetBody';
import { GRADES } from '../people/people';
import { ALERT_THRESHOLD, CAP, FISCAL_START_MONTH, FROM_DATE, FLOOR, GRACE_DAYS, SCORE, GRADE_TERMS, LATE_PCT, NOTE_THRESHOLD, POT, ROUNDING, LIMIT, PERIOD_NUMBERING_FROM, PERM_ACTIONS, PERM_STANDING, PROOF_KINDS_LIST, validRoles, POLICY_DATE, PROOF_THRESHOLD, ROLES, TERMS, type SettingsFields, DELEGATE_DATE, useDelegate, useDelegations, useRoles, useSaveSettings, useSetRole, useSettings, usePolicyLines } from './access';
import { Fig } from '../locale/Fig';

/** The form to assign a role to a user name, and every role assigned (any other name is a clerk). */
function Roles({ sheet }: { sheet: string }) {
  const roles = useRoles(sheet);
  const save = useSetRole(sheet);
  const [name, setName] = useState('');
  const [role, setRole] = useState('');
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    save.reset();
  };
  return (
    <section data-testid="roles">
      <h2>Roles</h2>
      <form
        data-testid="role-form"
        onSubmit={(e) => {
          e.preventDefault();
          changed();
          const n = name.trim();
          const r = role.trim();
          if (n === '' || !(ROLES as readonly string[]).includes(r)) {
            setInvalid(true);
            return;
          }
          save.mutate({ name: n, role: r });
        }}
      >
        <label>
          User{' '}
          <input data-testid="role-form-user" value={name} onChange={(e) => { setName(e.target.value); changed(); }} />
        </label>{' '}
        <label>
          Role{' '}
          <input
            data-testid="role-form-role"
            list="role-names"
            placeholder={ROLES.join(' or ')}
            value={role}
            onChange={(e) => { setRole(e.target.value); changed(); }}
          />
          <datalist id="role-names">
            {ROLES.map((r) => <option key={r} value={r} />)}
          </datalist>
        </label>{' '}
        <button type="submit" data-testid="role-form-submit" disabled={save.isPending}>
          Set role
        </button>
        {(invalid || save.isError) && (
          <p data-testid="role-form-error">
            {invalid ? `Give a user name and a role: ${ROLES.join(' or ')}.` : 'Could not set the role.'}
          </p>
        )}
      </form>
      {roles.isError && <p data-testid="roles-error">Could not load the roles.</p>}
      <table data-testid="roles-list">
        <tbody>
          {(roles.data ?? []).map((r) => (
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

/** The form a steward delegates the steward role with, and every delegation made. */
function Delegations({ sheet }: { sheet: string }) {
  const delegations = useDelegations(sheet);
  const save = useDelegate(sheet);
  const [name, setName] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [invalid, setInvalid] = useState<string | null>(null);
  const changed = () => {
    setInvalid(null);
    save.reset();
  };
  return (
    <section data-testid="delegations">
      <h2>Delegations</h2>
      <form
        data-testid="delegate-form"
        onSubmit={(e) => {
          e.preventDefault();
          changed();
          const n = name.trim();
          const f = from.trim();
          const t = to.trim();
          if (n === '') {
            setInvalid('Give the user to delegate the steward role to.');
            return;
          }
          if ((f !== '' && !DELEGATE_DATE.test(f)) || !DELEGATE_DATE.test(t)) {
            setInvalid('A from-date and a to-date are dates (YYYY-MM-DD); a blank from-date is the sheet\'s today.');
            return;
          }
          if (f !== '' && t < f) {
            setInvalid('The to-date is before the from-date.');
            return;
          }
          save.mutate({ name: n, from: f, to: t });
        }}
      >
        <label>
          User{' '}
          <input data-testid="delegate-user" value={name} onChange={(e) => { setName(e.target.value); changed(); }} />
        </label>{' '}
        <label>
          From{' '}
          <input data-testid="delegate-from" placeholder="YYYY-MM-DD (blank: today)" size={12} value={from}
            onChange={(e) => { setFrom(e.target.value); changed(); }} />
        </label>{' '}
        <label>
          To{' '}
          <input data-testid="delegate-to" placeholder="YYYY-MM-DD" size={12} value={to}
            onChange={(e) => { setTo(e.target.value); changed(); }} />
        </label>{' '}
        <button type="submit" data-testid="delegate-submit" disabled={save.isPending}>
          Delegate steward
        </button>
        {(invalid !== null || save.isError) && (
          <p data-testid="delegate-error">
            {invalid ?? 'Could not delegate: only a steward may delegate, to a to-date on or after the from-date.'}
          </p>
        )}
      </form>
      {delegations.isError && <p data-testid="delegations-error">Could not load the delegations.</p>}
      <ul data-testid="delegations-list">
        {(delegations.data ?? []).map((d) => (
          <li key={d.id} data-testid="delegate-line">
            <span data-testid="delegate-line-steward">{d.steward}</span> delegates to{' '}
            <span data-testid="delegate-line-user">{d.user}</span> from{' '}
            <span data-testid="delegate-line-from">{d.from}</span> to{' '}
            <span data-testid="delegate-line-to">{d.to}</span>
          </li>
        ))}
      </ul>
    </section>
  );
}

/** The sheet's settings: the clerk limit, the floor, the terms, the late percent, the policy date and the period numbering from-date in force, and the form to change them. Each
 *  field shows the value in force until typed into; only the settings typed into (null: not) since
 *  the last save are saved, so saving one leaves the other as it is. */
function Settings({ sheet }: { sheet: string }) {
  const settings = useSettings(sheet);
  const save = useSaveSettings(sheet);
  const [limit, setLimit] = useState<string | null>(null);
  const [floor, setFloor] = useState<string | null>(null);
  const [cap, setCap] = useState<string | null>(null);
  const [proofThreshold, setProofThreshold] = useState<string | null>(null);
  const [noteThreshold, setNoteThreshold] = useState<string | null>(null);
  const [reviewThreshold, setReviewThreshold] = useState<string | null>(null);
  const [rounding, setRounding] = useState<string | null>(null);
  const [terms, setTerms] = useState<string | null>(null);
  const [latePct, setLatePct] = useState<string | null>(null);
  const [policyDate, setPolicyDate] = useState<string | null>(null);
  const [numberingFrom, setNumberingFrom] = useState<string | null>(null);
  const [entryDate, setEntryDate] = useState<string | null>(null);
  const [graceDays, setGraceDays] = useState<string | null>(null);
  const [escalateAfter, setEscalateAfter] = useState<string | null>(null);
  const [reviewSla, setReviewSla] = useState<string | null>(null);
  const [pendingSla, setPendingSla] = useState<string | null>(null);
  const [maxOpen, setMaxOpen] = useState<string | null>(null);
  const [scoreMid, setScoreMid] = useState<string | null>(null);
  const [scoreHigh, setScoreHigh] = useState<string | null>(null);
  const [scoreLog, setScoreLog] = useState<string | null>(null);
  const [proofKinds, setProofKinds] = useState<string | null>(null);
  const [defaultGrade, setDefaultGrade] = useState<string | null>(null);
  const [pot, setPot] = useState<string | null>(null);
  const [alertThreshold, setAlertThreshold] = useState<string | null>(null);
  const [parent, setParent] = useState<string | null>(null);
  const [fiscalStart, setFiscalStart] = useState<string | null>(null);
  // each grade's own terms as typed (a grade not here: not typed into since the last save)
  const [gradeTerms, setGradeTerms] = useState<Record<string, string>>({});
  const setGrade = (grade: string) => (f: string | ((v: string | null) => string | null)) =>
    setGradeTerms((all) => {
      const next = typeof f === 'function' ? f(all[grade] ?? null) : f;
      const copy = { ...all };
      if (next === null) delete copy[grade];
      else copy[grade] = next;
      return copy;
    });
  // each grade's grace days as typed (a grade not here: not typed into since the last save)
  const [gradeGrace, setGradeGrace] = useState<Record<string, string>>({});
  const setGrace = (grade: string) => (f: string | ((v: string | null) => string | null)) =>
    setGradeGrace((all) => {
      const next = typeof f === 'function' ? f(all[grade] ?? null) : f;
      const copy = { ...all };
      if (next === null) delete copy[grade];
      else copy[grade] = next;
      return copy;
    });
  // each grade's own proof threshold as typed (a grade not here: not typed into since the last save)
  const [gradeProof, setGradeProof] = useState<Record<string, string>>({});
  const setProof = (grade: string) => (f: string | ((v: string | null) => string | null)) =>
    setGradeProof((all) => {
      const next = typeof f === 'function' ? f(all[grade] ?? null) : f;
      const copy = { ...all };
      if (next === null) delete copy[grade];
      else copy[grade] = next;
      return copy;
    });
  // each grade's own clerk limit as typed (a grade not here: not typed into since the last save)
  const [gradeLimit, setGradeLimit] = useState<Record<string, string>>({});
  const setLimitFor = (grade: string) => (f: string | ((v: string | null) => string | null)) =>
    setGradeLimit((all) => {
      const next = typeof f === 'function' ? f(all[grade] ?? null) : f;
      const copy = { ...all };
      if (next === null) delete copy[grade];
      else copy[grade] = next;
      return copy;
    });
  // each permission matrix entry as typed, by action (not here: not typed into since the last save)
  const [perms, setPerms] = useState<Record<string, string>>({});
  const setPerm = (action: string) => (f: string | ((v: string | null) => string | null)) =>
    setPerms((all) => {
      const next = typeof f === 'function' ? f(all[action] ?? null) : f;
      const copy = { ...all };
      if (next === null) delete copy[action];
      else copy[action] = next;
      return copy;
    });
  // each dated setting's from-date as typed, by key (blank or not here: from the sheet's today)
  const [froms, setFroms] = useState<Record<string, string>>({});
  const [invalid, setInvalid] = useState<string | null>(null);
  const fromField = (key: string) => (
    <label>
      from{' '}
      <input
        data-testid={`setting-${key}-from`}
        placeholder="YYYY-MM-DD (blank: today)"
        size={12}
        value={froms[key] ?? ''}
        onChange={(e) => {
          const value = e.currentTarget.value;
          setFroms((all) => ({ ...all, [key]: value }));
          setInvalid(null);
          save.reset();
        }}
      />
    </label>
  );
  const typed = (set: (v: string) => void) => (e: { currentTarget: HTMLInputElement }) => {
    set(e.currentTarget.value);
    setInvalid(null);
    save.reset();
  };
  const entered = (set: (f: (v: string | null) => string | null) => void) =>
    (e: { currentTarget: HTMLInputElement }) => {
      const value = e.currentTarget.value;
      set((v) => v ?? value);
    };
  return (
    <section data-testid="settings">
      <h2>Settings</h2>
      <form
        data-testid="settings-form"
        onSubmit={(e) => {
          e.preventDefault();
          setInvalid(null);
          save.reset();
          const fields: SettingsFields = {};
          if (limit !== null) {
            const value = limit.trim();
            if (!LIMIT.test(value)) {
              setInvalid('A clerk limit is a number of 0.00 or more, with up to two decimals, or blank for no limit.');
              return;
            }
            fields.clerkLimit = value;
          }
          if (floor !== null) {
            const value = floor.trim();
            if (!FLOOR.test(value)) {
              setInvalid('A floor is a number of 0.00 or more, with up to two decimals.');
              return;
            }
            fields.floor = value;
          }
          if (cap !== null) {
            const value = cap.trim();
            if (!CAP.test(value)) {
              setInvalid('A cap is a number of 0.00 or more, with up to two decimals, or blank for none.');
              return;
            }
            fields.cap = value;
          }
          if (proofThreshold !== null) {
            const value = proofThreshold.trim();
            if (!PROOF_THRESHOLD.test(value)) {
              setInvalid('A proof threshold is a number of 0.00 or more, with up to two decimals, or blank for none.');
              return;
            }
            fields.proofThreshold = value;
          }
          if (noteThreshold !== null) {
            const value = noteThreshold.trim();
            if (!NOTE_THRESHOLD.test(value)) {
              setInvalid('A note threshold is a number of 0.00 or more, with up to two decimals, or blank for none.');
              return;
            }
            fields.noteThreshold = value;
          }
          if (reviewThreshold !== null) {
            const value = reviewThreshold.trim();
            if (!NOTE_THRESHOLD.test(value)) {
              setInvalid('A review threshold is a number of 0.00 or more, with up to two decimals, or blank for none.');
              return;
            }
            fields.reviewThreshold = value;
          }
          if (rounding !== null) {
            const value = rounding.trim();
            if (!ROUNDING.test(value)) {
              setInvalid('A rounding mode is half-up or half-even, or blank for none (the policy date applies).');
              return;
            }
            fields.rounding = value;
          }
          if (terms !== null) {
            const value = terms.trim();
            if (!TERMS.test(value)) {
              setInvalid('Terms are a whole number of business days, 0 or more.');
              return;
            }
            fields.terms = value;
          }
          if (latePct !== null) {
            const value = latePct.trim();
            if (!LATE_PCT.test(value)) {
              setInvalid('A late percent is a number of 0.00 or more, with up to two decimals.');
              return;
            }
            fields.latePct = value;
          }
          if (policyDate !== null) {
            const value = policyDate.trim();
            if (!POLICY_DATE.test(value)) {
              setInvalid('A policy date is a date (YYYY-MM-DD), or blank for the sheet\'s today.');
              return;
            }
            fields.policyDate = value;
          }
          if (numberingFrom !== null) {
            const value = numberingFrom.trim();
            if (!PERIOD_NUMBERING_FROM.test(value)) {
              setInvalid('Period numbering from is a date (YYYY-MM-DD), or blank for off.');
              return;
            }
            fields.periodNumberingFrom = value;
          }
          if (entryDate !== null) {
            const value = entryDate.trim();
            if (!PERIOD_NUMBERING_FROM.test(value)) {
              setInvalid('An entry date is a date (YYYY-MM-DD), or blank for off.');
              return;
            }
            fields.entryDate = value;
          }
          if (graceDays !== null) {
            const value = graceDays.trim();
            if (!GRACE_DAYS.test(value)) {
              setInvalid('Grace days are a whole number of business days, 0 or more, or blank for off.');
              return;
            }
            fields.graceDays = value;
          }
          if (escalateAfter !== null) {
            const value = escalateAfter.trim();
            if (!GRACE_DAYS.test(value)) {
              setInvalid('An escalation gap is a whole number of days, 0 or more, or blank for off.');
              return;
            }
            fields.escalateAfter = value;
          }
          if (reviewSla !== null) {
            const value = reviewSla.trim();
            if (!GRACE_DAYS.test(value)) {
              setInvalid('A review SLA is a whole number of days, 0 or more, or blank for none.');
              return;
            }
            fields.reviewSla = value;
          }
          if (pendingSla !== null) {
            const value = pendingSla.trim();
            if (!GRACE_DAYS.test(value)) {
              setInvalid('A pending SLA is a whole number of days, 0 or more, or blank for none.');
              return;
            }
            fields.pendingSla = value;
          }
          if (maxOpen !== null) {
            const value = maxOpen.trim();
            if (!GRACE_DAYS.test(value)) {
              setInvalid('A maximum of open claims is a whole number, 0 or more, or blank for none.');
              return;
            }
            fields.maxOpen = value;
          }
          if (scoreMid !== null) {
            const value = scoreMid.trim();
            if (!SCORE.test(value)) {
              setInvalid('A mid score threshold is a whole number, or blank.');
              return;
            }
            fields.scoreMid = value;
          }
          if (scoreHigh !== null) {
            const value = scoreHigh.trim();
            if (!SCORE.test(value)) {
              setInvalid('A high score threshold is a whole number, or blank.');
              return;
            }
            fields.scoreHigh = value;
          }
          if (scoreLog !== null) {
            const value = scoreLog.trim();
            if (value !== '' && value !== 'on') {
              setInvalid('The score log is on, or blank for off.');
              return;
            }
            fields.scoreLog = value;
          }
          if (proofKinds !== null) {
            const value = proofKinds.trim();
            if (!PROOF_KINDS_LIST.test(value)) {
              setInvalid('Proof kinds are a comma separated list of receipt and photo, or blank for none.');
              return;
            }
            fields.proofKinds = value;
          }
          if (defaultGrade !== null) {
            const value = defaultGrade.trim().toUpperCase();
            if (!/^[ABC]?$/.test(value)) {
              setInvalid('A default grade is A, B or C, or blank for A.');
              return;
            }
            fields.defaultGrade = value;
          }
          if (pot !== null) {
            const value = pot.trim();
            if (!POT.test(value)) {
              setInvalid('A pot is a number of 0.00 or more, with up to two decimals, or blank for none.');
              return;
            }
            fields.pot = value;
          }
          if (alertThreshold !== null) {
            const value = alertThreshold.trim();
            if (!ALERT_THRESHOLD.test(value)) {
              setInvalid('An alert threshold is a number of 0.00 or more, with up to two decimals, or blank for off.');
              return;
            }
            fields.alertThreshold = value;
          }
          if (parent !== null) {
            fields.parent = parent.trim();
          }
          if (fiscalStart !== null) {
            const value = fiscalStart.trim();
            if (!FISCAL_START_MONTH.test(value)) {
              setInvalid('The fiscal year start month is a month number, 1 to 12.');
              return;
            }
            fields.fiscalStartMonth = value;
          }
          const datedKeys = [
            ...(fields.clerkLimit !== undefined ? ['clerk-limit'] : []),
            ...Object.keys(gradeLimit).map((grade) => `clerk-limit-${grade}`),
            ...(fields.floor !== undefined ? ['floor'] : []),
            ...(fields.cap !== undefined ? ['cap'] : []),
            ...(fields.proofThreshold !== undefined ? ['proof-threshold'] : []),
            ...(fields.noteThreshold !== undefined ? ['note-threshold'] : []),
            ...(fields.rounding !== undefined ? ['rounding'] : []),
            ...(fields.reviewThreshold !== undefined ? ['review-threshold'] : []),
            ...(fields.terms !== undefined ? ['terms'] : []),
            ...(fields.latePct !== undefined ? ['late-pct'] : []),
            ...Object.keys(gradeTerms).map((grade) => `terms-${grade}`),
            ...Object.keys(gradeGrace).map((grade) => `grace-${grade}`),
            ...Object.keys(gradeProof).map((grade) => `proof-threshold-${grade}`),
          ];
          for (const key of datedKeys) {
            const value = (froms[key] ?? '').trim();
            if (!FROM_DATE.test(value)) {
              setInvalid('A from-date is a date (YYYY-MM-DD), or blank for the sheet\'s today.');
              return;
            }
            if (value !== '') fields.from = { ...fields.from, [key]: value };
          }
          for (const [grade, typedTerms] of Object.entries(gradeTerms)) {
            const value = typedTerms.trim();
            if (!GRADE_TERMS.test(value)) {
              setInvalid(`Terms for grade ${grade} are a whole number of business days, 0 or more, or blank for the sheet's terms.`);
              return;
            }
            fields.gradeTerms = { ...fields.gradeTerms, [grade]: value };
          }
          for (const [grade, typedGrace] of Object.entries(gradeGrace)) {
            const value = typedGrace.trim();
            if (!GRADE_TERMS.test(value)) {
              setInvalid(`Grace days for grade ${grade} are a whole number of days, 0 or more, or blank for none.`);
              return;
            }
            fields.gradeGrace = { ...fields.gradeGrace, [grade]: value };
          }
          for (const [grade, typedLimit] of Object.entries(gradeLimit)) {
            const value = typedLimit.trim();
            if (!LIMIT.test(value)) {
              setInvalid(`A clerk limit for grade ${grade} is a number of 0.00 or more, with up to two decimals, or blank for the sheet's.`);
              return;
            }
            fields.gradeClerkLimit = { ...fields.gradeClerkLimit, [grade]: value };
          }
          for (const [grade, typedProof] of Object.entries(gradeProof)) {
            const value = typedProof.trim();
            if (!PROOF_THRESHOLD.test(value)) {
              setInvalid(`A proof threshold for grade ${grade} is a number of 0.00 or more, with up to two decimals, or blank for the sheet's.`);
              return;
            }
            fields.gradeProofThreshold = { ...fields.gradeProofThreshold, [grade]: value };
          }
          for (const [action, typedRoles] of Object.entries(perms)) {
            if (!validRoles(typedRoles)) {
              setInvalid(`Who may ${action} is a comma separated list of roles (${ROLES.join(', ')}), or blank for the standing rule.`);
              return;
            }
            fields.permissions = { ...fields.permissions, [action]: typedRoles.trim() };
          }
          save.mutate(fields, {
            // clear only what still holds the value saved: a field changed meanwhile keeps its new value
            onSuccess: () => {
              const saved = (was: string | undefined) => (v: string | null) => (v !== null && v.trim() === was ? null : v);
              setLimit(saved(fields.clerkLimit));
              setFloor(saved(fields.floor));
              setCap(saved(fields.cap));
              setProofThreshold(saved(fields.proofThreshold));
              setNoteThreshold(saved(fields.noteThreshold));
              setReviewThreshold(saved(fields.reviewThreshold));
              setRounding(saved(fields.rounding));
              setTerms(saved(fields.terms));
              setLatePct(saved(fields.latePct));
              setPolicyDate(saved(fields.policyDate));
              setNumberingFrom(saved(fields.periodNumberingFrom));
              setEntryDate(saved(fields.entryDate));
              setGraceDays(saved(fields.graceDays));
              setEscalateAfter(saved(fields.escalateAfter));
              setReviewSla(saved(fields.reviewSla));
              setPendingSla(saved(fields.pendingSla));
              setMaxOpen(saved(fields.maxOpen));
              setScoreMid(saved(fields.scoreMid));
              setScoreHigh(saved(fields.scoreHigh));
              setScoreLog(saved(fields.scoreLog));
              setProofKinds(saved(fields.proofKinds));
              setDefaultGrade(saved(fields.defaultGrade));
              setPot(saved(fields.pot));
              setAlertThreshold(saved(fields.alertThreshold));
              setParent(saved(fields.parent));
              setFiscalStart(saved(fields.fiscalStartMonth));
              setFroms((all) => {
                const copy = { ...all };
                for (const [key, date] of Object.entries(fields.from ?? {})) {
                  if ((copy[key] ?? '').trim() === date) delete copy[key];
                }
                return copy;
              });
              for (const action of Object.keys(fields.permissions ?? {})) {
                setPerm(action)(saved(fields.permissions![action]));
              }
              for (const grade of Object.keys(fields.gradeTerms ?? {})) {
                setGrade(grade)(saved(fields.gradeTerms![grade]));
              }
              for (const grade of Object.keys(fields.gradeGrace ?? {})) {
                setGrace(grade)(saved(fields.gradeGrace![grade]));
              }
              for (const grade of Object.keys(fields.gradeClerkLimit ?? {})) {
                setLimitFor(grade)(saved(fields.gradeClerkLimit![grade]));
              }
              for (const grade of Object.keys(fields.gradeProofThreshold ?? {})) {
                setProof(grade)(saved(fields.gradeProofThreshold![grade]));
              }
            },
          });
        }}
      >
        <label>
          Clerk limit{' '}
          <input
            data-testid="setting-clerk-limit"
            placeholder="0.00 (blank: no limit)"
            size={10}
            value={limit ?? settings.data?.clerkLimit ?? ''}
            // onInput as well: typing the value already shown still counts as setting it
            onInput={typed(setLimit)}
            onChange={typed(setLimit)}
            // entered once focused: filling it with the value it already shows (even blank) still sets it
            onFocus={entered(setLimit)}
          />
        </label>{' '}
        {fromField('clerk-limit')}{' '}
        In force <span data-testid="setting-clerk-limit-current"><Fig>{settings.data?.clerkLimit ?? ''}</Fig></span>{' '}
        {GRADES.map((grade) => (
          <span key={`clerk-limit-${grade}`}>
            <label>
              Clerk limit for grade {grade}{' '}
              <input
                data-testid={`setting-clerk-limit-${grade}`}
                placeholder="0.00 (blank: sheet's)"
                size={10}
                value={gradeLimit[grade] ?? settings.data?.gradeClerkLimit?.[grade] ?? ''}
                onInput={typed(setLimitFor(grade))}
                onChange={typed(setLimitFor(grade))}
                // entered once focused: filling it with the value it already shows (even blank) still sets it
                onFocus={entered(setLimitFor(grade))}
              />
            </label>{' '}
            {fromField(`clerk-limit-${grade}`)}{' '}
            In force <span data-testid={`setting-clerk-limit-${grade}-current`}><Fig>{settings.data?.gradeClerkLimit?.[grade] ?? ''}</Fig></span>{' '}
          </span>
        ))}
        <label>
          Floor{' '}
          <input
            data-testid="setting-floor"
            placeholder="0.00"
            size={10}
            value={floor ?? settings.data?.floor ?? ''}
            onInput={typed(setFloor)}
            onChange={typed(setFloor)}
            // entered once focused: filling it with the value it already shows (even blank) still sets it
            onFocus={entered(setFloor)}
          />
        </label>{' '}
        {fromField('floor')}{' '}
        In force <span data-testid="setting-floor-current"><Fig>{settings.data?.floor ?? ''}</Fig></span>{' '}
        <label>
          Cap{' '}
          <input
            data-testid="setting-cap"
            placeholder="0.00 (blank: none)"
            size={10}
            value={cap ?? settings.data?.cap ?? ''}
            onInput={typed(setCap)}
            onChange={typed(setCap)}
            // entered once focused: filling it with the value it already shows (even blank) still sets it
            onFocus={entered(setCap)}
          />
        </label>{' '}
        {fromField('cap')}{' '}
        In force <span data-testid="setting-cap-current"><Fig>{settings.data?.cap ?? ''}</Fig></span>{' '}
        <label>
          Proof threshold{' '}
          <input
            data-testid="setting-proof-threshold"
            placeholder="0.00 (blank: none)"
            size={10}
            value={proofThreshold ?? settings.data?.proofThreshold ?? ''}
            onInput={typed(setProofThreshold)}
            onChange={typed(setProofThreshold)}
            // entered once focused: filling it with the value it already shows (even blank) still sets it
            onFocus={entered(setProofThreshold)}
          />
        </label>{' '}
        {fromField('proof-threshold')}{' '}
        In force <span data-testid="setting-proof-threshold-current"><Fig>{settings.data?.proofThreshold ?? ''}</Fig></span>{' '}
        {GRADES.map((grade) => (
          <span key={`proof-threshold-${grade}`}>
            <label>
              Proof threshold for grade {grade}{' '}
              <input
                data-testid={`setting-proof-threshold-${grade}`}
                placeholder="0.00 (blank: sheet's)"
                size={10}
                value={gradeProof[grade] ?? settings.data?.gradeProofThreshold?.[grade] ?? ''}
                onInput={typed(setProof(grade))}
                onChange={typed(setProof(grade))}
                // entered once focused: filling it with the value it already shows (even blank) still sets it
                onFocus={entered(setProof(grade))}
              />
            </label>{' '}
            {fromField(`proof-threshold-${grade}`)}{' '}
            In force <span data-testid={`setting-proof-threshold-${grade}-current`}><Fig>{settings.data?.gradeProofThreshold?.[grade] ?? ''}</Fig></span>{' '}
          </span>
        ))}
        <label>
          Note threshold{' '}
          <input
            data-testid="setting-note-threshold"
            placeholder="0.00 (blank: none)"
            size={10}
            value={noteThreshold ?? settings.data?.noteThreshold ?? ''}
            onInput={typed(setNoteThreshold)}
            onChange={typed(setNoteThreshold)}
            // entered once focused: filling it with the value it already shows (even blank) still sets it
            onFocus={entered(setNoteThreshold)}
          />
        </label>{' '}
        {fromField('note-threshold')}{' '}
        In force <span data-testid="setting-note-threshold-current"><Fig>{settings.data?.noteThreshold ?? ''}</Fig></span>{' '}
        <label>
          Review threshold{' '}
          <input
            data-testid="setting-review-threshold"
            placeholder="0.00 (blank: none)"
            size={10}
            value={reviewThreshold ?? settings.data?.reviewThreshold ?? ''}
            onInput={typed(setReviewThreshold)}
            onChange={typed(setReviewThreshold)}
            // entered once focused: filling it with the value it already shows (even blank) still sets it
            onFocus={entered(setReviewThreshold)}
          />
        </label>{' '}
        {fromField('review-threshold')}{' '}
        In force <span data-testid="setting-review-threshold-current"><Fig>{settings.data?.reviewThreshold ?? ''}</Fig></span>{' '}
        <label>
          Rounding{' '}
          <input
            data-testid="setting-rounding"
            placeholder="half-up / half-even (blank: none)"
            size={10}
            value={rounding ?? settings.data?.rounding ?? ''}
            onInput={typed(setRounding)}
            onChange={typed(setRounding)}
            // entered once focused: filling it with the value it already shows (even blank) still sets it
            onFocus={entered(setRounding)}
          />
        </label>{' '}
        {fromField('rounding')}{' '}
        In force <span data-testid="setting-rounding-current"><Fig>{settings.data?.rounding ?? ''}</Fig></span>{' '}
        <label>
          Terms (business days){' '}
          <input
            data-testid="setting-terms"
            placeholder="14"
            size={5}
            value={terms ?? settings.data?.terms ?? ''}
            onInput={typed(setTerms)}
            onChange={typed(setTerms)}
            // entered once focused: filling it with the value it already shows (even blank) still sets it
            onFocus={entered(setTerms)}
          />
        </label>{' '}
        {fromField('terms')}{' '}
        In force <span data-testid="setting-terms-current"><Fig>{settings.data?.terms ?? ''}</Fig></span>{' '}
        {GRADES.map((grade) => (
          <span key={grade}>
            <label>
              Terms for grade {grade} (business days){' '}
              <input
                data-testid={`setting-terms-${grade}`}
                placeholder={`${settings.data?.terms ?? ''} (blank: sheet's terms)`}
                size={5}
                value={gradeTerms[grade] ?? settings.data?.gradeTerms?.[grade] ?? ''}
                onInput={typed(setGrade(grade))}
                onChange={typed(setGrade(grade))}
                // entered once focused: filling it with the value it already shows (even blank) still sets it
                onFocus={entered(setGrade(grade))}
              />
            </label>{' '}
            {fromField(`terms-${grade}`)}{' '}
            In force <span data-testid={`setting-terms-${grade}-current`}><Fig>{settings.data?.gradeTerms?.[grade] ?? ''}</Fig></span>{' '}
          </span>
        ))}
        {GRADES.map((grade) => (
          <span key={`grace-${grade}`}>
            <label>
              Grace for grade {grade} (days){' '}
              <input
                data-testid={`setting-grace-${grade}`}
                placeholder="blank: none"
                size={5}
                value={gradeGrace[grade] ?? settings.data?.gradeGrace?.[grade] ?? ''}
                onInput={typed(setGrace(grade))}
                onChange={typed(setGrace(grade))}
                // entered once focused: filling it with the value it already shows (even blank) still sets it
                onFocus={entered(setGrace(grade))}
              />
            </label>{' '}
            {fromField(`grace-${grade}`)}{' '}
            In force <span data-testid={`setting-grace-${grade}-current`}><Fig>{settings.data?.gradeGrace?.[grade] ?? ''}</Fig></span>{' '}
          </span>
        ))}
        <label>
          Late percent{' '}
          <input
            data-testid="setting-late-pct"
            placeholder="0.00"
            size={8}
            value={latePct ?? settings.data?.latePct ?? ''}
            onInput={typed(setLatePct)}
            onChange={typed(setLatePct)}
            // entered once focused: filling it with the value it already shows (even blank) still sets it
            onFocus={entered(setLatePct)}
          />
        </label>{' '}
        {fromField('late-pct')}{' '}
        In force <span data-testid="setting-late-pct-current"><Fig>{settings.data?.latePct ?? ''}</Fig></span>{' '}
        <label>
          Policy date{' '}
          <input
            data-testid="setting-policy-date"
            placeholder="YYYY-MM-DD (blank: today)"
            size={12}
            value={policyDate ?? settings.data?.policyDate ?? ''}
            onInput={typed(setPolicyDate)}
            onChange={typed(setPolicyDate)}
            // entered once focused: filling it with the value it already shows (even blank) still sets it
            onFocus={entered(setPolicyDate)}
          />
        </label>{' '}
        In force <span data-testid="setting-policy-date-current"><Fig>{settings.data?.policyDate ?? ''}</Fig></span>{' '}
        <label>
          Period numbering from{' '}
          <input
            data-testid="setting-period-numbering-from"
            placeholder="YYYY-MM-DD (blank: off)"
            size={12}
            value={numberingFrom ?? settings.data?.periodNumberingFrom ?? ''}
            onInput={typed(setNumberingFrom)}
            onChange={typed(setNumberingFrom)}
            // entered once focused: filling it with the value it already shows (even blank) still sets it
            onFocus={entered(setNumberingFrom)}
          />
        </label>{' '}
        In force <span data-testid="setting-period-numbering-from-current"><Fig>{settings.data?.periodNumberingFrom ?? ''}</Fig></span>{' '}
        <label>
          Entry date{' '}
          <input
            data-testid="setting-entry-date"
            placeholder="YYYY-MM-DD (blank: off)"
            size={12}
            value={entryDate ?? settings.data?.entryDate ?? ''}
            onInput={typed(setEntryDate)}
            onChange={typed(setEntryDate)}
            // entered once focused: filling it with the value it already shows (even blank) still sets it
            onFocus={entered(setEntryDate)}
          />
        </label>{' '}
        In force <span data-testid="setting-entry-date-current"><Fig>{settings.data?.entryDate ?? ''}</Fig></span>{' '}
        <label>
          Grace days{' '}
          <input
            data-testid="setting-grace-days"
            placeholder="days (blank: off)"
            size={5}
            value={graceDays ?? settings.data?.graceDays ?? ''}
            onInput={typed(setGraceDays)}
            onChange={typed(setGraceDays)}
            // entered once focused: filling it with the value it already shows (even blank) still sets it
            onFocus={entered(setGraceDays)}
          />
        </label>{' '}
        In force <span data-testid="setting-grace-days-current"><Fig>{settings.data?.graceDays ?? ''}</Fig></span>{' '}
        <label>
          Escalate after{' '}
          <input
            data-testid="setting-escalate-after"
            placeholder="days (blank: off)"
            size={5}
            value={escalateAfter ?? settings.data?.escalateAfter ?? ''}
            onInput={typed(setEscalateAfter)}
            onChange={typed(setEscalateAfter)}
            // entered once focused: filling it with the value it already shows (even blank) still sets it
            onFocus={entered(setEscalateAfter)}
          />
        </label>{' '}
        In force <span data-testid="setting-escalate-after-current"><Fig>{settings.data?.escalateAfter ?? ''}</Fig></span>{' '}
        <label>
          Review SLA{' '}
          <input
            data-testid="setting-review-sla"
            placeholder="days (blank: none)"
            size={5}
            value={reviewSla ?? settings.data?.reviewSla ?? ''}
            onInput={typed(setReviewSla)}
            onChange={typed(setReviewSla)}
            // entered once focused: filling it with the value it already shows (even blank) still sets it
            onFocus={entered(setReviewSla)}
          />
        </label>{' '}
        In force <span data-testid="setting-review-sla-current"><Fig>{settings.data?.reviewSla ?? ''}</Fig></span>{' '}
        <label>
          Pending SLA{' '}
          <input
            data-testid="setting-pending-sla"
            placeholder="days (blank: none)"
            size={5}
            value={pendingSla ?? settings.data?.pendingSla ?? ''}
            onInput={typed(setPendingSla)}
            onChange={typed(setPendingSla)}
            // entered once focused: filling it with the value it already shows (even blank) still sets it
            onFocus={entered(setPendingSla)}
          />
        </label>{' '}
        In force <span data-testid="setting-pending-sla-current"><Fig>{settings.data?.pendingSla ?? ''}</Fig></span>{' '}
        <label>
          Max open claims per person{' '}
          <input
            data-testid="setting-max-open"
            placeholder="count (blank: none)"
            size={5}
            value={maxOpen ?? settings.data?.maxOpen ?? ''}
            onInput={typed(setMaxOpen)}
            onChange={typed(setMaxOpen)}
            // entered once focused: filling it with the value it already shows (even blank) still sets it
            onFocus={entered(setMaxOpen)}
          />
        </label>{' '}
        In force <span data-testid="setting-max-open-current"><Fig>{settings.data?.maxOpen ?? ''}</Fig></span>{' '}
        <label>
          Score mid{' '}
          <input
            data-testid="setting-score-mid"
            placeholder="whole number (blank: none)"
            size={5}
            value={scoreMid ?? settings.data?.scoreMid ?? ''}
            onInput={typed(setScoreMid)}
            onChange={typed(setScoreMid)}
            // entered once focused: filling it with the value it already shows (even blank) still sets it
            onFocus={entered(setScoreMid)}
          />
        </label>{' '}
        In force <span data-testid="setting-score-mid-current"><Fig>{settings.data?.scoreMid ?? ''}</Fig></span>{' '}
        <label>
          Score high{' '}
          <input
            data-testid="setting-score-high"
            placeholder="whole number (blank: none)"
            size={5}
            value={scoreHigh ?? settings.data?.scoreHigh ?? ''}
            onInput={typed(setScoreHigh)}
            onChange={typed(setScoreHigh)}
            // entered once focused: filling it with the value it already shows (even blank) still sets it
            onFocus={entered(setScoreHigh)}
          />
        </label>{' '}
        In force <span data-testid="setting-score-high-current"><Fig>{settings.data?.scoreHigh ?? ''}</Fig></span>{' '}
        <label>
          Score log{' '}
          <input
            data-testid="setting-score-log"
            placeholder="on (blank: off)"
            size={3}
            value={scoreLog ?? settings.data?.scoreLog ?? ''}
            onInput={typed(setScoreLog)}
            onChange={typed(setScoreLog)}
            // entered once focused: filling it with the value it already shows (even blank) still sets it
            onFocus={entered(setScoreLog)}
          />
        </label>{' '}
        In force <span data-testid="setting-score-log-current">{settings.data?.scoreLog ?? ''}</span>{' '}
        <label>
          Proof kinds{' '}
          <input
            data-testid="setting-proof-kinds"
            placeholder="receipt,photo (blank: none)"
            size={14}
            value={proofKinds ?? settings.data?.proofKinds ?? ''}
            onInput={typed(setProofKinds)}
            onChange={typed(setProofKinds)}
            // entered once focused: filling it with the value it already shows (even blank) still sets it
            onFocus={entered(setProofKinds)}
          />
        </label>{' '}
        In force <span data-testid="setting-proof-kinds-current">{settings.data?.proofKinds ?? ''}</span>{' '}
        <label>
          Default grade{' '}
          <input
            data-testid="setting-default-grade"
            placeholder="A, B or C (blank: A)"
            size={3}
            value={defaultGrade ?? settings.data?.defaultGrade ?? ''}
            onInput={typed(setDefaultGrade)}
            onChange={typed(setDefaultGrade)}
            // entered once focused: filling it with the value it already shows (even blank) still sets it
            onFocus={entered(setDefaultGrade)}
          />
        </label>{' '}
        In force <span data-testid="setting-default-grade-current">{settings.data?.defaultGrade ?? ''}</span>{' '}
        <label>
          Pot{' '}
          <input
            data-testid="setting-pot"
            placeholder="0.00 (blank: none)"
            size={10}
            value={pot ?? settings.data?.pot ?? ''}
            onInput={typed(setPot)}
            onChange={typed(setPot)}
            // entered once focused: filling it with the value it already shows (even blank) still sets it
            onFocus={entered(setPot)}
          />
        </label>{' '}
        In force <span data-testid="setting-pot-current"><Fig>{settings.data?.pot ?? ''}</Fig></span>{' '}
        <label>
          Alert threshold{' '}
          <input
            data-testid="setting-alert-threshold"
            placeholder="0.00 (blank: off)"
            size={10}
            value={alertThreshold ?? settings.data?.alertThreshold ?? ''}
            onInput={typed(setAlertThreshold)}
            onChange={typed(setAlertThreshold)}
            // entered once focused: filling it with the value it already shows (even blank) still sets it
            onFocus={entered(setAlertThreshold)}
          />
        </label>{' '}
        In force <span data-testid="setting-alert-threshold-current"><Fig>{settings.data?.alertThreshold ?? ''}</Fig></span>{' '}
        <label>
          Parent sheet{' '}
          <input
            data-testid="setting-parent"
            placeholder="sheet id (blank: none)"
            size={16}
            value={parent ?? settings.data?.parent ?? ''}
            onInput={typed(setParent)}
            onChange={typed(setParent)}
            // entered once focused: filling it with the value it already shows (even blank) still sets it
            onFocus={entered(setParent)}
          />
        </label>{' '}
        In force <span data-testid="setting-parent-current">{settings.data?.parent ?? ''}</span>{' '}
        <label>
          Fiscal year starts in month{' '}
          <input
            data-testid="setting-fiscal-start-month"
            placeholder="1 to 12"
            size={3}
            value={fiscalStart ?? settings.data?.fiscalStartMonth ?? ''}
            onInput={typed(setFiscalStart)}
            onChange={typed(setFiscalStart)}
            // entered once focused: filling it with the value it already shows still sets it
            onFocus={entered(setFiscalStart)}
          />
        </label>{' '}
        In force <span data-testid="setting-fiscal-start-month-current"><Fig>{settings.data?.fiscalStartMonth ?? ''}</Fig></span>{' '}
        <fieldset data-testid="permission-matrix">
          <legend>Who may do what (blank: the standing rule)</legend>
          {PERM_ACTIONS.map((action) => (
            <span key={action}>
              <label>
                {action}{' '}
                <input
                  data-testid={`setting-perm-${action}`}
                  placeholder={PERM_STANDING[action]}
                  size={14}
                  value={perms[action] ?? settings.data?.permissions?.[action] ?? ''}
                  onInput={typed(setPerm(action))}
                  onChange={typed(setPerm(action))}
                  // entered once focused: filling it with the value it already shows (even blank) still sets it
                  onFocus={entered(setPerm(action))}
                />
              </label>{' '}
              In force <span data-testid={`setting-perm-${action}-current`}><Fig>{settings.data?.permissions?.[action] ?? ''}</Fig></span>{' '}
            </span>
          ))}
        </fieldset>
        Policy version <span data-testid="policy-version"><Fig>{settings.data?.policyVersion ?? ''}</Fig></span>{' '}
        <button type="submit" data-testid="settings-save" disabled={save.isPending}>
          Save settings
        </button>
        {(invalid !== null || save.isError || settings.isError) && (
          <p data-testid="settings-error">
            {invalid !== null
              ? invalid
              : settings.isError
              ? 'Could not load the settings.'
              : 'Could not save the settings.'}
          </p>
        )}
      </form>
    </section>
  );
}

/** The policy viewer: one line per policy version, oldest first — its number, its from-date (or
 *  "start" when it has none), the setting it changed with its value, and the count of the sheet's
 *  claims whose policy version it is. Shown (and re-read) by its button. */
function PolicyViewer({ sheet }: { sheet: string }) {
  const [shown, setShown] = useState(false);
  const lines = usePolicyLines(sheet);
  return (
    <section>
      <h2>Policy versions</h2>
      <button
        type="button"
        data-testid="policy-show"
        onClick={() => {
          setShown(true);
          void lines.refetch();
        }}
      >
        Show policy versions
      </button>
      {shown && (
        <ul>
          {(lines.data ?? []).map((l) => (
            <li key={l.number} data-testid="policy-line">
              {`${l.number} ${l.from ?? 'start'} ${l.key}=${l.value ?? ''} ${l.claims}`}
            </li>
          ))}
        </ul>
      )}
      {shown && lines.isError && <p data-testid="policy-error">Could not load the policy versions.</p>}
    </section>
  );
}

export const contributions = [
  SheetBody.fill({ order: 3, Component: Roles }),
  SheetBody.fill({ order: 4, Component: Settings }),
  SheetBody.fill({ order: 4.5, Component: Delegations }),
  SheetBody.fill({ order: 4.6, Component: PolicyViewer }),
];
