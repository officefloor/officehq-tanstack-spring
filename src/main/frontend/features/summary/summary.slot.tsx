import { HomeMain } from '../../slots/defs/homeMain';
import { GRADES, gradeOn, usePeople } from '../people/people';
import { useClaims } from '../claims/claims';
import { sumKnown, useRateByGrade, useRates } from '../rates/rates';
import { personDueTotal } from '../rates/rates.slot';
import { periodDueTotal } from '../periods/periods.slot';
import { usePeriods } from '../periods/periods';
import { useSheetFloor, useSheetLate, useSheetToday } from '../sheet/sheet';

// The sheet's summary, computed from the very figures the lists show so every figure agrees with
// them: per grade, the people on it today (retired people excluded) and their due-totals added up
// (an n/a adds nothing); per period, its due-total as the periods list shows it; per status, how many
// of the sheet's claims have it.

export const STATUSES = ['DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID'] as const;

function Summary() {
  const people = usePeople();
  const claims = useClaims();
  const rates = useRates();
  const periods = usePeriods();
  const byGrade = useRateByGrade();
  const today = useSheetToday();
  const floor = useSheetFloor();
  const late = useSheetLate();
  const ready =
    people.isSuccess && claims.isSuccess && rates.isSuccess && periods.isSuccess && today !== '' && floor !== '' && late !== undefined;
  if (!ready) return <section data-testid="summary" />;

  const active = people.data.filter((p) => !p.retired);
  return (
    <section data-testid="summary">
      <h2>Summary</h2>
      <table data-testid="summary-grades">
        <thead>
          <tr>
            <th>Grade</th>
            <th>People</th>
            <th>Due</th>
          </tr>
        </thead>
        <tbody>
          {GRADES.map((g) => {
            const onGrade = active.filter((p) => gradeOn(p, late.today) === g);
            const due = sumKnown(onGrade.map((p) => personDueTotal(p, claims.data, rates.data, byGrade, floor, late)));
            return (
              <tr key={g} data-testid={`summary-grade-${g}`}>
                <td>{g}</td>
                <td data-testid={`summary-grade-${g}-count`}>{onGrade.length}</td>
                <td data-testid={`summary-grade-${g}-due-total`}>{due}</td>
              </tr>
            );
          })}
        </tbody>
      </table>
      <table data-testid="summary-periods">
        <thead>
          <tr>
            <th>Period</th>
            <th>Due</th>
          </tr>
        </thead>
        <tbody>
          {periods.data.map((p) => (
            <tr key={p.id} data-testid={`summary-period-${p.name}`}>
              <td>{p.name}</td>
              <td data-testid={`summary-period-${p.name}-due-total`}>
                {p.closed && p.closedTotal !== null
                  ? p.closedTotal
                  : periodDueTotal(p, people.data, claims.data, rates.data, byGrade, floor, late)}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <table data-testid="summary-statuses">
        <thead>
          <tr>
            <th>Status</th>
            <th>Claims</th>
          </tr>
        </thead>
        <tbody>
          {STATUSES.map((s) => (
            <tr key={s} data-testid={`summary-status-${s}`}>
              <td>{s}</td>
              <td data-testid={`summary-status-${s}-count`}>{claims.data.filter((c) => c.status === s).length}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 30, Component: Summary });
