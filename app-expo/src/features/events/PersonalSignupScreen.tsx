import { useState } from 'react';
import { StyleSheet, Text } from 'react-native';
import { useTranslation } from 'react-i18next';

import { ApiError } from '@/api/client';
import { Button, Card, ErrorBanner, ListItem, Loading, Notice, Screen, colors, useConfirm } from '@/ui';

import { publicEventsApi, usePersonalSignups, type SignedUpShift } from './api';
import { fullName } from './labels';
import { NotFound, PublicHeader } from './PublicEventScreen';
import { formatRange } from './time';

/**
 * Personal link from the confirmation mail (spec "Bestätigung und Selbstaustrag"): the own entries, withdrawing from
 * one or all shifts until the deadline (or the start of the shift), afterwards only a hint to contact the club.
 */
export default function PersonalSignupScreen({ token }: { token: string }) {
  const { t, i18n } = useTranslation();
  const confirm = useConfirm();
  const { data, error, loading, reload, setData } = usePersonalSignups(token);
  const [actionError, setActionError] = useState<unknown>(null);

  if (loading && !data) return <Loading />;
  if (!data) {
    if (error instanceof ApiError && error.status === 404) return <NotFound text={t('events.personal.notFound')} />;
    return <Screen><ErrorBanner error={error} onRetry={() => void reload()} /></Screen>;
  }

  const withdraw = async (shift: SignedUpShift | null) => {
    const ok = await confirm(
      shift ? t('events.personal.withdrawConfirm', { task: shift.task }) : t('events.personal.withdrawAllConfirm'),
      { confirmLabel: t('events.personal.withdraw'), danger: true },
    );
    if (!ok) return;
    setActionError(null);
    try {
      setData(shift ? await publicEventsApi.withdraw(token, shift.shiftId) : await publicEventsApi.withdrawAll(token));
    } catch (e) {
      setActionError(e);
      await reload();
    }
  };

  const name = fullName(data.firstName, data.lastName);
  const cancelled = data.status === 'CANCELLED';
  const open = data.shifts.filter((s) => s.canWithdraw);

  return (
    <Screen testID="personal-signups">
      <PublicHeader clubName={data.clubName} logoUrl={data.hasLogo ? publicEventsApi.personalLogoUrl(token) : null} />
      <Card title={data.title}>
        <Text style={styles.when}>{formatRange(data.startsAt, data.endsAt, i18n.language)}</Text>
        {data.location ? <Text style={styles.muted}>{data.location}</Text> : null}
        {name ? <Text style={styles.muted}>{t('events.personal.for', { name })}</Text> : null}
      </Card>
      {cancelled ? <Notice text={t('events.public.cancelled')} tone="warning" /> : null}
      <ErrorBanner error={actionError} />
      <Card title={t('events.personal.title')}>
        {!data.shifts.length ? <Text style={styles.muted}>{t('events.personal.none')}</Text> : null}
        {data.shifts.map((s) => (
          <ListItem
            key={s.shiftId}
            testID={`personal-shift-${s.shiftId}`}
            title={s.task}
            subtitle={formatRange(s.startsAt, s.endsAt, i18n.language)}
            right={
              s.canWithdraw ? (
                <Button label={t('events.personal.withdraw')} variant="secondary" compact onPress={() => withdraw(s)} testID={`withdraw-${s.shiftId}`} />
              ) : null
            }
          />
        ))}
        {open.length > 1 ? (
          <Button label={t('events.personal.withdrawAll')} variant="danger" onPress={() => withdraw(null)} testID="withdraw-all" />
        ) : null}
      </Card>
      {!cancelled && data.shifts.length && !data.canWithdraw ? (
        <Notice text={t('events.personal.tooLate', { club: data.clubName })} tone="warning" />
      ) : null}
    </Screen>
  );
}

const styles = StyleSheet.create({
  when: { fontSize: 15, fontWeight: '600', color: colors.text },
  muted: { fontSize: 13, color: colors.muted },
});
