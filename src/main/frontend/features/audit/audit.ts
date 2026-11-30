import { useMutation } from '@tanstack/react-query';
import { getJson } from '../../api/http';

const auditPath = (sheet: string, name: string) =>
  `/api/sheets/${encodeURIComponent(sheet)}/audit` + (name.trim() === '' ? '' : `?name=${encodeURIComponent(name)}`);

/**
 * Read the sheet's audit lines from the audit file, newest first, exactly as the file holds them:
 * all of them for a blank name, else only those carrying name=<name> or person=<name> (names
 * compared trimmed and case-blind), followed by the matching lines of the sheet's descendants (sheets
 * by id) and then of the sheet the person came from. Run on demand, so every press re-reads the file.
 */
export function useAuditView(sheet: string) {
  return useMutation({
    mutationFn: (name: string) => getJson<string[]>(auditPath(sheet, name)),
  });
}
