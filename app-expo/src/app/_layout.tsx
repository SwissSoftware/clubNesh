import '@/i18n';

import { Stack, router } from 'expo-router';
import { StatusBar } from 'expo-status-bar';
import { useEffect, useState } from 'react';
import { Platform } from 'react-native';
import { useTranslation } from 'react-i18next';

import { SessionProvider, useSession } from '@/auth/session';
import { ConfirmProvider, Loading, colors } from '@/ui';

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
  const [pendingToken, setPendingToken] = useState(hashToken);

  useEffect(() => {
    if (status === 'loading' || !pendingToken) return;
    window.history.replaceState(null, '', window.location.pathname);
    router.replace({ pathname: '/token/[token]', params: { token: pendingToken } });
    // Only once: setting the password signs in, and a status change must not lead back to the used link.
    setPendingToken(null);
  }, [status, pendingToken]);

  if (status === 'loading') return <Loading />;

  const signedIn = status === 'signedIn';
  return (
    <Stack screenOptions={{ headerTintColor: colors.primary, contentStyle: { backgroundColor: colors.background } }}>
      <Stack.Protected guard={!signedIn}>
        <Stack.Screen name="login" options={{ title: t('auth.login.title'), headerShown: false }} />
        <Stack.Screen name="forgot-password" options={{ title: t('auth.forgot.title') }} />
      </Stack.Protected>
      <Stack.Screen name="token/[token]" options={{ title: t('appTitle') }} />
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
  return (
    <SessionProvider>
      <ConfirmProvider>
        <RootNavigator />
        <StatusBar style="auto" />
      </ConfirmProvider>
    </SessionProvider>
  );
}
