import { router } from 'expo-router';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { useSession } from '@/auth/session';
import { formatDate, formatTime, today } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import { Badge, Button, Card, EmptyState, ErrorBanner, ListItem, Loading, Screen, SectionTitle, colors, spacing } from '@/ui';

import { trainingsApi, type Training } from './api';
import { useWeekday } from './labels';

const DAYS_AHEAD = 14;

/** Start tab: the trainer home for trainers, a short welcome with shortcuts for everyone else. */
export function StartPage() {
  const { hasRole } = useSession();
  return hasRole('TRAINER') ? <TrainerHome /> : <Welcome />;
}

/** "Heutiges Training" on top, then the next days; a tap opens the attendance list. */
function TrainerHome() {
  const { t } = useTranslation();
  const { data, error, loading, reload } = useLoad(() => trainingsApi.upcoming(DAYS_AHEAD), []);
  const weekday = useWeekday();
  const day = today();
  const todays = (data ?? []).filter((tr) => tr.date === day);
  const later = (data ?? []).filter((tr) => tr.date !== day);
  const dates = [...new Set(later.map((tr) => tr.date))];

  return (
    <Screen refreshing={loading && !!data} onRefresh={reload}>
      <SectionTitle>{t('groups.start.today')}</SectionTitle>
      <ErrorBanner error={error} onRetry={reload} />
      {loading && !data ? <Loading /> : null}
      {data && todays.length === 0 ? <EmptyState text={t('groups.start.noneToday')} /> : null}
      {todays.map((training) => (
        <TodayButton key={training.id} training={training} />
      ))}

      {data ? <SectionTitle>{t('groups.start.upcoming')}</SectionTitle> : null}
      {data && later.length === 0 ? <EmptyState text={t('groups.start.noneUpcoming', { days: DAYS_AHEAD })} /> : null}
      {dates.map((date) => (
        <View key={date}>
          <Text style={styles.date}>{`${weekday(date)}, ${formatDate(date)}`}</Text>
          {later
            .filter((tr) => tr.date === date)
            .map((tr) => (
              <ListItem
                key={tr.id}
                testID={`upcoming-${tr.id}`}
                title={tr.groupName}
                subtitle={[timeRange(tr), tr.location, tr.cancelled ? tr.cancelReason : null].filter(Boolean).join(' · ')}
                right={tr.cancelled ? <Badge label={t('groups.training.cancelled')} tone="danger" /> : null}
                onPress={tr.cancelled ? undefined : () => router.push(`/trainings/${tr.id}`)}
              />
            ))}
        </View>
      ))}
      <Shortcuts />
    </Screen>
  );
}

function TodayButton({ training }: { training: Training }) {
  const { t } = useTranslation();
  const label = t('groups.start.openAttendance', { group: training.groupName, time: formatTime(training.startTime) });
  const body = (
    <>
      <View style={styles.todayHead}>
        <Text style={[styles.todayGroup, training.cancelled && styles.struck]}>{training.groupName}</Text>
        {training.cancelled ? <Badge label={t('groups.training.cancelled')} tone="danger" /> : null}
      </View>
      <Text style={[styles.todayTime, training.cancelled && styles.mutedText]}>{[timeRange(training), training.location].filter(Boolean).join(' · ')}</Text>
      {training.cancelled ? (
        <Text style={styles.reason}>{training.cancelReason}</Text>
      ) : (
        <Text style={styles.todayAction}>{t('groups.start.attendance')}</Text>
      )}
    </>
  );
  if (training.cancelled) {
    return (
      <View style={[styles.today, styles.todayCancelled]} testID={`today-${training.id}`}>
        {body}
      </View>
    );
  }
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={label}
      testID={`today-${training.id}`}
      onPress={() => router.push(`/trainings/${training.id}`)}
      style={({ pressed }) => [styles.today, pressed && styles.pressed]}
    >
      {body}
    </Pressable>
  );
}

function Welcome() {
  const { t } = useTranslation();
  const { me } = useSession();
  return (
    <Screen title={t('groups.start.welcome', { name: me?.displayName ?? me?.email ?? '' })}>
      <Shortcuts />
    </Screen>
  );
}

/** Links to the main areas of the user's roles. */
function Shortcuts() {
  const { t } = useTranslation();
  const { hasRole } = useSession();
  const links: { label: string; href: string }[] = [];
  if (hasRole('ADMIN')) links.push({ label: t('groups.start.groups'), href: '/groups' });
  if (hasRole('ADMIN', 'TREASURER')) {
    links.push({ label: t('groups.start.members'), href: '/members' });
    links.push({ label: t('groups.start.invoices'), href: '/finance/invoices' });
    links.push({ label: t('groups.start.payments'), href: '/finance/payments' });
  }
  if (hasRole('ADMIN')) links.push({ label: t('groups.start.closures'), href: '/groups/closures' });
  if (!links.length) return null;
  return (
    <Card title={t('groups.start.shortcuts')}>
      <View style={styles.shortcuts}>
        {links.map((link) => (
          <View key={link.href} style={styles.shortcut}>
            <Button label={link.label} variant="secondary" onPress={() => router.push(link.href)} />
          </View>
        ))}
      </View>
    </Card>
  );
}

export function timeRange(training: { startTime: string; endTime: string }): string {
  return `${formatTime(training.startTime)}–${formatTime(training.endTime)}`;
}

const styles = StyleSheet.create({
  today: {
    minHeight: 96,
    backgroundColor: colors.primary,
    borderRadius: 12,
    padding: spacing.lg,
    gap: spacing.xs,
  },
  todayCancelled: { backgroundColor: colors.surface, borderWidth: 1, borderColor: colors.border },
  pressed: { opacity: 0.85 },
  todayHead: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', gap: spacing.sm, flexWrap: 'wrap' },
  todayGroup: { fontSize: 22, fontWeight: '700', color: colors.primaryText, flexShrink: 1 },
  struck: { color: colors.muted, textDecorationLine: 'line-through' },
  todayTime: { fontSize: 17, color: colors.primaryText },
  mutedText: { color: colors.text },
  todayAction: { fontSize: 15, fontWeight: '600', color: colors.primaryText, marginTop: spacing.xs },
  reason: { fontSize: 15, color: colors.danger },
  date: { fontSize: 14, fontWeight: '600', color: colors.muted, paddingVertical: spacing.xs },
  shortcuts: { flexDirection: 'row', flexWrap: 'wrap', gap: spacing.sm },
  shortcut: { flexGrow: 1, minWidth: 140 },
});
