import { HomePage } from '../../slots/defs/homePage';
import { useGrades } from '../people/people';
import { useSheetToday } from '../sheet/today';
import { useFigures } from '../locale/locale';
import { NA, rateOn, useRates } from './rates';

const MONTHS = ['01', '02', '03', '04', '05', '06', '07', '08', '09', '10', '11', '12'];

// The rate calendar: for each grade and each month of the calendar year of the sheet's today, the
// rate in force on the first day of that month (n/a when none), resolved as the rates table does.
function RateCalendar({ sheet }: { sheet: string }) {
  const grades = useGrades(sheet);
  const fig = useFigures();
  const rates = useRates(sheet);
  const today = useSheetToday(sheet);
  if (today === undefined || rates.data === undefined) return null;
  const year = today.slice(0, 4);

  return (
    <section data-testid="rate-calendar">
      <h2>Rate calendar {year}</h2>
      <table>
        <thead>
          <tr>
            <th>Grade</th>
            {MONTHS.map((m) => (
              <th key={m}>{`${year}-${m}`}</th>
            ))}
          </tr>
        </thead>
        <tbody>
          {grades.map((g) => (
            <tr key={g}>
              <td>{g}</td>
              {MONTHS.map((m) => (
                <td key={m} data-testid={`rate-month-${g}-${year}-${m}`}>
                  {fig(rateOn(rates.data, g, `${year}-${m}-01`) ?? NA)}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = HomePage.fill({ order: 5.05, Component: RateCalendar });
