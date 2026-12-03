import { useMutation } from '@tanstack/react-query';
import { getJson } from '../../api/http';

const auditPath = (sheetId: string, name: string) =>
  `/api/sheets/${encodeURIComponent(sheetId)}/audit?name=${encodeURIComponent(name)}`;

/**
 * Read the sheet's audit lines as the file holds them now, newest first; with a name, only the
 * lines about that person, then those on the sheet's descendants (by sheet id). Run on demand (the show button), so each press re-reads the file.
 */
export function useAuditView(sheetId: string) {
  return useMutation({ mutationFn: (name: string) => getJson<string[]>(auditPath(sheetId, name)) });
}
