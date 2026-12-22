import '@/i18n';

import { Stack, router } from 'expo-router';
import { StatusBar } from 'expo-status-bar';
import { useEffect, useRef } from 'react';
import { Platform } from 'react-native';
import { useTranslation } from 'react-i18next';

import { SessionProvider, useSession } from '@/auth/session';
import { loadStoredLanguage } from '@/i18n/language';
import { ConfirmProvider, Loading, stackScreenOptions } from '@/ui';

/**
 * Links in invitation and reset mails have the form `<app>/#/token/<token>` (see backend `AccountMails`). Expo Router
 * uses path routes, so the hash is read once at start and turned into `/token/<token>`.
 */
function hashToken(): string | null {
  if (Platform.OS !== 'web' || typeof window === 'undefined') return null;
  const match = /^#\/token\/([^/?#]+)/.exec(window.location.hash);
  return match ? decodeURIComponent(match[1]) : null;
}

function RootNavigator() {
  const { t } = useTranslation();
  const { status, club } = useSession();
  // Only once: setting the password signs in, and a status change must not lead back to the used link.
  const pendingToken = useRef<string | null | undefined>(undefined);
  if (pendingToken.current === undefined) pendingToken.current = hashToken();

  useEffect(() => {
    const token = pendingToken.current;
    if (status === 'loading' || !token) return;
    pendingToken.current = null;
    window.history.replaceState(null, '', window.location.pathname);
    router.replace({ pathname: '/token/[token]', params: { token } });
  }, [status]);

  if (status === 'loading') return <Loading />;

  const signedIn = status === 'signedIn';
  return (
    <Stack screenOptions={stackScreenOptions}>
      <Stack.Protected guard={!signedIn}>
        <Stack.Screen name="login" options={{ title: t('auth.login.title'), headerShown: false }} />
        <Stack.Screen name="forgot-password" options={{ title: t('auth.forgot.title') }} />
      </Stack.Protected>
      <Stack.Screen name="token/[token]" options={{ title: t('appTitle') }} />
      {/* Public event pages (change add-event-staffing): open with or without login, never redirected. */}
      <Stack.Screen name="e/[token]" options={{ title: t('events.public.pageTitle') }} />
      <Stack.Screen name="e/signup/[token]" options={{ title: t('events.personal.pageTitle') }} />
      <Stack.Protected guard={signedIn && !club}>
        <Stack.Screen name="select-club" options={{ title: t('auth.club.title'), headerShown: false }} />
      </Stack.Protected>
      <Stack.Protected guard={signedIn && !!club}>
        <Stack.Screen name="(app)" options={{ headerShown: false }} />
      </Stack.Protected>
    </Stack>
  );
}

export default function RootLayout() {
  // The language chosen in the app (change add-language-switch); until it is read, the device language applies.
  useEffect(() => {
    void loadStoredLanguage();
  }, []);

  return (
    <SessionProvider>
      <ConfirmProvider>
        <RootNavigator />
        <StatusBar style="auto" />
      </ConfirmProvider>
    </SessionProvider>
  );
}
