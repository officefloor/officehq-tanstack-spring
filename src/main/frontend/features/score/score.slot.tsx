import { Col } from '../people/columns';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import type { Person } from '../people/people';
import { isCorrection, useClaims } from '../claims/claims';
import { useRateByGrade, useRates } from '../rates/rates';
import { useSheetFloor, useSheetInfo, useSheetLate, useSheetTerms, useSheetToday } from '../sheet/sheet';
import { personOverdue } from '../overdue/overdue';
import { personSplit } from '../settledOpen/settledOpen.slot';
import { bandOf, scoreOf } from './score';

// Score: each person's settled figures (the due of their SETTLED claims that count and correct nothing) divided by 100,
// less 5 for every overdue claim of theirs that counts, rounded half to even to a whole number.

function ScoreHead() {
  return (
    <Col k="score">
      <th>Score</th>
      <th>Band</th>
    </Col>
  );
}

function ScoreCell({ person }: { person: Person }) {
  const claims = useClaims();
  const rates = useRates();
  const byGrade = useRateByGrade();
  const today = useSheetToday();
  const floor = useSheetFloor();
  const terms = useSheetTerms();
  const late = useSheetLate();
  const info = useSheetInfo();
  let score = '';
  if (claims.isSuccess && rates.isSuccess && today && floor && terms !== undefined && late) {
    const { settled } = personSplit(person, claims.data, rates.data, byGrade, floor, late, (c) => !isCorrection(c));
    const { count } = personOverdue(person, claims.data, rates.data, floor, terms, today, late);
    score = scoreOf(settled, count);
  }
  const band = score === '' ? '' : bandOf(score, info.data?.scoreMid, info.data?.scoreHigh);
  return (
    <Col k="score">
      <td data-testid="person-score">{score}</td>
      <td data-testid="person-band">{band}</td>
    </Col>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 25.5, Component: ScoreHead }),
  PersonColumns.fill({ order: 25.5, Component: ScoreCell }),
];
