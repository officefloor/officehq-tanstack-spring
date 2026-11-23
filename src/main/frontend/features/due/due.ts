import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { sheetKey } from '../session/session';

/** Due by claim id, due-total by person id ("n/a" where the grade has no rate), the sheet's due-total, due-total by period. */
export type Dues = {
  claims: Record<string, string>;
  people: Record<string, string>;
  total: string;
  /** Due-total by period name. */
  periods: Record<string, string>;
  /** Each claim's due-by (fixed when the claim was created: the terms in force on the sheet's today then, counted in business days after its date) and whether it is overdue, by claim id. */
  claimOverdue: Record<string, { dueBy: string; overdue: boolean }>;
  /** Overdue count and overdue-total by person id: their counted OPEN and PENDING claims past due-by. */
  peopleOverdue: Record<string, Overdue>;
  /** The sheet's overdue count and overdue-total. */
  overdue: Overdue;
  /** Each person's excess over the sheet's cap (0.00 when within it or uncapped), by person id. */
  excess: Record<string, string>;
  /** Each person's due-total by period name, by person id (closed periods: the figure fixed at closing). */
  peoplePeriods: Record<string, Record<string, string>>;
  /** Whether each person is active, by person id: an OPEN or PENDING claim that counts, dated within the 30 days up to and including the sheet's today. */
  active: Record<string, boolean>;
  /** Each person's recent settled figure, by person id: their SETTLED claims' frozen dues dated within the 90 days up to and including the sheet's today. */
  settledRecent: Record<string, string>;
  /** Each person's counted OPEN and PENDING claims' dues by age on the sheet's today (0-30 days, also future-dated; 31-60; 61+), by person id. */
  aged: Record<string, Aged>;
  /** Each person's settled-total (their counted SETTLED claims' frozen dues), by person id. */
  settled: Record<string, string>;
  /** Each person's open-total (their counted OPEN and PENDING claims' dues), by person id. */
  open: Record<string, string>;
  /** The sheet's settled-total: everyone's added up, trimmed (highest and lowest left out with three or more). */
  settledTotal: string;
  /** The sheet's open-total: everyone's added up, trimmed (highest and lowest left out with three or more). */
  openTotal: string;
  /** The due-total of every tag ever used on the sheet, by tag: the dues of the counted claims carrying it. */
  tags: Record<string, string>;
  /** The due-total of every calendar month (yyyy-mm) any claim is dated in, by month: the dues of the counted claims dated in it. */
  months: Record<string, string>;
  /** The classic due-total by period name: claims counted by their status now (closed periods: the figure fixed at closing). */
  classicPeriods: Record<string, string>;
  /** The sheet's classic due-total: everyone's due-total added up (not trimmed). */
  classicTotal: string;
  /** Each person's carried figure by period name, by person id: dues of claims from earlier-ending periods still OPEN or PENDING at this period's end. */
  peopleCarried: Record<string, Record<string, string>>;
  /** The sheet's OPEN and PENDING dues by age: the people's aged buckets added up (not trimmed). */
  agedTotal: Aged;
  /** Each person's score, by person id: settled-total (leaving out corrections) / 100 minus 5 per counted overdue claim, rounded half to even to a whole number. */
  score: Record<string, string>;
  /** How many claims belong to each period (their due-by falls in it), VOID and DELETED left out, by period name. */
  periodClaims: Record<string, number>;
};

/** Counted OPEN and PENDING claims' dues by age: 0-30, 31-60 and 61+ days. */
export type Aged = { upTo30: string; upTo60: string; over60: string };

/** How many counted claims are overdue and the sum of their dues. */
export type Overdue = { count: number; total: string };

/**
 * Query key for what is due; under sheetKey, so a re-load re-reads it. It depends on claims,
 * people's grades and rates, so every change to those invalidates it.
 */
export const dueKey = (sheet: string) => [...sheetKey(sheet), 'due'] as const;

/** What is due, as the server works it out. */
export function useDues(sheet: string) {
  return useQuery({
    queryKey: dueKey(sheet),
    queryFn: () => getJson<Dues>(`/api/sheets/${encodeURIComponent(sheet)}/due`),
  });
}
