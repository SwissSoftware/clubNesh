import * as DocumentPicker from 'expo-document-picker';
import { useState } from 'react';
import { Image, Platform, StyleSheet, Text } from 'react-native';
import { useTranslation } from 'react-i18next';

import { ApiError } from '@/api/client';
import { useSession } from '@/auth/session';
import { Button, Card, ErrorBanner, Notice, Row, colors, useConfirm } from '@/ui';

import { useClubLogo } from './ClubLogoProvider';

const LOGO_HEIGHT = 80;
const LOGO_MAX_WIDTH = 240;
const MAX_BYTES = 2 * 1024 * 1024;
const TYPES = ['image/png', 'image/jpeg'];
const EXTENSIONS = /\.(png|jpe?g)$/i;

/** Checks type and size before sending, only for quick feedback; the server checks the content again. */
function checkFile(asset: DocumentPicker.DocumentPickerAsset): 'tooLarge' | 'wrongType' | null {
  const typeOk = asset.mimeType ? TYPES.includes(asset.mimeType) : EXTENSIONS.test(asset.name);
  if (!typeOk) return 'wrongType';
  if (asset.size !== undefined && asset.size > MAX_BYTES) return 'tooLarge';
  return null;
}

/** Club logo in the club tab: everybody sees it, the admin uploads, replaces and removes it. Web only for now. */
export function ClubLogoCard() {
  return Platform.OS === 'web' ? <LogoCard /> : null;
}

function LogoCard() {
  const { t } = useTranslation();
  const confirm = useConfirm();
  const { club, hasRole } = useSession();
  const { uri, aspectRatio, upload, remove } = useClubLogo();
  const [fieldError, setFieldError] = useState<string | null>(null);
  const [error, setError] = useState<unknown>(null);
  const [success, setSuccess] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const name = club?.name ?? '';

  const reset = () => {
    setFieldError(null);
    setError(null);
    setSuccess(null);
  };

  const fail = (e: unknown) => {
    if (e instanceof ApiError && e.fieldErrors.logo) setFieldError(e.fieldErrors.logo);
    else setError(e);
  };

  const pick = async () => {
    reset();
    const result = await DocumentPicker.getDocumentAsync({ type: TYPES });
    if (result.canceled || !result.assets?.length) return;
    const asset = result.assets[0];
    const problem = checkFile(asset);
    if (problem) {
      setFieldError(t(`club.logo.${problem}`));
      return;
    }
    setBusy(true);
    try {
      await upload(asset);
      setSuccess(t('club.logo.saved'));
    } catch (e) {
      fail(e);
    } finally {
      setBusy(false);
    }
  };

  const removeLogo = async () => {
    reset();
    if (!(await confirm(t('club.logo.removeConfirm'), { confirmLabel: t('club.logo.remove'), danger: true }))) return;
    setBusy(true);
    try {
      await remove();
      setSuccess(t('club.logo.removed'));
    } catch (e) {
      fail(e);
    } finally {
      setBusy(false);
    }
  };

  return (
    <Card title={t('club.logo.title')} testID="club-logo-card">
      {uri ? (
        <Image
          source={{ uri }}
          accessibilityLabel={t('club.logo.alt', { club: name })}
          accessibilityRole="image"
          resizeMode="contain"
          style={[styles.logo, aspectRatio ? { width: Math.min(LOGO_MAX_WIDTH, Math.round(aspectRatio * LOGO_HEIGHT)) } : null]}
          testID="club-logo"
        />
      ) : null}
      <Text style={styles.name}>{name}</Text>
      {fieldError ? (
        <Text style={styles.fieldError} accessibilityRole="alert">
          {fieldError}
        </Text>
      ) : null}
      <ErrorBanner error={error} />
      {success ? <Notice tone="success" text={success} /> : null}
      {hasRole('ADMIN') ? (
        <Row>
          <Button
            label={uri ? t('club.logo.replace') : t('club.logo.upload')}
            onPress={pick}
            loading={busy}
            compact
            testID="club-logo-upload"
          />
          {uri ? (
            <Button label={t('club.logo.remove')} variant="secondary" onPress={removeLogo} disabled={busy} compact testID="club-logo-remove" />
          ) : null}
        </Row>
      ) : null}
    </Card>
  );
}

const styles = StyleSheet.create({
  logo: { height: LOGO_HEIGHT, width: LOGO_MAX_WIDTH, maxWidth: '100%', alignSelf: 'flex-start' },
  name: { fontSize: 16, fontWeight: '600', color: colors.text },
  fieldError: { color: colors.danger },
});
