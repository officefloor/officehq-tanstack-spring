import { Fig } from '../locale/locale';
import { ColumnChooser, useShowsColumn } from '../columns/columns';
import { useEffect, useState } from 'react';
import { useIsFetching, useMutation, useQueryClient } from '@tanstack/react-query';
import { HttpError } from '../../api/http';
import { useSubmitOnce } from '../../api/once';
import { HomeMain } from '../../slots/defs/homeMain';
import { asFlag, asNumber, useSearchParam } from '../../url/useSearchParam';
import { useCurrentUser } from '../session/session';
import { sheetKey, useRealToday, useSheet, useSheetToday } from '../sheet/sheet';
import { downloadCsv } from '../../api/csv';
import { compareNames, addAlias, mergePerson, undoMergePerson, transferPerson, undoTransferPerson, showAliases, addPatron, bulkGradePeople, bulkRetirePeople, bulkHoldPeople, backingCents, patronShares, isActive, gradeOn, nameWithGrade, addPerson, liveClaims, peopleKey, retirePerson, unretirePerson, gradePerson, takeStatement, cancelStatement, watchPerson, flagPerson, flagShown, setPersonApprover, movePerson, addHold, updatePerson, usePeople, importPeople, claimedClaims } from './people';
import type { BulkGradeResult, BulkHoldResult, BulkRetireResult, ImportResult, Person, PersonInput } from './people';
import { scoreBand, useActingRole, useCapCents, useFloorCents, useLateTerms, useRoles, useSettings } from '../settings/settings';
import { useCrews } from '../crews/crews';
import type { Crew } from '../crews/crews';
import { agedDueCents, bulkOpenClaims, bulkReassignClaims, bulkRedateClaims, bulkSettleClaims, bulkVoidClaims, cappedCents, claimDueCents, claimed, claimsKey, tagsKey, overdue, pasteClaims, personDueCents, quickAddClaim, personScore, settledOpenCents, shareMovesOf, useClaims } from '../claims/claims';
import type { BulkOpenResult, BulkReassignResult, BulkRedateResult, BulkSettleResult, BulkVoidResult, PasteResult, QuickAddInput } from '../claims/claims';
import { timelineLines } from './timeline';
import { statusCounts } from '../claims/totals';
import { PersonClaims } from '../claims/PersonClaims';
import { useVoidReasons } from '../voidreasons/voidreasons';
import { PersonPlans } from '../plans/PersonPlans';
import { usePeopleDue } from './due';
import { fromCents, showDue, useRates } from '../rates/rates';
import { periodOf, personPeriodCarriedCents, personPeriodDueCents, usePeriods } from '../periods/periods';
import { personCutCents, usePools } from '../pools/pools';
import { useSheetGrades } from '../grades/grades';

/** The row’s last action taken (hold, watch, retire or statement): only its error shows, so taking the
 *  next action on a row removes the error an earlier one left. */
type RowAction = { lastAction: string | undefined; onAction: (key: string) => void };

/** The person's own terms as the row shows them: blank when they have none. */
const showTerms = (p: Person) => (p.terms === null || p.terms === undefined ? '' : String(p.terms));

/** The person's contact as the row and the editor show it: blank when they have none. */
const showContact = (p: Person) => p.contact ?? '';

/** The person's tags as the row and the editor show them: sorted, comma and space separated. */
const showTags = (p: Person) => (p.tags ?? []).join(', ');

/** The keys the list can be sorted by on the screen. */
const SORT_KEYS = ['added', 'name', 'grade', 'due-total'] as const;
type SortKey = (typeof SORT_KEYS)[number];
const asSortKey = (raw: unknown): SortKey =>
  (SORT_KEYS as readonly unknown[]).includes(raw) ? (raw as SortKey) : 'added';

/** Whom a restricted user sees on the people list: the people with the user's name and everyone in a
 *  crew one of them leads or belongs to. */
function restrictedView(people: Person[], crews: Crew[], user: string): Set<number> {
  const own = new Set(people.filter((p) => p.name.trim() === user.trim()).map((p) => p.id));
  const seen = new Set(own);
  for (const crew of crews) {
    const ids = [...(crew.lead ? [crew.lead.id] : []), ...crew.members.map((m) => m.id)];
    if (ids.some((id) => own.has(id))) for (const id of ids) seen.add(id);
  }
  return seen;
}

const EMPTY: PersonInput = { name: '', grade: 'A', gradeFrom: '', terms: '', termsFrom: '', contact: '', tags: '' };

// The people on the sheet: one form adds a person, or, with a person's editor open, saves their
// changes. The list shows everyone by their position in it (a new person goes to the end).
function People({ sheetId }: { sheetId: string }) {
  const sheetGrades = useSheetGrades(sheetId);
  const shows = useShowsColumn();
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const people = usePeople(sheetId);
  const claims = useClaims(sheetId);
  // A restricted user's list shows only their crews' people and themselves (every figure is still
  // over everyone); until the roles are read, no row shows, and until the crews are, only themselves.
  const rolesRead = useRoles(sheetId).isSuccess;
  const role = useActingRole(sheetId, user);
  const crews = useCrews(sheetId).data;
  // The people this user quick-added on this load of the sheet stay on their list until it is re-loaded.
  const [quickAdded, setQuickAdded] = useState<{ sheetId: string; ids: Set<number> }>({ sheetId, ids: new Set() });
  // Loading another sheet (or re-loading this one through another) forgets them.
  if (quickAdded.sheetId !== sheetId) setQuickAdded({ sheetId, ids: new Set() });
  const addedHere = quickAdded.sheetId === sheetId ? quickAdded.ids : new Set<number>();
  const restrictedTo = role === 'restricted'
    ? new Set([...restrictedView(people.data ?? [], crews ?? [], user), ...addedHere]) : undefined;
  const listed = (p: Person) => rolesRead && (restrictedTo === undefined || restrictedTo.has(p.id));
  const rates = useRates(sheetId).data;
  const floor = useFloorCents(sheetId);
  const cap = useCapCents(sheetId);
  const settingsData = useSettings(sheetId).data;
  const today = useSheetToday();
  const realToday = useRealToday();
  const lateTerms = useLateTerms(sheetId);
  const periods = usePeriods(sheetId).data ?? [];
  const pools = usePools(sheetId).data ?? [];
  const [editingId, setEditingId] = useSearchParam('editPerson', asNumber);
  const [form, setForm] = useState<PersonInput>(EMPTY);
  // Each row's last action taken (see RowAction).
  const [lastAction, setLastAction] = useState<Record<number, string>>({});
  const takeAction = (id: number, key: string) => setLastAction((m) => ({ ...m, [id]: key }));
  // Off when the screen is first opened; loading a sheet leaves it as it is.
  const [showRetired, setShowRetired] = useSearchParam('showRetired', asFlag);
  // How this screen orders the list (added: list order). Only the screen's order changes: positions,
  // rollups and every action taken in list order are left as they are.
  const [sortBy, setSortBy] = useSearchParam('sortBy', asSortKey);
  // The claims selected (by their checkboxes) for a bulk action.
  const [selectedClaims, setSelectedClaims] = useState<ReadonlySet<number>>(new Set());
  const selectClaim = (id: number, on: boolean) =>
    setSelectedClaims((s) => {
      const next = new Set(s);
      if (on) next.add(id);
      else next.delete(id);
      return next;
    });

  // The people selected (by their checkboxes) for a bulk grade.
  const [selectedPeople, setSelectedPeople] = useState<ReadonlySet<number>>(new Set());
  const selectPerson = (id: number, on: boolean) =>
    setSelectedPeople((s) => {
      const next = new Set(s);
      if (on) next.add(id);
      else next.delete(id);
      return next;
    });

  const save = useMutation({
    mutationFn: (p: PersonInput) =>
      editingId !== undefined ? updatePerson(sheetId, editingId, p, user) : addPerson(sheetId, p, user),
    onSuccess: async () => {
      setForm(EMPTY);
      setEditingId(undefined);
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: tagsKey(sheetId) }),
      ]);
    },
    // Someone else saved the person since the editor loaded them (412): nothing was stored. The
    // editor stays open and shows the person as the store holds them now.
    // Any other refused edit (a bad name, grade or terms) stored nothing either: the editor closes,
    // leaving the form's error showing, so the form is back to adding a person.
    onError: async (error, p) => {
      if (editingId === undefined) return;
      if (!(error instanceof HttpError && error.status === 412)) {
        setForm(EMPTY);
        setEditingId(undefined);
        return;
      }
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
      const now = queryClient.getQueryData<Person[]>(peopleKey(sheetId))?.find((x) => x.id === editingId);
      if (now && p.version !== undefined) {
        setForm({ name: now.name, grade: gradeOn(now.grades, realToday), gradeFrom: '', terms: showTerms(now), termsFrom: '', contact: showContact(now), tags: showTags(now), version: now.version });
      }
    },
  });
  const submitOnce = useSubmitOnce();

  const change = (patch: Partial<PersonInput>) => {
    setForm((f) => ({ ...f, ...patch }));
    save.reset();
  };

  const openEditor = (p: Person) => {
    save.reset();
    // The grade as the row shows it, and no from-date: saving it unchanged records no grade.
    setForm({ name: p.name, grade: gradeOn(p.grades, realToday), gradeFrom: '', terms: showTerms(p), termsFrom: '', contact: showContact(p), tags: showTags(p), version: p.version });
    setEditingId(p.id);
  };

  const cancel = () => {
    save.reset();
    setForm(EMPTY);
    setEditingId(undefined);
  };

  // Every person's due-total (undefined: n/a), retired or not, for the row and the export: at most
  // the cap less their cut total (not below 0.00), the sum of their figures above that being their excess.
  const { dueById, excessById } = usePeopleDue(sheetId);
  const shownGrade = (p: Person) => (today !== '' ? gradeOn(p.grades, today) : p.grade);

  // The list as the screen shows it: sorted by the chosen key, equal keys keeping list order.
  const sortedPeople = (list: Person[]): Person[] => {
    if (sortBy === 'added') return list;
    const cmp = (a: Person, b: Person): number => {
      if (sortBy === 'name') return compareNames(a.name, b.name);
      if (sortBy === 'grade') return shownGrade(a).localeCompare(shownGrade(b));
      const x = dueById.get(a.id);
      const y = dueById.get(b.id);
      if (x === undefined || y === undefined) return x === y ? 0 : x === undefined ? 1 : -1;
      return x < y ? -1 : x > y ? 1 : 0;
    };
    return list.map((p, i) => ({ p, i })).sort((a, b) => cmp(a.p, b.p) || a.i - b.i).map((e) => e.p);
  };

  // Downloads everyone, retired included, in list order, with the figures as the list shows them.
  const writePeople = () => {
    const lines = [['name', 'grade', 'retired-from', 'due-total']];
    for (const p of people.data ?? []) {
      lines.push([p.name, shownGrade(p), p.retiredFrom ?? '', showDue(dueById.get(p.id))]);
    }
    downloadCsv(lines, 'people.csv');
  };

  // Downloads every claim, retired people's included, people in list order and each person's claims
  // oldest first (the list holds them newest first), with the figures as their rows show them.
  const writeClaims = () => {
    const lines = [['person', 'number', 'date', 'amount', 'due', 'status', 'period']];
    for (const p of people.data ?? []) {
      const own = (claims.data ?? []).filter((c) => c.personId === p.id).reverse();
      for (const c of own) {
        lines.push([
          p.name,
          c.number == null ? '' : String(c.number),
          c.date,
          c.amount,
          showDue(claimDueCents(c, rates, p.grades, floor, lateTerms)),
          c.status,
          periodOf(periods, c.dueBy)?.name ?? '',
        ]);
      }
    }
    downloadCsv(lines, 'claims.csv');
  };

  // Downloads the period figures: one line per person and period, people in list order (retired
  // people's included) and periods in the order added, with the figures as the rows show them.
  const writePeriods = () => {
    const lines = [['person', 'period', 'figure', 'carried']];
    const added = [...periods].sort((a, b) => a.id - b.id);
    for (const p of people.data ?? []) {
      const own = (claims.data ?? []).filter((c) => c.personId === p.id);
      for (const pd of added) {
        lines.push([
          p.name,
          pd.name,
          fromCents(personPeriodDueCents(pd, p, own, rates, floor, lateTerms, today)),
          fromCents(personPeriodCarriedCents(pd, periods, p, own, rates, floor, lateTerms, today)),
        ]);
      }
    }
    downloadCsv(lines, 'periods.csv');
  };

  // Downloads the person's statement: their claims bound by their last statement, oldest first (the
  // list holds them newest first), each with the bound figure as its row shows it.
  const writeStatement = (personId: number) => {
    const p = (people.data ?? []).find((q) => q.id === personId);
    const lines = [['number', 'date', 'amount', 'figure', 'status']];
    if (p !== undefined) {
      const own = (claims.data ?? []).filter((c) => c.personId === p.id && c.stated).reverse();
      for (const c of own) {
        lines.push([
          c.number == null ? '' : String(c.number),
          c.date,
          c.amount,
          showDue(claimDueCents(c, rates, p.grades, floor, lateTerms)),
          c.status,
        ]);
      }
    }
    downloadCsv(lines, `statement-${personId}.csv`);
  };

  // Downloads one person's row: a line per cell, each with the value exactly as the row shows it
  // (a cell the row does not show is left blank).
  const personExportCells = [
    'person-name', 'person-grade', 'person-claimed', 'person-due-total', 'person-statement-count',
    'person-overdue-total', 'person-hold', 'person-retired', 'person-aliases', 'person-score',
  ];
  const writePersonRow = (personId: number) => {
    const row = document.querySelector(`[data-testid="person-row-${personId}"]`);
    const lines = [['cell', 'value']];
    for (const cell of personExportCells) {
      const el = row?.querySelector(`[data-testid="${cell}"]`);
      lines.push([cell, el?.textContent ?? '']);
    }
    downloadCsv(lines, `person-${personId}.csv`);
  };

  // An export is written once every read on screen has its answer, so one taken just after the
  // as-of date is set (or cleared) has the figures as of that date, not the ones being replaced.
  const fetching = useIsFetching();
  const [pendingExport, setPendingExport] = useState<{ kind: 'people' | 'claims' | 'periods' | 'statement' | 'person'; personId?: number } | undefined>();
  useEffect(() => {
    if (pendingExport === undefined || fetching > 0) return;
    setPendingExport(undefined);
    if (pendingExport.kind === 'people') writePeople();
    else if (pendingExport.kind === 'periods') writePeriods();
    else if (pendingExport.kind === 'statement') writeStatement(pendingExport.personId!);
    else if (pendingExport.kind === 'person') writePersonRow(pendingExport.personId!);
    else writeClaims();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [pendingExport, fetching]);
  const exportPeople = () => setPendingExport({ kind: 'people' });
  const exportClaims = () => setPendingExport({ kind: 'claims' });
  const exportPeriods = () => setPendingExport({ kind: 'periods' });
  const exportStatement = (personId: number) => setPendingExport({ kind: 'statement', personId });
  const exportPerson = (personId: number) => setPendingExport({ kind: 'person', personId });

  return (
    <section data-testid="people">
      <h2>People</h2>
      <form
        data-testid="person-form"
        onSubmit={(e) => {
          e.preventDefault();
          // The server refuses a blank name (400), a name already in use on the sheet (409) or an
          // edit of a person someone else has saved since the editor loaded them (412), each of
          // which shows the form's error. A submit made while one is unanswered is dropped.
          submitOnce(() => {
            save.reset();
            return save.mutateAsync(form);
          });
        }}
      >
        <label>
          Name{' '}
          <input data-testid="person-form-name" value={form.name} onChange={(e) => change({ name: e.target.value })} />
        </label>{' '}
        <label>
          Grade{' '}
          <select data-testid="person-form-grade" value={form.grade} onChange={(e) => change({ grade: e.target.value })}>
            {sheetGrades.map((g) => (
              <option key={g} value={g}>
                {g}
              </option>
            ))}
          </select>
        </label>{' '}
        <label>
          Grade from{' '}
          <input
            type="date"
            data-testid="person-form-grade-from"
            value={form.gradeFrom}
            onChange={(e) => change({ gradeFrom: e.target.value })}
          />
        </label>{' '}
        <label>
          Terms (days){' '}
          <input
            data-testid="person-form-terms"
            inputMode="numeric"
            value={form.terms}
            onChange={(e) => change({ terms: e.target.value })}
          />
        </label>{' '}
        <label>
          Terms from{' '}
          <input
            type="date"
            data-testid="person-form-terms-from"
            value={form.termsFrom}
            onChange={(e) => change({ termsFrom: e.target.value })}
          />
        </label>{' '}
        <label>
          Contact{' '}
          <input data-testid="person-form-contact" value={form.contact} onChange={(e) => change({ contact: e.target.value })} />
        </label>{' '}
        <label>
          Tags{' '}
          <input data-testid="person-form-tags" placeholder="Tags (comma separated)" value={form.tags} onChange={(e) => change({ tags: e.target.value })} />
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
            {save.error instanceof HttpError && save.error.status === 412
              ? 'Someone else saved this person meanwhile; the form now shows their current values.'
              : save.error instanceof HttpError && save.error.status === 409
                ? 'That name or contact is already in use on this sheet.'
                : 'A person needs a name, a grade of A, B or C, and terms (if any) of a whole number of days.'}
          </span>
        )}
      </form>
      <QuickAdd
        sheetId={sheetId}
        onAdded={(personId) => setQuickAdded({ sheetId, ids: new Set([...addedHere, personId]) })}
      />
      <PasteClaims sheetId={sheetId} />
      <ImportPeople sheetId={sheetId} />
      <label>
        <input
          type="checkbox"
          data-testid="show-retired"
          checked={showRetired}
          onChange={(e) => setShowRetired(e.target.checked ? true : undefined)}
        />{' '}
        Show retired
      </label>{' '}
      <label>
        Sort by{' '}
        <select
          data-testid="sort-by"
          value={sortBy}
          onChange={(e) => setSortBy(e.target.value === 'added' ? undefined : (e.target.value as SortKey))}
        >
          {SORT_KEYS.map((k) => (
            <option key={k} value={k}>{k}</option>
          ))}
        </select>
      </label>{' '}
      <button type="button" data-testid="export-people" onClick={exportPeople}>
        Export CSV
      </button>{' '}
      <button type="button" data-testid="export-claims" onClick={exportClaims}>
        Export claims
      </button>{' '}
      <button type="button" data-testid="export-periods" onClick={exportPeriods}>
        Export periods
      </button>
      <BulkOpen sheetId={sheetId} selected={selectedClaims} onDone={() => setSelectedClaims(new Set())} />
      <BulkSettle sheetId={sheetId} selected={selectedClaims} onDone={() => setSelectedClaims(new Set())} />
      <BulkReassign sheetId={sheetId} people={people.data ?? []} selected={selectedClaims} onDone={() => setSelectedClaims(new Set())} />
      <BulkRedate sheetId={sheetId} selected={selectedClaims} onDone={() => setSelectedClaims(new Set())} />
      <BulkVoid sheetId={sheetId} selected={selectedClaims} onDone={() => setSelectedClaims(new Set())} />
      <BulkGrade sheetId={sheetId} selected={selectedPeople} onDone={() => setSelectedPeople(new Set())} />
      <BulkRetire sheetId={sheetId} selected={selectedPeople} onDone={() => setSelectedPeople(new Set())} />
      <BulkHold sheetId={sheetId} selected={selectedPeople} onDone={() => setSelectedPeople(new Set())} />
      <ColumnChooser />
      <table data-testid="people-list">
        <thead>
          <tr>
            <th />
            <th>Name</th>
            <th>From sheet</th>
            <th>Grade</th>
            {shows('terms') && <th>Terms</th>}
            {shows('contact') && <th>Contact</th>}
            <th>Tags</th>
            <th>Aliases</th>
            <th>Clashing</th>
            {shows('claimed') && <th>Claimed</th>}
            {shows('due-total') && <th>Due total</th>}
            {periods.map((pd) => (
              <th key={pd.id}>Due {pd.name}</th>
            ))}
            {periods.map((pd) => (
              <th key={`carried-${pd.id}`}>Carried {pd.name}</th>
            ))}
            <th>Cut total</th>
            <th>Settled total</th>
            <th>Score</th>
            <th>Band</th>
            <th>Open total</th>
            {shows('excess') && <th>Excess</th>}
            <th>Aged 0–30</th>
            <th>Aged 31–60</th>
            <th>Aged 61+</th>
            <th>Open claims</th>
            <th>Settled claims</th>
            {shows('overdue-count') && <th>Overdue</th>}
            {shows('overdue-total') && <th>Overdue total</th>}
            {shows('retired') && <th>Retired</th>}
            <th>Retired from</th>
            <th>Past retirements</th>
            <th>Timeline</th>
            <th>Snapshots</th>
            <th>Statements</th>
            <th>Active</th>
            <th>Hold</th>
            <th>Patrons</th>
            {shows('backing') && <th>Backing</th>}
            <th>Watched</th>
            <th>Flag</th>
            <th>Approver</th>
            <th />
            <th>Retire</th>
            <th>Statements</th>
            <th>Plans</th>
            <th>Claims</th>
          </tr>
        </thead>
        <tbody>
          {(() => {
            const byId = new Map((people.data ?? []).map((q) => [q.id, q]));
            const moves = shareMovesOf(liveClaims(claims.data ?? [], people.data ?? [], today), people.data ?? [], rates, floor, lateTerms);
            return sortedPeople((people.data ?? []).filter((p) => (showRetired || !p.retired) && listed(p))).map((p) => {
            const own = (claims.data ?? []).filter((c) => c.personId === p.id);
            // The person's claims per status, counted as the header counts the sheet's.
            const byStatus = statusCounts(own);
            // A hold takes nothing out of the person's totals.
            const live = liveClaims(own, [p], today);
            // The due-total is the sum of the counted claims' rounded figures (see personDueCents).
            const late = overdue(live, lateTerms, () => p.grades, (c) => claimDueCents(c, rates, p.grades, floor, lateTerms));
            const aged = agedDueCents(live, today, (c) => claimDueCents(c, rates, p.grades, floor, lateTerms));
            const split = settledOpenCents(live, (c) => claimDueCents(c, rates, p.grades, floor, lateTerms), moves.get(p.id));
            return (
            <tr key={p.id} data-testid={`person-row-${p.id}`}>
              <td>
                <input
                  type="checkbox"
                  data-testid="person-select"
                  aria-label={`Select ${p.name}`}
                  checked={selectedPeople.has(p.id)}
                  onChange={(e) => selectPerson(p.id, e.target.checked)}
                />
              </td>
              <td data-testid="person-name" style={{ whiteSpace: 'pre' }}>{nameWithGrade(p, today)}</td>
              <td data-testid="person-origin">{p.origin ?? ''}</td>
              <td data-testid="person-grade">{shownGrade(p)}</td>
              <td>
                <PersonInlineGrade sheetId={sheetId} person={p} shown={shownGrade(p)} lastAction={lastAction[p.id]} onAction={(k) => takeAction(p.id, k)} />
              </td>
              {shows('terms') && <td data-testid="person-terms">{showTerms(p)}</td>}
              {shows('contact') && <td data-testid="person-contact">{showContact(p)}</td>}
              <td data-testid="person-tags">{showTags(p)}</td>
              <td>
                {shows('aliases') && <span data-testid="person-aliases">{showAliases(p)}</span>}{' '}
                <PersonAliasAdd sheetId={sheetId} person={p} lastAction={lastAction[p.id]} onAction={(k) => takeAction(p.id, k)} />
              </td>
              <td data-testid="person-clashing">{p.clashing ? 'yes' : 'no'}</td>
              {shows('claimed') && <td data-testid="person-claimed"><Fig v={claimed(claimedClaims(own, [p], today))} /></td>}
              {shows('due-total') && <td data-testid="person-due-total"><Fig v={showDue(dueById.get(p.id))} /></td>}
              {periods.map((pd) => (
                <td key={pd.id} data-testid={`person-period-${pd.name}-due-total`}>
                  <Fig v={fromCents(personPeriodDueCents(pd, p, own, rates, floor, lateTerms, today))} />
                </td>
              ))}
              {periods.map((pd) => (
                <td key={`carried-${pd.id}`} data-testid={`person-period-${pd.name}-carried`}>
                  <Fig v={fromCents(personPeriodCarriedCents(pd, periods, p, own, rates, floor, lateTerms, today))} />
                </td>
              ))}
              <td data-testid="person-cut-total"><Fig v={fromCents(personCutCents(pools, p.id))} /></td>
              <td data-testid="person-settled-total"><Fig v={fromCents(split.settled)} /></td>
              <td data-testid="person-score">{personScore(split.scored, late.count).toString()}</td>
              <td data-testid="person-band">{scoreBand(personScore(split.scored, late.count), settingsData)}</td>
              <td data-testid="person-open-total"><Fig v={fromCents(split.open)} /></td>
              {shows('excess') && <td data-testid="person-excess"><Fig v={fromCents(excessById.get(p.id) ?? 0n)} /></td>}
              <td data-testid="person-aged-0-30"><Fig v={fromCents(aged[0])} /></td>
              <td data-testid="person-aged-31-60"><Fig v={fromCents(aged[1])} /></td>
              <td data-testid="person-aged-61"><Fig v={fromCents(aged[2])} /></td>
              <td data-testid="person-claims-OPEN-count">{byStatus.OPEN}</td>
              <td data-testid="person-claims-SETTLED-count">{byStatus.SETTLED}</td>
              {shows('overdue-count') && <td data-testid="person-overdue-count">{late.count}</td>}
              {shows('overdue-total') && <td data-testid="person-overdue-total"><Fig v={fromCents(late.cents)} /></td>}
              {shows('retired') && <td data-testid="person-retired">{p.retired ? 'yes' : 'no'}</td>}
              <td data-testid="person-retired-from">{p.retiredFrom ?? ''}</td>
              <td>
                {(p.retirements ?? []).map((r, i) => (
                  <div key={i} data-testid="person-retirement-line">{`${r.from} to ${r.to}`}</div>
                ))}
              </td>
              <td>
                {timelineLines(p, own).map((line, i) => (
                  <div key={i} data-testid="person-timeline-line">{line}</div>
                ))}
              </td>
              <td>
                {(p.snapshots ?? []).map((s, i) => (
                  <div key={i} data-testid="person-snapshot-line">{`${s.day ?? ''} ${s.dueTotal ?? 'n/a'}`.trim()}</div>
                ))}
              </td>
              <td>
                {(p.statementLines ?? []).map((s, i) => (
                  <div key={i} data-testid="person-statement-line-line">{`${s.date} ${s.dueTotal ?? 'n/a'}`}</div>
                ))}
              </td>
              <td data-testid="person-active">{isActive(p, own, today) ? 'yes' : 'no'}</td>
              <td>
                <PersonHold sheetId={sheetId} person={p} lastAction={lastAction[p.id]} onAction={(k) => takeAction(p.id, k)} />
              </td>
              <td>
                {shows('patrons') && (
<span data-testid="person-patrons">
                  {patronShares(p)
                    .map((s) => ({ patron: byId.get(s.patronId), share: s.share }))
                    .map((s) => ({ name: s.patron?.name ?? '', shown: s.patron ? nameWithGrade(s.patron, today) : '', share: s.share }))
                    .sort((a, b) => (a.name < b.name ? -1 : a.name > b.name ? 1 : 0))
                    .map((s) => `${s.shown} ${fromCents(s.share)}`)
                    .join(', ')}
                </span>
                )}{' '}
                <PersonPatronAdd sheetId={sheetId} person={p} people={people.data ?? []} />
              </td>
              {shows('backing') && (
                <td data-testid="person-backing">
                  <Fig v={fromCents(backingCents(p, claims.data ?? [], today))} />
                </td>
              )}
              <td>
                <PersonMove sheetId={sheetId} person={p} lastAction={lastAction[p.id]} onAction={(k) => takeAction(p.id, k)} />
              </td>
              <td>
                <PersonWatch sheetId={sheetId} person={p} lastAction={lastAction[p.id]} onAction={(k) => takeAction(p.id, k)} />
              </td>
              <td>
                <PersonFlag sheetId={sheetId} person={p} today={today} lastAction={lastAction[p.id]} onAction={(k) => takeAction(p.id, k)} />
              </td>
              <td>
                <PersonApprover sheetId={sheetId} person={p} lastAction={lastAction[p.id]} onAction={(k) => takeAction(p.id, k)} />
              </td>
              <td>
                <button type="button" data-testid={`person-edit-${p.id}`} onClick={() => openEditor(p)}>
                  Edit
                </button>{' '}
                <button type="button" data-testid="person-export" onClick={() => exportPerson(p.id)}>
                  Export
                </button>
              </td>
              <td>
                <PersonRetire sheetId={sheetId} person={p} lastAction={lastAction[p.id]} onAction={(k) => takeAction(p.id, k)} />{' '}
                <PersonUnretire sheetId={sheetId} person={p} lastAction={lastAction[p.id]} onAction={(k) => takeAction(p.id, k)} />
              </td>
              <td>
                <PersonStatement sheetId={sheetId} person={p} onExport={() => exportStatement(p.id)} lastAction={lastAction[p.id]} onAction={(k) => takeAction(p.id, k)} />
              </td>
              <td>
                <PersonMerge sheetId={sheetId} person={p} people={people.data ?? []} lastAction={lastAction[p.id]}
                  onAction={(k) => takeAction(p.id, k)} />
                {' '}
                <PersonMergeUndo sheetId={sheetId} person={p} lastAction={lastAction[p.id]}
                  onAction={(k) => takeAction(p.id, k)} />
              </td>
              <td>
                <PersonTransfer sheetId={sheetId} person={p} lastAction={lastAction[p.id]}
                  onAction={(k) => takeAction(p.id, k)} />{' '}
                <PersonTransferUndo sheetId={sheetId} person={p} lastAction={lastAction[p.id]}
                  onAction={(k) => takeAction(p.id, k)} />
              </td>
              <td>
                <PersonPlans sheetId={sheetId} personId={p.id} />
              </td>
              <td>
                <PersonClaims sheetId={sheetId} personId={p.id} approver={p.approver ?? null} claims={own} rates={rates} grades={p.grades}
                  selected={selectedClaims} onSelect={selectClaim} />
              </td>
            </tr>
            );
          });
          })()}
        </tbody>
      </table>
    </section>
  );
}

// Opens the selected claims together: each that can be opened is opened and numbered in list order
// (people in list order, each person's claims newest first); each that cannot is left as it is.
// Shows how many were opened and how many refused; the counts are cleared while it runs.
function BulkOpen({ sheetId, selected, onDone }: { sheetId: string; selected: ReadonlySet<number>; onDone: () => void }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const open = useMutation({
    mutationFn: (ids: number[]) => bulkOpenClaims(sheetId, ids, user),
    onSuccess: async () => {
      onDone();
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
      ]);
    },
  });
  const result: BulkOpenResult | undefined = open.isSuccess ? open.data : undefined;
  return (
    <div data-testid="bulk-open-bar">
      <button
        type="button"
        data-testid="bulk-open"
        disabled={open.isPending}
        onClick={() => {
          open.reset();
          open.mutate([...selected]);
        }}
      >
        Open selected claims
      </button>
      {result && (
        <>
          {' Opened '}
          <span data-testid="bulk-opened">{result.opened}</span>
          {', refused '}
          <span data-testid="bulk-refused">{result.refused}</span>
        </>
      )}
      {open.isError && (
        <span data-testid="bulk-open-error" role="alert">
          The selected claims could not be opened.
        </span>
      )}
    </div>
  );
}

// Settles the selected claims together, each in list order exactly as its Settle button would (one
// that goes to PENDING counts as settled); each that cannot be settled is left as it is. Shows how
// many were settled and how many refused; the counts are cleared while it runs.
function BulkSettle({ sheetId, selected, onDone }: { sheetId: string; selected: ReadonlySet<number>; onDone: () => void }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const settle = useMutation({
    mutationFn: (ids: number[]) => bulkSettleClaims(sheetId, ids, user),
    onSuccess: async () => {
      onDone();
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: sheetKey(sheetId), exact: true }),
      ]);
    },
  });
  const lastBatch = useSheet().data?.lastSettleBatch;
  const result: BulkSettleResult | undefined = settle.isSuccess ? settle.data : undefined;
  return (
    <div data-testid="bulk-settle-bar">
      <button
        type="button"
        data-testid="bulk-settle"
        disabled={settle.isPending}
        onClick={() => {
          settle.reset();
          settle.mutate([...selected]);
        }}
      >
        Settle selected claims
      </button>
      {' Last batch '}
      <span data-testid="bulk-settle-batch">{lastBatch ?? ''}</span>
      {result && (
        <>
          {' Settled '}
          <span data-testid="bulk-settled">{result.settled}</span>
          {', refused '}
          <span data-testid="bulk-settle-refused">{result.refused}</span>
        </>
      )}
      {settle.isError && (
        <span data-testid="bulk-settle-error" role="alert">
          The selected claims could not be settled.
        </span>
      )}
    </div>
  );
}

// Moves the selected claims to another person together, each in list order exactly as its Move
// button would; each that cannot be moved is left as it is. Shows how many were moved and how many
// refused; the counts are cleared while it runs.
function BulkReassign({ sheetId, people, selected, onDone }: {
  sheetId: string; people: readonly Person[]; selected: ReadonlySet<number>; onDone: () => void;
}) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const [moveTo, setMoveTo] = useState('');
  const [noTarget, setNoTarget] = useState(false);
  const move = useMutation({
    mutationFn: ({ ids, personId }: { ids: number[]; personId: number }) =>
      bulkReassignClaims(sheetId, ids, personId, user),
    onSuccess: async () => {
      onDone();
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
      ]);
    },
  });
  const result: BulkReassignResult | undefined = move.isSuccess ? move.data : undefined;
  return (
    <div data-testid="bulk-reassign-bar">
      <select
        data-testid="bulk-reassign-to"
        aria-label="Move selected claims to"
        value={moveTo}
        onChange={(e) => {
          setMoveTo(e.target.value);
          setNoTarget(false);
          move.reset();
        }}
      >
        <option value="">Move to…</option>
        {people.map((p) => (
          <option key={p.id} value={String(p.id)}>{p.name}</option>
        ))}
      </select>{' '}
      <button
        type="button"
        data-testid="bulk-reassign"
        disabled={move.isPending}
        onClick={() => {
          move.reset();
          if (moveTo === '') {
            setNoTarget(true);
            return;
          }
          setNoTarget(false);
          move.mutate({ ids: [...selected], personId: Number(moveTo) });
        }}
      >
        Move selected claims
      </button>
      {result && (
        <>
          {' Moved '}
          <span data-testid="bulk-reassigned">{result.reassigned}</span>
          {', refused '}
          <span data-testid="bulk-reassign-refused">{result.refused}</span>
        </>
      )}
      {(move.isError || noTarget) && (
        <span data-testid="bulk-reassign-error" role="alert">
          The selected claims could not be moved.
        </span>
      )}
    </div>
  );
}

// Re-dates the selected claims together, each in list order exactly as its Re-date button would;
// each that cannot be re-dated is left as it is. Shows how many were re-dated and how many refused;
// the counts are cleared while it runs.
function BulkRedate({ sheetId, selected, onDone }: {
  sheetId: string; selected: ReadonlySet<number>; onDone: () => void;
}) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const [date, setDate] = useState('');
  const redate = useMutation({
    mutationFn: ({ ids, date }: { ids: number[]; date: string }) => bulkRedateClaims(sheetId, ids, date, user),
    onSuccess: async () => {
      onDone();
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
      ]);
    },
  });
  const result: BulkRedateResult | undefined = redate.isSuccess ? redate.data : undefined;
  return (
    <div data-testid="bulk-redate-bar">
      <input
        type="date"
        data-testid="bulk-redate-date"
        aria-label="Re-date selected claims to"
        value={date}
        onChange={(e) => {
          setDate(e.target.value);
          redate.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="bulk-redate"
        disabled={redate.isPending}
        onClick={() => {
          redate.reset();
          redate.mutate({ ids: [...selected], date });
        }}
      >
        Re-date selected claims
      </button>
      {result && (
        <>
          {' Re-dated '}
          <span data-testid="bulk-redated">{result.redated}</span>
          {', refused '}
          <span data-testid="bulk-redate-refused">{result.refused}</span>
        </>
      )}
      {redate.isError && (
        <span data-testid="bulk-redate-error" role="alert">
          The selected claims could not be re-dated.
        </span>
      )}
    </div>
  );
}

// Voids the selected claims together, each in list order exactly as its Void button would (with the
// reason chosen here, while the sheet has void reasons); each that cannot be voided is left as it is.
// Shows how many were voided and how many refused; the counts are cleared while it runs.
function BulkVoid({ sheetId, selected, onDone }: {
  sheetId: string; selected: ReadonlySet<number>; onDone: () => void;
}) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const voidReasons = useVoidReasons(sheetId).data ?? [];
  const [reason, setReason] = useState('');
  const voids = useMutation({
    mutationFn: ({ ids, reason }: { ids: number[]; reason: string }) => bulkVoidClaims(sheetId, ids, reason, user),
    onSuccess: async () => {
      onDone();
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
      ]);
    },
  });
  const result: BulkVoidResult | undefined = voids.isSuccess ? voids.data : undefined;
  return (
    <div data-testid="bulk-void-bar">
      {voidReasons.length > 0 && (
        <>
          <select
            data-testid="bulk-void-reason"
            aria-label="Reason to void the selected claims"
            value={reason}
            onChange={(e) => {
              setReason(e.target.value);
              voids.reset();
            }}
          >
            <option value="">Void reason…</option>
            {voidReasons.map((r) => (
              <option key={r.id} value={r.reason}>{r.reason}</option>
            ))}
          </select>{' '}
        </>
      )}
      <button
        type="button"
        data-testid="bulk-void"
        disabled={voids.isPending}
        onClick={() => {
          voids.reset();
          voids.mutate({ ids: [...selected], reason: voidReasons.length > 0 ? reason : '' });
        }}
      >
        Void selected claims
      </button>
      {result && (
        <>
          {' Voided '}
          <span data-testid="bulk-voided">{result.voided}</span>
          {', refused '}
          <span data-testid="bulk-void-refused">{result.refused}</span>
        </>
      )}
      {voids.isError && (
        <span data-testid="bulk-void-error" role="alert">
          The selected claims could not be voided.
        </span>
      )}
    </div>
  );
}

// Gives the selected people a grade together: each, in list order, gets the grade from the from-date
// (blank: the sheet's today) exactly as the person form would. Shows how many were changed; the
// count is cleared while it runs. A viewer changes nobody (0); a refusal (an archived sheet) shows the error.
function BulkGrade({ sheetId, selected, onDone }: { sheetId: string; selected: ReadonlySet<number>; onDone: () => void }) {
  const sheetGrades = useSheetGrades(sheetId);
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const [grade, setGrade] = useState<string>('A');
  const [from, setFrom] = useState('');
  const apply = useMutation({
    mutationFn: (v: { ids: number[]; grade: string; from: string }) => bulkGradePeople(sheetId, v.ids, v.grade, v.from, user),
    onSuccess: async () => {
      onDone();
      setFrom('');
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
      ]);
    },
  });
  const result: BulkGradeResult | undefined = apply.isSuccess ? apply.data : undefined;
  return (
    <div data-testid="bulk-grade-bar">
      <label>
        Grade{' '}
        <select
          data-testid="bulk-grade"
          value={grade}
          onChange={(e) => {
            setGrade(e.target.value);
            apply.reset();
          }}
        >
          {sheetGrades.map((g) => (
            <option key={g} value={g}>
              {g}
            </option>
          ))}
        </select>
      </label>{' '}
      <label>
        From{' '}
        <input
          type="date"
          data-testid="bulk-grade-from"
          value={from}
          onChange={(e) => {
            setFrom(e.target.value);
            apply.reset();
          }}
        />
      </label>{' '}
      <button
        type="button"
        data-testid="bulk-grade-apply"
        disabled={apply.isPending}
        onClick={() => {
          apply.reset();
          apply.mutate({ ids: [...selected], grade, from });
        }}
      >
        Grade selected people
      </button>
      {result && (
        <>
          {' Changed '}
          <span data-testid="bulk-graded">{result.changed}</span>
        </>
      )}
      {apply.isError && (
        <span data-testid="person-error" role="alert">
          The selected people could not be given the grade.
        </span>
      )}
    </div>
  );
}

// Retires the selected people together from a date (blank: the sheet's today): each, in list order,
// is retired exactly as the row's retire would. Shows how many were retired; the count is cleared
// while it runs. A viewer retires nobody (0); a refusal (an archived sheet) shows the error.
function BulkRetire({ sheetId, selected, onDone }: { sheetId: string; selected: ReadonlySet<number>; onDone: () => void }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const [date, setDate] = useState('');
  const apply = useMutation({
    mutationFn: (v: { ids: number[]; date: string }) => bulkRetirePeople(sheetId, v.ids, v.date, user),
    onSuccess: async () => {
      onDone();
      setDate('');
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
      ]);
    },
  });
  const result: BulkRetireResult | undefined = apply.isSuccess ? apply.data : undefined;
  return (
    <div data-testid="bulk-retire-bar">
      <label>
        Retire from{' '}
        <input
          type="date"
          data-testid="bulk-retire-date"
          value={date}
          onChange={(e) => {
            setDate(e.target.value);
            apply.reset();
          }}
        />
      </label>{' '}
      <button
        type="button"
        data-testid="bulk-retire"
        disabled={apply.isPending}
        onClick={() => {
          apply.reset();
          apply.mutate({ ids: [...selected], date });
        }}
      >
        Retire selected people
      </button>
      {result && (
        <>
          {' Retired '}
          <span data-testid="bulk-retired">{result.retired}</span>
        </>
      )}
      {apply.isError && (
        <span data-testid="person-error" role="alert">
          The selected people could not be retired.
        </span>
      )}
    </div>
  );
}

// Holds the selected people together from a from-date (blank: the sheet's today) to a to-date
// (blank: no end): each, in list order, is held exactly as the row's hold would. Shows how many were
// held; the count is cleared while it runs. A viewer holds nobody (0); a refusal (an archived sheet)
// shows the error.
function BulkHold({ sheetId, selected, onDone }: { sheetId: string; selected: ReadonlySet<number>; onDone: () => void }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const apply = useMutation({
    mutationFn: (v: { ids: number[]; from: string; to: string }) => bulkHoldPeople(sheetId, v.ids, v.from, v.to, user),
    onSuccess: async () => {
      onDone();
      setFrom('');
      setTo('');
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
      ]);
    },
  });
  const result: BulkHoldResult | undefined = apply.isSuccess ? apply.data : undefined;
  return (
    <div data-testid="bulk-hold-bar">
      <label>
        Hold from{' '}
        <input
          type="date"
          data-testid="bulk-hold-from"
          value={from}
          onChange={(e) => {
            setFrom(e.target.value);
            apply.reset();
          }}
        />
      </label>{' '}
      <label>
        to{' '}
        <input
          type="date"
          data-testid="bulk-hold-to"
          value={to}
          onChange={(e) => {
            setTo(e.target.value);
            apply.reset();
          }}
        />
      </label>{' '}
      <button
        type="button"
        data-testid="bulk-hold"
        disabled={apply.isPending}
        onClick={() => {
          apply.reset();
          apply.mutate({ ids: [...selected], from, to });
        }}
      >
        Hold selected people
      </button>
      {result && (
        <>
          {' Held '}
          <span data-testid="bulk-held">{result.held}</span>
        </>
      )}
      {apply.isError && (
        <span data-testid="person-error" role="alert">
          The selected people could not be held.
        </span>
      )}
    </div>
  );
}

const EMPTY_QUICK: QuickAddInput = { name: '', amount: '' };

// The quick-add bar: a name and an amount make a DRAFT claim dated the sheet's today for that person,
// who is added with the sheet’s default grade (A when blank) when the name is not on the sheet. The server refuses it as one change
// (a blank name, a bad amount, a closed period, ...), showing the bar's error.
function QuickAdd({ sheetId, onAdded }: { sheetId: string; onAdded: (personId: number) => void }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const [form, setForm] = useState<QuickAddInput>(EMPTY_QUICK);
  const add = useMutation({
    mutationFn: (q: QuickAddInput) => quickAddClaim(sheetId, q, user),
    onSuccess: async (claim) => {
      setForm(EMPTY_QUICK);
      onAdded(claim.personId);
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
      ]);
    },
  });
  const submitOnce = useSubmitOnce();
  const change = (patch: Partial<QuickAddInput>) => {
    setForm((f) => ({ ...f, ...patch }));
    add.reset();
  };
  return (
    <form
      data-testid="quick-add"
      onSubmit={(e) => {
        e.preventDefault();
        submitOnce(() => {
          add.reset();
          return add.mutateAsync(form);
        });
      }}
    >
      <label>
        Quick add: name{' '}
        <input data-testid="quick-name" value={form.name} onChange={(e) => change({ name: e.target.value })} />
      </label>{' '}
      <label>
        Amount{' '}
        <input data-testid="quick-amount" value={form.amount} onChange={(e) => change({ amount: e.target.value })} />
      </label>{' '}
      <button type="submit" data-testid="quick-submit" disabled={add.isPending}>
        Add claim
      </button>
      {add.isError && (
        <span data-testid="quick-error" role="alert">
          {add.error instanceof HttpError && add.error.status === 409
            ? 'The claim could not be added (its due-by is in a closed period, or its date is after the person’s retirement, or the name was taken meanwhile).'
            : 'Quick add needs a name and an amount of 0.00 or more with up to two decimals.'}
        </span>
      )}
    </form>
  );
}

// The paste box: lines of name,amount,date,note (the note may hold commas or be absent; a blank date
// takes the sheet's today) each add a claim, in order, for the named person on the sheet, and open it
// as its open button would; a line matching a DRAFT of the person (same date and note) updates and
// opens that DRAFT instead. The server checks every line with the claim form's rules first: one bad
// line (or one refused open) refuses the whole paste, showing the box's error. Shows how many lines
// went through; the count is cleared while it runs.
function PasteClaims({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const [text, setText] = useState('');
  const paste = useMutation({
    mutationFn: (t: string) => pasteClaims(sheetId, t, user),
    // Not awaited: the count shows as soon as the paste is done, before the new rows load.
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
      void queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
  const submitOnce = useSubmitOnce();
  const result: PasteResult | undefined = paste.isSuccess ? paste.data : undefined;
  return (
    <form
      data-testid="paste-box"
      onSubmit={(e) => {
        e.preventDefault();
        submitOnce(() => {
          paste.reset();
          return paste.mutateAsync(text);
        });
      }}
    >
      <label>
        Paste claims (name,amount,date,note per line; end the note with " #ref" for a reference){' '}
        <textarea
          data-testid="paste-claims"
          rows={3}
          value={text}
          onChange={(e) => {
            setText(e.target.value);
            paste.reset();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="paste-submit" disabled={paste.isPending}>
        Add pasted claims
      </button>
      {result && (
        <>
          {' Went through: '}
          <span data-testid="paste-added">{result.added}</span>
        </>
      )}
      {paste.isError && (
        <span data-testid="paste-error" role="alert">
          Nothing was added: every line needs a name on the sheet and an amount of 0.00 or more with up to two
          decimals, its due-by may not be in a closed period, its date may not be after the person’s retirement, a line
          matching a claim of the person must match a draft, and every claim must be one you may open.
        </span>
      )}
    </form>
  );
}

// The import box: lines of name,grade,terms,contact (terms and contact may be absent or blank) each
// add a person, in order, as the person form would — or, when the name matches a person on the sheet
// (by name or alias), update that person as the form would. The server checks every line with the form's
// rules first (a name or contact repeated within the import is refused too): one bad line refuses
// the whole import, showing the box's error. Shows how many were added and updated; cleared while it runs.
function ImportPeople({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const [text, setText] = useState('');
  const run = useMutation({
    mutationFn: (t: string) => importPeople(sheetId, t, user),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
      void queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
  const submitOnce = useSubmitOnce();
  const result: ImportResult | undefined = run.isSuccess ? run.data : undefined;
  return (
    <form
      data-testid="import-box"
      onSubmit={(e) => {
        e.preventDefault();
        submitOnce(() => {
          run.reset();
          return run.mutateAsync(text);
        });
      }}
    >
      <label>
        Import people (name,grade,terms,contact per line){' '}
        <textarea
          data-testid="import-people"
          rows={3}
          value={text}
          onChange={(e) => {
            setText(e.target.value);
            run.reset();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="import-submit" disabled={run.isPending}>
        Import people
      </button>
      {result && (
        <>
          {' Added '}
          <span data-testid="import-added">{result.added}</span>
          {', updated '}
          <span data-testid="import-updated">{result.updated}</span>
        </>
      )}
      {run.isError && (
        <span data-testid="import-error" role="alert">
          Nothing was imported: every line needs a name not repeated in the import, a grade
          of A, B or C, terms (if any) of a whole number of days, and a contact (if any) not already in use.
        </span>
      )}
    </form>
  );
}

// Moves a person up or down the list: swaps them with the one above or below. The top person
// cannot move up nor the bottom one down, which shows the row's error.
function PersonMove({ sheetId, person: p, lastAction, onAction }: { sheetId: string; person: Person } & RowAction) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const move = useMutation({
    mutationFn: (direction: 'up' | 'down') => movePerson(sheetId, p.id, direction, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
  });
  const press = (direction: 'up' | 'down') => {
    onAction('move');
    move.reset();
    move.mutate(direction);
  };
  return (
    <>
      <button type="button" data-testid="person-move-up" aria-label={`Move ${p.name} up`}
        disabled={move.isPending} onClick={() => press('up')}>
        ↑
      </button>{' '}
      <button type="button" data-testid="person-move-down" aria-label={`Move ${p.name} down`}
        disabled={move.isPending} onClick={() => press('down')}>
        ↓
      </button>
      {move.isError && lastAction === 'move' && (
        <span data-testid="person-error" role="alert">
          The person cannot move that way (the top person cannot move up, nor the bottom one down).
        </span>
      )}
    </>
  );
}

// Starts or stops the signed-in user watching a person: a watcher is notified when one of the
// person's claims is settled, approved or re-settled.
function PersonWatch({ sheetId, person: p, lastAction, onAction }: { sheetId: string; person: Person } & RowAction) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const watch = useMutation({
    mutationFn: (on: boolean) => watchPerson(sheetId, p.id, on, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
  });
  return (
    <>
      <span data-testid="person-watched">{p.watched ? 'yes' : 'no'}</span>{' '}
      <button
        type="button"
        data-testid="person-watch"
        disabled={watch.isPending}
        onClick={() => {
          onAction('watch');
          watch.reset();
          watch.mutate(!p.watched);
        }}
      >
        {p.watched ? 'Unwatch' : 'Watch'}
      </button>
      {watch.isError && lastAction === 'watch' && (
        <span data-testid="person-error" role="alert">
          The watch could not be changed.
        </span>
      )}
    </>
  );
}

// The user who may approve or reject the person's PENDING claims as a steward may (the opener and
// the last editor of a claim still may not approve it). Blank names none.
function PersonApprover({ sheetId, person: p, lastAction, onAction }: { sheetId: string; person: Person } & RowAction) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const [name, setName] = useState('');
  const save = useMutation({
    mutationFn: (n: string) => setPersonApprover(sheetId, p.id, n, user),
    onSuccess: async () => {
      setName('');
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
  });
  return (
    <>
      <span data-testid="person-approver">{p.approver ?? ''}</span>{' '}
      <input
        data-testid="person-approver-input"
        placeholder="user"
        value={name}
        onChange={(e) => {
          setName(e.target.value);
          save.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-approver-save"
        disabled={save.isPending}
        onClick={() => {
          onAction('approver');
          save.reset();
          save.mutate(name);
        }}
      >
        Set approver
      </button>
      {save.isError && lastAction === 'approver' && (
        <span data-testid="person-error" role="alert">
          The approver could not be set.
        </span>
      )}
    </>
  );
}

// A steward flags a person with a reason until a date (blank: the sheet's today). While the sheet's
// today is on or before that date the row shows the reason and only a steward may open the person's
// claims; after it the flag shows nothing and has no effect. Anyone else, or a blank reason, is refused.
function PersonFlag({ sheetId, person: p, today, lastAction, onAction }: { sheetId: string; person: Person; today: string } & RowAction) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const [reason, setReason] = useState('');
  const [until, setUntil] = useState('');
  const flag = useMutation({
    mutationFn: ({ r, u }: { r: string; u: string }) => flagPerson(sheetId, p.id, r, u, user),
    onSuccess: async () => {
      setReason('');
      setUntil('');
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
  });
  return (
    <>
      <span data-testid="person-flag-shown">{flagShown(p, today)}</span>{' '}
      <input
        data-testid="person-flag-reason"
        placeholder="reason"
        value={reason}
        onChange={(e) => {
          setReason(e.target.value);
          flag.reset();
        }}
      />{' '}
      <input
        data-testid="person-flag-until"
        placeholder="yyyy-mm-dd"
        value={until}
        onChange={(e) => {
          setUntil(e.target.value);
          flag.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-flag"
        disabled={flag.isPending}
        onClick={() => {
          onAction('flag');
          flag.reset();
          flag.mutate({ r: reason, u: until });
        }}
      >
        Flag
      </button>
      {flag.isError && lastAction === 'flag' && (
        <span data-testid="person-error" role="alert">
          The person could not be flagged.
        </span>
      )}
    </>
  );
}

// Retires a person from a date (blank: the sheet's today). Claims dated after it are then refused;
// a retired person leaves the list unless "show retired" is on; from the day the sheet's today
// reaches their retirement date, their OPEN and PENDING claims not bound by a statement leave the totals.
function PersonRetire({ sheetId, person: p, lastAction, onAction }: { sheetId: string; person: Person } & RowAction) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const [date, setDate] = useState('');
  const retire = useMutation({
    mutationFn: (d: string) => retirePerson(sheetId, p.id, d, user),
    onSuccess: async () => {
      setDate('');
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
  });
  return (
    <>
      <input
        data-testid="person-retire-date"
        placeholder="yyyy-mm-dd"
        value={date}
        onChange={(e) => {
          setDate(e.target.value);
          retire.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-retire"
        disabled={retire.isPending}
        onClick={() => {
          onAction('retire');
          retire.reset();
          retire.mutate(date.trim());
        }}
      >
        Retire
      </button>
      {retire.isError && lastAction === 'retire' && (
        <span data-testid="person-error" role="alert">
          The person could not be retired.
        </span>
      )}
    </>
  );
}

// The grade select on the person's row: saving records the chosen grade from the sheet's today, as
// the person form would. A refusal (a viewer, an archived sheet, a stale row) shows the row's error.
function PersonInlineGrade({ sheetId, person: p, shown, lastAction, onAction }:
  { sheetId: string; person: Person; shown: string } & RowAction) {
  const sheetGrades = useSheetGrades(sheetId);
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const [grade, setGrade] = useState<string | undefined>(undefined);
  const chosen = grade ?? shown;
  const save = useMutation({
    mutationFn: (g: string) => gradePerson(sheetId, p.id, g, p.version, user),
    onSuccess: async () => {
      setGrade(undefined);
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
    },
  });
  return (
    <>
      <select
        data-testid="person-inline-grade"
        aria-label={`Grade for ${p.name}`}
        value={chosen}
        onChange={(e) => {
          setGrade(e.target.value);
          save.reset();
        }}
      >
        {sheetGrades.map((g) => (
          <option key={g} value={g}>{g}</option>
        ))}
      </select>{' '}
      <button
        type="button"
        data-testid="person-inline-grade-save"
        disabled={save.isPending}
        onClick={() => {
          onAction('inline-grade');
          save.reset();
          save.mutate(chosen);
        }}
      >
        Save grade
      </button>
      {save.isError && lastAction === 'inline-grade' && (
        <span data-testid="person-error" role="alert">
          The grade could not be saved.
        </span>
      )}
    </>
  );
}

// Unretires a retired person on the sheet's today: they are no longer retired, and their retirement
// is kept on the row as a past one. Anyone not retired is refused, which shows the row's error.
function PersonUnretire({ sheetId, person: p, lastAction, onAction }: { sheetId: string; person: Person } & RowAction) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const unretire = useMutation({
    mutationFn: () => unretirePerson(sheetId, p.id, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
  });
  return (
    <>
      <button
        type="button"
        data-testid="person-unretire"
        disabled={unretire.isPending}
        onClick={() => {
          onAction('unretire');
          unretire.reset();
          unretire.mutate();
        }}
      >
        Unretire
      </button>
      {unretire.isError && lastAction === 'unretire' && (
        <span data-testid="person-error" role="alert">
          The person could not be unretired.
        </span>
      )}
    </>
  );
}

// Gives a person another name they go by. The server refuses a blank alias, or one equal (as names
// are compared) to any name or alias on the sheet, which shows the row's error.
function PersonAliasAdd({ sheetId, person: p, lastAction, onAction }: { sheetId: string; person: Person } & RowAction) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const [alias, setAlias] = useState('');
  const add = useMutation({
    mutationFn: (a: string) => addAlias(sheetId, p.id, a, user),
    onSuccess: async () => {
      setAlias('');
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
  });
  return (
    <>
      <input
        data-testid="person-alias-input"
        placeholder="alias"
        value={alias}
        onChange={(e) => {
          setAlias(e.target.value);
          add.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-alias-add"
        disabled={add.isPending}
        onClick={() => {
          onAction('alias');
          add.reset();
          add.mutate(alias);
        }}
      >
        Add alias
      </button>
      {add.isError && lastAction === 'alias' && (
        <span data-testid="person-error" role="alert">
          {add.error instanceof HttpError && add.error.status === 409
            ? 'That alias is already a name or alias on this sheet.'
            : 'The alias could not be added.'}
        </span>
      )}
    </>
  );
}

// Merges a person into another chosen by name (a steward only): the other takes their claims, name,
// aliases, patrons and pool memberships, and the merged person leaves the list. The server refuses
// anyone else, the same person, or either of them retired, which shows the row's error.
function PersonMerge({ sheetId, person: p, people, lastAction, onAction }:
  { sheetId: string; person: Person; people: Person[] } & RowAction) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const [intoId, setIntoId] = useState('');
  const merge = useMutation({
    mutationFn: (id: number) => mergePerson(sheetId, p.id, id, user),
    onSuccess: async () => {
      setIntoId('');
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
    },
  });
  return (
    <>
      <select
        data-testid="person-merge-into"
        value={intoId}
        onChange={(e) => {
          setIntoId(e.target.value);
          merge.reset();
        }}
      >
        <option value="">Merge into…</option>
        {people.map((q) => (
          <option key={q.id} value={String(q.id)}>
            {q.name}
          </option>
        ))}
      </select>{' '}
      <button
        type="button"
        data-testid="person-merge"
        disabled={merge.isPending || intoId === ''}
        onClick={() => {
          onAction('merge');
          merge.reset();
          merge.mutate(Number(intoId));
        }}
      >
        Merge
      </button>
      {merge.isError && lastAction === 'merge' && (
        <span data-testid="person-error" role="alert">
          {merge.error instanceof HttpError && merge.error.status === 409
            ? 'The person cannot be merged (only a steward may, not into themselves, and neither may be retired).'
            : 'The person could not be merged.'}
        </span>
      )}
    </>
  );
}

// Undoes the last merge into the person (only the steward who made it, on the same sheet-today): the
// merged person comes back at the end of the list with the claims and aliases that came from them. The
// server refuses anyone else, a later day, or a person with no merge to undo, which shows the row's error.
function PersonMergeUndo({ sheetId, person: p, lastAction, onAction }: { sheetId: string; person: Person } & RowAction) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const undo = useMutation({
    mutationFn: () => undoMergePerson(sheetId, p.id, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
    },
  });
  return (
    <>
      <button
        type="button"
        data-testid="person-merge-undo"
        disabled={undo.isPending}
        onClick={() => {
          onAction('merge-undo');
          undo.reset();
          undo.mutate();
        }}
      >
        Undo merge
      </button>
      {undo.isError && lastAction === 'merge-undo' && (
        <span data-testid="person-error" role="alert">
          {undo.error instanceof HttpError && undo.error.status === 409
            ? 'The merge cannot be undone (only by the steward who made it, only on the day it was made, and only for a person a merge went into).'
            : 'The merge could not be undone.'}
        </span>
      )}
    </>
  );
}

// Transfers a person to another sheet by its id (a steward only): they leave this list with their
// grades, terms, contact, aliases and claims. The server refuses anyone else, a retired person, this
// sheet's own id, or a name, alias or contact already on the other sheet, which shows the row's error.
function PersonTransfer({ sheetId, person: p, lastAction, onAction }: { sheetId: string; person: Person } & RowAction) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const [toSheet, setToSheet] = useState('');
  const transfer = useMutation({
    mutationFn: (to: string) => transferPerson(sheetId, p.id, to, user),
    onSuccess: async () => {
      setToSheet('');
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
    },
  });
  return (
    <>
      <input
        data-testid="person-transfer-to"
        placeholder="Sheet id"
        value={toSheet}
        onChange={(e) => {
          setToSheet(e.target.value);
          transfer.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-transfer"
        disabled={transfer.isPending}
        onClick={() => {
          onAction('transfer');
          transfer.reset();
          transfer.mutate(toSheet.trim());
        }}
      >
        Transfer
      </button>
      {transfer.isError && lastAction === 'transfer' && (
        <span data-testid="person-error" role="alert">
          {transfer.error instanceof HttpError && transfer.error.status === 409
            ? 'The person cannot be transferred (only a steward may, not a retired person, not to this sheet, and not where their name, alias or contact is already used).'
            : 'The person could not be transferred.'}
        </span>
      )}
    </>
  );
}

// Undoes the person's transfer to this sheet (a steward only, on the sheet-today they arrived): they
// go back to the sheet they came from. The server refuses anyone else, a later day, or a person who
// did not arrive by transfer, which shows the row's error.
function PersonTransferUndo({ sheetId, person: p, lastAction, onAction }: { sheetId: string; person: Person } & RowAction) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const undo = useMutation({
    mutationFn: () => undoTransferPerson(sheetId, p.id, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
    },
  });
  return (
    <>
      <button
        type="button"
        data-testid="person-transfer-undo"
        disabled={undo.isPending}
        onClick={() => {
          onAction('transfer-undo');
          undo.reset();
          undo.mutate();
        }}
      >
        Undo transfer
      </button>
      {undo.isError && lastAction === 'transfer-undo' && (
        <span data-testid="person-error" role="alert">
          {undo.error instanceof HttpError && undo.error.status === 409
            ? 'The transfer cannot be undone (only a steward may, only on the day the person arrived, and only for a person who arrived by transfer).'
            : 'The transfer could not be undone.'}
        </span>
      )}
    </>
  );
}

// Names another person on the sheet as this person's patron, one at a time. The server refuses the
// person themselves or a patron already named (409), which shows the row's patron error.
function PersonPatronAdd({ sheetId, person: p, people }: { sheetId: string; person: Person; people: Person[] }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const [patronId, setPatronId] = useState('');
  const add = useMutation({
    mutationFn: (id: number) => addPatron(sheetId, p.id, id, user),
    onSuccess: async () => {
      setPatronId('');
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
  });
  return (
    <>
      <select
        data-testid="person-patron-select"
        value={patronId}
        onChange={(e) => {
          setPatronId(e.target.value);
          add.reset();
        }}
      >
        <option value="">Choose a patron</option>
        {people.map((q) => (
          <option key={q.id} value={String(q.id)}>
            {q.name}
          </option>
        ))}
      </select>{' '}
      <button
        type="button"
        data-testid="person-patron-add"
        disabled={add.isPending || patronId === ''}
        onClick={() => {
          add.reset();
          add.mutate(Number(patronId));
        }}
      >
        Add patron
      </button>
      {add.isError && (
        <span data-testid="person-patron-error" role="alert">
          {add.error instanceof HttpError && add.error.status === 409
            ? 'That person cannot be added as a patron (it is this person, or already a patron).'
            : 'The patron could not be added.'}
        </span>
      )}
    </>
  );
}

// Puts a person on hold from a date (blank: the sheet's today) to a date (blank: no end), and lists
// their holds. While a hold covers a claim's date, their OPEN claims not bound by a statement count
// in no live total; a hold ends on its to-date, so there is no release.
function PersonHold({ sheetId, person: p, lastAction, onAction }: { sheetId: string; person: Person } & RowAction) {
  const shows = useShowsColumn();
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const hold = useMutation({
    mutationFn: (d: { from: string; to: string }) => addHold(sheetId, p.id, d.from, d.to, user),
    onSuccess: async () => {
      setFrom('');
      setTo('');
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
  });
  return (
    <>
      {shows('hold') && <span data-testid="person-hold">{p.held ? 'yes' : 'no'}</span>}
      <ul>
        {p.holds.map((h, i) => (
          <li key={i} data-testid="person-hold-line">
            {h.from} – {h.to ?? 'open'}
          </li>
        ))}
      </ul>
      <input
        data-testid="person-hold-from"
        placeholder="from yyyy-mm-dd (blank: today)"
        value={from}
        onChange={(e) => {
          setFrom(e.target.value);
          hold.reset();
        }}
      />{' '}
      <input
        data-testid="person-hold-to"
        placeholder="to yyyy-mm-dd (blank: no end)"
        value={to}
        onChange={(e) => {
          setTo(e.target.value);
          hold.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-hold-toggle"
        disabled={hold.isPending}
        onClick={() => {
          onAction('hold');
          hold.reset();
          hold.mutate({ from: from.trim(), to: to.trim() });
        }}
      >
        Hold
      </button>
      {hold.isError && lastAction === 'hold' && (
        <span data-testid="person-error" role="alert">
          The hold could not be added.
        </span>
      )}
    </>
  );
}

// A person's statements: how many were taken, the last one's due-total and date, and the button that
// takes the next one (recording their due-total and binding their counting claims to their figures),
// and the button that cancels the last one (a steward only: the claims it bound are live again).
function PersonStatement({ sheetId, person: p, onExport, lastAction, onAction }: { sheetId: string; person: Person; onExport: () => void } & RowAction) {
  const shows = useShowsColumn();
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  // The date the next statement is taken as of (blank: now).
  const [asOf, setAsOf] = useState('');
  const statement = useMutation({
    mutationFn: (d: string) => takeStatement(sheetId, p.id, user, d),
    // The statement changes the person and their claims: re-read both.
    // The as-of date belongs to the one submission: it never carries into the next statement,
    // whether this one went through or was refused.
    onSettled: () => setAsOf(''),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
      ]);
    },
  });
  const cancel = useMutation({
    mutationFn: () => cancelStatement(sheetId, p.id, user),
    // Cancelling changes the person and their claims: re-read both.
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
      ]);
    },
  });
  return (
    <>
      {shows('statement-count') && <>Taken <span data-testid="person-statement-count">{p.statementCount}</span>{' '}</>}
      {shows('stated-total') && (
        <>
          {'last '}
          <span data-testid="person-stated-total">
            <Fig v={p.statementCount === 0 ? '' : (p.statedTotal ?? 'n/a')} />
          </span>{' '}
        </>
      )}
      {shows('statement-date') && <>on <span data-testid="person-statement-date">{p.statementDate ?? ''}</span>{' '}</>}
      <input
        data-testid="person-statement-asof"
        placeholder="as of yyyy-mm-dd (blank: now)"
        value={asOf}
        onChange={(e) => {
          setAsOf(e.target.value);
          statement.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-statement"
        disabled={statement.isPending}
        onClick={() => {
          onAction('statement');
          statement.reset();
          statement.mutate(asOf.trim());
        }}
      >
        Statement
      </button>
      <button
        type="button"
        data-testid="person-unstate"
        disabled={cancel.isPending}
        onClick={() => {
          onAction('unstate');
          cancel.reset();
          cancel.mutate();
        }}
      >
        Cancel statement
      </button>
      <button
        type="button"
        data-testid="person-export-statement"
        onClick={() => {
          onAction('export-statement');
          onExport();
        }}
      >
        Export statement
      </button>
      {statement.isError && lastAction === 'statement' && (
        <span data-testid="person-error" role="alert">
          The statement could not be taken.
        </span>
      )}
      {cancel.isError && lastAction === 'unstate' && (
        <span data-testid="person-error" role="alert">
          The statement could not be cancelled.
        </span>
      )}
    </>
  );
}

export const contribution = HomeMain.fill({ order: 10, Component: People });
