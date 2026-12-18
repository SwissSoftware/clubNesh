import type { DocumentPickerAsset } from 'expo-document-picker';

import { authHeaders, buildUrl, toApiError, type Query } from './client';

/** Browser variant of `files.ts`: fetches with the session headers and hands the blob to the browser. */
async function fetchBlob(path: string, query?: Query): Promise<Blob> {
  const response = await fetch(buildUrl(path, query), { headers: authHeaders() });
  if (!response.ok) throw await toApiError(response);
  return response.blob();
}

/** Saves the file under `fileName`. */
export async function downloadFile(path: string, fileName: string, query?: Query): Promise<void> {
  const url = URL.createObjectURL(await fetchBlob(path, query));
  const link = document.createElement('a');
  link.href = url;
  link.download = fileName;
  document.body.appendChild(link);
  link.click();
  link.remove();
  setTimeout(() => URL.revokeObjectURL(url), 60_000);
}

/** Opens the file (e.g. a PDF preview) in a new browser tab. */
export async function openFile(path: string, _fileName: string, query?: Query): Promise<void> {
  // Open the tab synchronously so pop-up blockers allow it, then point it at the blob.
  const tab = window.open('', '_blank');
  let blob: Blob;
  try {
    blob = await fetchBlob(path, query);
  } catch (error) {
    tab?.close();
    throw error;
  }
  const url = URL.createObjectURL(blob);
  if (tab) tab.location.href = url;
  else window.location.assign(url);
  setTimeout(() => URL.revokeObjectURL(url), 5 * 60_000);
}

export function appendPickedFile(form: FormData, field: string, asset: DocumentPickerAsset): void {
  if (asset.file) form.append(field, asset.file, asset.name);
}
