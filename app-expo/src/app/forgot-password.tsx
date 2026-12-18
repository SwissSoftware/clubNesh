import { Link } from 'expo-router';
import { useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { api } from '@/api/client';
import { BrandLogo, Button, Card, ErrorBanner, Notice, Screen, TextField, colors } from '@/ui';

export default function ForgotPasswordScreen() {
  const { t } = useTranslation();
  const [email, setEmail] = useState('');
  const [sent, setSent] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);

  const submit = async () => {
    if (!email.trim()) return;
    setBusy(true);
    setError(null);
    try {
      await api.post('/api/auth/password-reset', { email: email.trim() });
      setSent(true);
    } catch (e) {
      setError(e);
    } finally {
      setBusy(false);
    }
  };

  return (
    <Screen>
      <View style={styles.center}>
        <BrandLogo />
        <Card title={t('auth.forgot.title')}>
          {sent ? (
            <Notice tone="success" text={t('auth.forgot.sent')} />
          ) : (
            <>
              <Text>{t('auth.forgot.intro')}</Text>
              <TextField
                label={t('auth.login.email')}
                value={email}
                onChangeText={setEmail}
                autoCapitalize="none"
                autoComplete="email"
                keyboardType="email-address"
                onSubmitEditing={() => void submit()}
              />
              <ErrorBanner error={error} />
              <Button label={t('auth.forgot.submit')} onPress={submit} loading={busy} disabled={!email.trim()} />
            </>
          )}
          <Link href="/login" style={styles.link}>
            {t('auth.forgot.backToLogin')}
          </Link>
        </Card>
      </View>
    </Screen>
  );
}

const styles = StyleSheet.create({
  center: { width: '100%', maxWidth: 420, alignSelf: 'center', marginTop: 24, gap: 16 },
  link: { color: colors.primary, textAlign: 'center', paddingVertical: 8 },
});
