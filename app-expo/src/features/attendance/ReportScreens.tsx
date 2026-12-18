import { router, Stack } from 'expo-router';
import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { StyleSheet, Text, View } from 'react-native';

import { downloadFile } from '@/api/files';
import { formatDate, formatTime, today } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import {
  Badge,
  Button,
  Card,
  colors,
  DateField,
  EmptyState,
  ErrorBanner,
  ListItem,
  Loading,
  Row,
  Screen,
  SectionTitle,
  spacing,
} from '@/ui';

import { attendanceApi, type MemberTraining } from './api';
import type { AttendanceStatus } from './queue';

const STATUS_TONE: Record<AttendanceStatus, 'success' | 'warning' | 'danger'> = {
  PRESENT: 'success',
  EXCUSED: 'warning',
  ABSENT: 'danger',
};

/** From/to fields; defaults to the current year up to today. Reports load only for a complete period. */
function usePeriod() {
  const [from, setFrom] = useState<string | null>(`${today().slice(0, 4)}-01-01`);
  const [to, setTo] = useState<string | null>(today());
  return { from, to, setFrom, setTo, valid: !!from && !!to && from <= to };
}

function PeriodFields({ period }: { period: ReturnType<typeof usePeriod> }) {
  const { t } = useTranslation();
  return (
    <View style={styles.period}>
      <View style={styles.periodField}>
        <DateField label={t('attendance.report.from')} value={period.from} onChange={period.setFrom} />
      </View>
      <View style={styles.periodField}>
        <DateField
          label={t('attendance.report.to')}
          value={period.to}
          onChange={period.setTo}
          error={period.from && period.to && period.from > period.to ? t('attendance.report.invalidPeriod') : null}
        />
      </View>
    </View>
  );
}

/** Rate per member of a group for a period, with CSV export (spec "Auswertung pro Gruppe", "Anwesenheit exportieren"). */
export function GroupReportScreen({ groupId }: { groupId: string }) {
  const { t } = useTranslation();
  const period = usePeriod();
  const [exporting, setExporting] = useState(false);
  const [exportError, setExportError] = useState<unknown>(null);
  const { data: group } = useLoad(() => attendanceApi.group(groupId).catch(() => null), [groupId]);
  const { data, error, loading, reload } = useLoad(
    () => (period.valid ? attendanceApi.groupReport(groupId, period.from!, period.to!) : Promise.resolve(undefined)),
    [groupId, period.from, period.to, period.valid],
  );

  const exportCsv = async () => {
    if (!period.valid) return;
    setExportError(null);
    setExporting(true);
    try {
      await downloadFile(attendanceApi.exportPath(groupId), `anwesenheit-${period.from}-${period.to}.csv`, { from: period.from, to: period.to });
    } catch (e) {
      setExportError(e);
    } finally {
      setExporting(false);
    }
  };

  const title = group?.group.name ? t('attendance.report.groupTitle', { name: group.group.name }) : t('attendance.report.groupTitleShort');
  return (
    <Screen onRefresh={reload}>
      <Stack.Screen options={{ title }} />
      <Card>
        <PeriodFields period={period} />
        <Row>
          <Button label={t('attendance.report.exportCsv')} variant="secondary" onPress={exportCsv} loading={exporting} disabled={!period.valid} testID="attendance-export" />
        </Row>
        <ErrorBanner error={exportError} />
      </Card>
      <ErrorBanner error={error} onRetry={reload} />
      {loading && !data ? <Loading /> : null}
      {data ? (
        <>
          <SectionTitle>{t('attendance.report.trainingsHeld', { count: data.trainings })}</SectionTitle>
          {data.members.length === 0 ? <EmptyState text={t('attendance.report.noData')} /> : null}
          {data.members.map((m) => (
            <ListItem
              key={m.memberId}
              title={`${m.displayName}${m.birthYear ? ` (${m.birthYear})` : ''}`}
              subtitle={t('attendance.report.memberLine', {
                trainings: m.trainings,
                present: m.present,
                excused: m.excused,
                absent: m.absent,
                open: m.notRecorded,
              })}
              right={<Text style={styles.rate}>{m.rate === null ? '–' : `${m.rate} %`}</Text>}
            />
          ))}
        </>
      ) : null}
    </Screen>
  );
}

/** All trainings of a member's groups in a period (spec "Auswertung pro Mitglied"; admins only). */
export function MemberReportScreen({ memberId }: { memberId: string }) {
  const { t } = useTranslation();
  const period = usePeriod();
  const { data, error, loading, reload } = useLoad(
    () => (period.valid ? attendanceApi.memberReport(memberId, period.from!, period.to!) : Promise.resolve(undefined)),
    [memberId, period.from, period.to, period.valid],
  );

  const byGroup = new Map<string, MemberTraining[]>();
  for (const training of data?.trainings ?? []) {
    byGroup.set(training.groupName, [...(byGroup.get(training.groupName) ?? []), training]);
  }

  return (
    <Screen onRefresh={reload}>
      <Stack.Screen options={{ title: data?.displayName ? t('attendance.report.memberTitle', { name: data.displayName }) : t('attendance.report.memberTitleShort') }} />
      <Card>
        <PeriodFields period={period} />
      </Card>
      <ErrorBanner error={error} onRetry={reload} />
      {loading && !data ? <Loading /> : null}
      {data && data.trainings.length === 0 ? <EmptyState text={t('attendance.report.noData')} /> : null}
      {[...byGroup.entries()].map(([groupName, trainings]) => {
        const present = trainings.filter((tr) => tr.status === 'PRESENT').length;
        const held = trainings.filter((tr) => tr.date <= today()).length;
        return (
          <View key={groupName} style={styles.group}>
            <SectionTitle>{groupName}</SectionTitle>
            <Text style={styles.summary}>
              {t('attendance.report.groupSummary', { present, held, rate: held ? Math.round((present * 100) / held) : '–' })}
            </Text>
            {trainings.map((tr) => (
              <ListItem
                key={tr.trainingId}
                title={formatDate(tr.date)}
                subtitle={formatTime(tr.startTime)}
                onPress={() => router.push(`/trainings/${tr.trainingId}`)}
                right={
                  tr.status ? (
                    <Badge tone={STATUS_TONE[tr.status]} label={t(`attendance.status.${tr.status}`)} />
                  ) : (
                    <Badge label={t('attendance.report.notRecorded')} />
                  )
                }
              />
            ))}
          </View>
        );
      })}
    </Screen>
  );
}

const styles = StyleSheet.create({
  period: { flexDirection: 'row', flexWrap: 'wrap', gap: spacing.md },
  periodField: { flexGrow: 1, flexBasis: 140 },
  rate: { fontSize: 16, fontWeight: '700', color: colors.text, minWidth: 56, textAlign: 'right' },
  group: { gap: spacing.xs },
  summary: { fontSize: 13, color: colors.muted },
});
