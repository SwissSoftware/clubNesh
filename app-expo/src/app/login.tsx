import { Link } from 'expo-router';
import { useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { useSession } from '@/auth/session';
import { Button, Card, ErrorBanner, Screen, TextField, colors } from '@/ui';

export default function LoginScreen() {
  const { t } = useTranslation();
  const { login } = useSession();
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [missing, setMissing] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);

  const submit = async () => {
    if (!email.trim() || !password) {
      setMissing(true);
      return;
    }
    setMissing(false);
    setError(null);
    setBusy(true);
    try {
      await login(email.trim(), password);
    } catch (e) {
      setError(e);
      setBusy(false);
    }
  };

  return (
    <Screen>
      <View style={styles.center}>
        <Text style={styles.brand}>{t('appTitle')}</Text>
        <Card title={t('auth.login.title')}>
          <TextField
            label={t('auth.login.email')}
            value={email}
            onChangeText={setEmail}
            autoCapitalize="none"
            autoComplete="email"
            keyboardType="email-address"
            textContentType="username"
          />
          <TextField
            label={t('auth.login.password')}
            value={password}
            onChangeText={setPassword}
            secureTextEntry
            autoComplete="current-password"
            textContentType="password"
            onSubmitEditing={() => void submit()}
          />
          {missing ? <Text style={styles.missing}>{t('auth.login.missing')}</Text> : null}
          <ErrorBanner error={error} />
          <Button label={t('auth.login.submit')} onPress={submit} loading={busy} testID="login-submit" />
          <Link href="/forgot-password" style={styles.link}>
            {t('auth.login.forgot')}
          </Link>
        </Card>
      </View>
    </Screen>
  );
}

const styles = StyleSheet.create({
  center: { width: '100%', maxWidth: 420, alignSelf: 'center', marginTop: 48, gap: 16 },
  brand: { fontSize: 32, fontWeight: '800', color: colors.primary, textAlign: 'center' },
  missing: { color: colors.danger },
  link: { color: colors.primary, textAlign: 'center', paddingVertical: 8 },
});
