import { Link, router, useLocalSearchParams } from 'expo-router';
import { useEffect, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { api } from '@/api/client';
import { useSession } from '@/auth/session';
import type { LoginResponse, TokenInfo } from '@/auth/types';
import { useLoad } from '@/lib/useLoad';
import { BrandLogo, Button, Card, ErrorBanner, Loading, Notice, Screen, TextField, colors } from '@/ui';

const MIN_LENGTH = 10;

/** Invitation and password reset links (`/token/<token>`): set a password and sign in directly. */
export default function TokenScreen() {
  const { t } = useTranslation();
  const { token } = useLocalSearchParams<{ token: string }>();
  const { completeLogin, status, club } = useSession();
  const info = useLoad(() => api.get<TokenInfo>(`/api/auth/tokens/${encodeURIComponent(token)}`), [token]);
  const [password, setPassword] = useState('');
  const [repeat, setRepeat] = useState('');
  const [problem, setProblem] = useState<string | null>(null);
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  const [renewed, setRenewed] = useState(false);
  const [done, setDone] = useState(false);

  // Navigate only once the session shows the login: before that, the guards in the root layout still hide the target
  // screens and the navigation is dropped (the button would spin forever).
  useEffect(() => {
    if (done && status === 'signedIn') router.replace(club ? '/' : '/select-club');
  }, [done, status, club]);

  const submit = async () => {
    if (password.length < MIN_LENGTH) return setProblem(t('auth.token.tooShort'));
    if (password !== repeat) return setProblem(t('auth.token.mismatch'));
    setProblem(null);
    setError(null);
    setBusy(true);
    try {
      const response = await api.post<LoginResponse>(`/api/auth/tokens/${encodeURIComponent(token)}`, { password });
      await completeLogin(response);
      // The link is used up now; the effect above leads on to the club selection or the app.
      setDone(true);
    } catch (e) {
      setError(e);
      setBusy(false);
    }
  };

  const renew = async () => {
    setError(null);
    try {
      await api.post(`/api/auth/tokens/${encodeURIComponent(token)}/renew`);
      setRenewed(true);
    } catch (e) {
      setError(e);
    }
  };

  let content;
  if (info.loading) content = <Loading />;
  else if (info.error || !info.data) {
    content = (
      <>
        <Notice tone="warning" text={t('auth.token.invalid')} />
        {renewed ? <Notice tone="success" text={t('auth.token.renewed')} /> : <Button label={t('auth.token.renew')} variant="secondary" onPress={renew} />}
        <ErrorBanner error={error} />
      </>
    );
  } else {
    const invitation = info.data.purpose === 'INVITATION';
    content = (
      <>
        <Text style={styles.title}>{invitation ? t('auth.token.invitationTitle') : t('auth.token.resetTitle')}</Text>
        <Text>{t('auth.token.intro', { email: info.data.email })}</Text>
        <TextField label={t('auth.token.password')} value={password} onChangeText={setPassword} secureTextEntry autoComplete="new-password" hint={t('auth.token.hint')} />
        <TextField label={t('auth.token.repeat')} value={repeat} onChangeText={setRepeat} secureTextEntry autoComplete="new-password" error={problem} onSubmitEditing={() => void submit()} />
        <ErrorBanner error={error} />
        <Button label={t('auth.token.submit')} onPress={submit} loading={busy} />
      </>
    );
  }

  return (
    <Screen>
      <View style={styles.center}>
        <BrandLogo />
        <Card>
          {content}
          {status !== 'signedIn' ? (
            <Link href="/login" style={styles.link}>
              {t('auth.forgot.backToLogin')}
            </Link>
          ) : null}
        </Card>
      </View>
    </Screen>
  );
}

const styles = StyleSheet.create({
  center: { width: '100%', maxWidth: 420, alignSelf: 'center', marginTop: 24, gap: 16 },
  title: { fontSize: 20, fontWeight: '700' },
  link: { color: colors.primary, textAlign: 'center', paddingVertical: 8 },
});
