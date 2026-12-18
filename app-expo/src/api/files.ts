import { File, Paths } from 'expo-file-system';
import * as Sharing from 'expo-sharing';
import type { DocumentPickerAsset } from 'expo-document-picker';

import { authHeaders, buildUrl, type Query } from './client';

/**
 * Downloads (PDF, ZIP, CSV) on phones: the file is fetched with the session headers into the cache and handed to the
 * system share sheet, which also offers "open in" for PDF previews. The web variant lives in `files.web.ts`.
 */
export async function downloadFile(path: string, fileName: string, query?: Query): Promise<void> {
  const target = new File(Paths.cache, fileName);
  if (target.exists) target.delete();
  const file = await File.downloadFileAsync(buildUrl(path, query), target, { headers: authHeaders() });
  await Sharing.shareAsync(file.uri);
}

/** Same as {@link downloadFile}; on phones a PDF preview opens through the share sheet. */
export const openFile = downloadFile;

/** Adds a picked document to a multipart form. */
export function appendPickedFile(form: FormData, field: string, asset: DocumentPickerAsset): void {
  form.append(field, {
    uri: asset.uri,
    name: asset.name,
    type: asset.mimeType ?? 'application/octet-stream',
  } as unknown as Blob);
}
