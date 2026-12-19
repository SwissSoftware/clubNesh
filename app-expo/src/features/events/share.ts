import { Platform, Share } from 'react-native';

/**
 * Copies the link on the web (clipboard of the browser); on phones the share sheet offers copying and sending.
 * Returns true if the link was copied.
 */
export async function copyOrShare(url: string): Promise<boolean> {
  if (Platform.OS === 'web' && typeof navigator !== 'undefined' && navigator.clipboard) {
    await navigator.clipboard.writeText(url);
    return true;
  }
  await Share.share({ message: url, url });
  return false;
}
