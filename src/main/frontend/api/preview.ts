import { useSyncExternalStore } from 'react';

// The preview date this screen shows the sheet's figures as of ('' when none): yyyy-MM-dd. It
// belongs to this screen alone — it is never stored on the server — so every read this screen
// makes carries it (api/http.ts sends it as the X-Preview header): the read is answered over the
// sheet's current records with the date standing in for the sheet's today. A change never carries
// it: every change uses the sheet's real today.
let preview = '';
const listeners = new Set<() => void>();

export function getPreview(): string {
  return preview;
}

export function setPreviewDate(date: string): void {
  if (date === preview) return;
  preview = date;
  listeners.forEach((l) => l());
}

function subscribe(listener: () => void): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

/** The preview date this screen shows ('' when none), re-rendering when it changes. */
export function usePreview(): string {
  return useSyncExternalStore(subscribe, getPreview);
}
