import type { DocumentPickerAsset } from 'expo-document-picker';
import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { Platform } from 'react-native';

import { api, authHeaders, buildUrl } from '@/api/client';
import { appendPickedFile } from '@/api/files';
import { useSession } from '@/auth/session';

export type ClubLogo = {
  /** Blob URL of the active club's logo, or null if it has none, it could not be loaded, or not on the web. */
  uri: string | null;
  /** Width divided by height of the logo, once known (web only); null until then. */
  aspectRatio: number | null;
  /** Loads the logo again, e.g. after an upload. */
  refresh: () => Promise<void>;
  /** Stores a new logo for the active club (ADMIN) and shows it. */
  upload: (asset: DocumentPickerAsset) => Promise<void>;
  /** Deletes the active club's logo (ADMIN). */
  remove: () => Promise<void>;
};

const ClubLogoContext = createContext<ClubLogo | null>(null);

/** Natural size of an image URL in the browser; null if it cannot be determined (e.g. in tests). */
function measure(url: string): Promise<number | null> {
  const BrowserImage = typeof window !== 'undefined' ? window.Image : undefined;
  if (!BrowserImage) return Promise.resolve(null);
  return new Promise((resolve) => {
    const img = new BrowserImage();
    img.onload = () => resolve(img.naturalWidth > 0 && img.naturalHeight > 0 ? img.naturalWidth / img.naturalHeight : null);
    img.onerror = () => resolve(null);
    img.src = url;
  });
}

/**
 * Single source for the active club's logo, so the start page header and the club tab update together. An `<img>`
 * cannot send the session headers, so the logo is fetched with them and shown as a blob URL. Only the web version
 * loads it for now; on phones `uri` stays null.
 */
export function ClubLogoProvider({ children }: { children: ReactNode }) {
  const { club } = useSession();
  const clubId = club?.id ?? null;
  const enabled = Platform.OS === 'web';
  // Remembers which club the URL belongs to, so another club's logo is never shown while the new one loads.
  const [logo, setLogo] = useState<{ clubId: string | null; uri: string | null; aspectRatio: number | null }>({
    clubId: null,
    uri: null,
    aspectRatio: null,
  });
  const active = logo.clubId === clubId ? logo : null;
  const uri = active?.uri ?? null;
  const aspectRatio = active?.aspectRatio ?? null;
  const current = useRef<string | null>(null);
  // Answers of older requests (previous club, earlier refresh) are dropped.
  const generation = useRef(0);

  const load = useCallback(async () => {
    const mine = ++generation.current;
    if (!enabled || !clubId) return;
    let next: string | null = null;
    let ratio: number | null = null;
    try {
      const response = await fetch(buildUrl('/api/club/logo'), { headers: authHeaders() });
      if (response.ok) {
        next = URL.createObjectURL(await response.blob());
        ratio = await measure(next);
      }
    } catch {
      // No logo or not reachable: only the club name is shown, without an error.
      next = null;
    }
    if (mine !== generation.current) {
      if (next) URL.revokeObjectURL(next);
      return;
    }
    if (current.current) URL.revokeObjectURL(current.current);
    current.current = next;
    setLogo({ clubId, uri: next, aspectRatio: ratio });
  }, [enabled, clubId]);

  useEffect(() => {
    const requests = generation;
    const shown = current;
    void load();
    // Club switch, logout or unmount: release the old URL and ignore answers still under way.
    return () => {
      requests.current++;
      if (shown.current) URL.revokeObjectURL(shown.current);
      shown.current = null;
    };
  }, [load]);

  const upload = useCallback(
    async (asset: DocumentPickerAsset) => {
      const form = new FormData();
      appendPickedFile(form, 'file', asset);
      await api.upload('/api/club/logo', form, undefined, 'PUT');
      await load();
    },
    [load],
  );

  const remove = useCallback(async () => {
    await api.delete('/api/club/logo');
    await load();
  }, [load]);

  const value = useMemo<ClubLogo>(() => ({ uri, aspectRatio, refresh: load, upload, remove }), [uri, aspectRatio, load, upload, remove]);
  return <ClubLogoContext.Provider value={value}>{children}</ClubLogoContext.Provider>;
}

export function useClubLogo(): ClubLogo {
  const logo = useContext(ClubLogoContext);
  if (!logo) throw new Error('useClubLogo outside ClubLogoProvider');
  return logo;
}
