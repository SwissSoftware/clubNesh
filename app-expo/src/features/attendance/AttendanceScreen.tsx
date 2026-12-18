import { router, Stack } from 'expo-router';
import { memo, useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import { ApiError } from '@/api/client';
import { useSession } from '@/auth/session';
import { formatDate, formatDateTime, formatTime } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import {
  Badge,
  Button,
  Card,
  colors,
  EmptyState,
  ErrorBanner,
  ListItem,
  Loading,
  MultiChips,
  Notice,
  Row,
  Screen,
  SectionTitle,
  spacing,
  TextField,
  useConfirm,
  useErrorText,
} from '@/ui';

import { attendanceApi, STATUSES, type AttendanceEntry, type HistoryEntry, type SetResult, type TrainerRef } from './api';
import { loadAttendanceList, type LoadedList } from './cache';
import type { AttendanceStatus, QueueEntry } from './queue';
import { useAttendanceQueue } from './QueueProvider';

/**
 * Attendance of one training (task 6.6): one tap per member, "alle anwesend", trainers and guests. Every change goes
 * through the offline queue first and shows "nicht übertragen" until the server has it.
 */
export function AttendanceScreen({ trainingId }: { trainingId: string }) {
  const { t } = useTranslation();
  const { me, club, hasRole } = useSession();
  const { queue, snapshot } = useAttendanceQueue();
  const errorText = useErrorText();
  const userId = me?.id ?? null;
  const clubId = club?.id ?? null;
  const { data, error, loading, reload, setData } = useLoad(
    () => loadAttendanceList(userId, clubId, trainingId),
    [userId, clubId, trainingId],
  );

  // Answers of the queue replace the entries, so the list shows who recorded what without reloading.
  const dataRef = useRef<LoadedList | undefined>(data);
  const applied = useRef(new Set<string>());
  useEffect(() => {
    dataRef.current = data;
  }, [data]);
  useEffect(() => {
    if (!queue) return;
    return queue.onSent((entry, result) => {
      const current = dataRef.current;
      const answer = (result as SetResult | undefined)?.entry;
      if (!current || entry.trainingId !== trainingId || !answer) return;
      applied.current.add(answer.memberId);
      setData({ ...current, entries: current.entries.map((e) => (e.memberId === answer.memberId ? answer : e)) });
    });
  }, [queue, trainingId, setData]);

  const pending = useMemo(() => {
    const map = new Map<string, QueueEntry>();
    for (const entry of snapshot.entries) if (entry.trainingId === trainingId) map.set(entry.memberId, entry);
    return map;
  }, [snapshot.entries, trainingId]);

  // After an app restart the queue may send before this list is loaded or subscribed; the answer then never reaches
  // the screen and the row would fall back to the stale server copy. Reload once in that case.
  const previouslyPending = useRef(new Set<string>());
  useEffect(() => {
    const missed = [...previouslyPending.current].some((id) => !pending.has(id) && !applied.current.has(id));
    previouslyPending.current = new Set(pending.keys());
    applied.current.clear();
    if (missed) void reload();
  }, [pending, reload]);

  const canEdit = !!data && !data.cancelled && data.editable && !!queue;
  const statusOf = useCallback(
    (entry: AttendanceEntry): AttendanceStatus | null => pending.get(entry.memberId)?.status ?? entry.status,
    [pending],
  );

  const dateLabel = data ? formatDate(data.date) : '';
  const setStatus = useCallback(
    (entry: AttendanceEntry, status: AttendanceStatus) => {
      void queue?.enqueue({ trainingId, memberId: entry.memberId, status, label: `${entry.displayName}, ${dateLabel}` });
    },
    [queue, trainingId, dateLabel],
  );

  const allPresentTargets = data ? data.entries.filter((e) => statusOf(e) !== 'PRESENT' && statusOf(e) !== 'EXCUSED') : [];
  const allPresent = () => {
    // One entry per member (instead of the bulk endpoint): works offline and keeps members already excused.
    void queue?.enqueue(
      allPresentTargets.map((e) => ({ trainingId, memberId: e.memberId, status: 'PRESENT' as const, label: `${e.displayName}, ${dateLabel}` })),
    );
  };

  if (!data) {
    return (
      <Screen>
        <Stack.Screen options={{ title: t('attendance.title') }} />
        {loading ? <Loading /> : <ErrorBanner error={error} onRetry={reload} />}
      </Screen>
    );
  }

  const counts = { PRESENT: 0, EXCUSED: 0, ABSENT: 0, open: 0 };
  for (const entry of data.entries) {
    const status = statusOf(entry);
    if (status) counts[status] += 1;
    else counts.open += 1;
  }
  const time = [formatTime(data.startTime), formatTime(data.endTime)].filter(Boolean).join('–');

  return (
    <Screen onRefresh={reload} refreshing={loading}>
      <Stack.Screen options={{ title: data.groupName }} />
      <QueueStatus trainingId={trainingId} />
      <ErrorBanner error={error} onRetry={reload} />

      <Card>
        <Text style={styles.heading} accessibilityRole="header">{data.groupName}</Text>
        <Text style={styles.meta}>{[formatDate(data.date), time, data.location].filter(Boolean).join(' · ')}</Text>
        {data.cancelled ? (
          <Notice tone="warning" text={t('attendance.cancelled', { reason: data.cancelReason ?? '' }).trim()} />
        ) : !data.editable ? (
          <Notice tone="warning" text={t('attendance.tooLate')} />
        ) : data.onlyExcused ? (
          <Notice text={t('attendance.onlyExcused')} />
        ) : null}
        {data.fromCache ? <Notice text={t('attendance.fromCache')} /> : null}
        <Text style={styles.meta} testID="attendance-counts">
          {t('attendance.counts', { present: counts.PRESENT, excused: counts.EXCUSED, absent: counts.ABSENT, open: counts.open })}
        </Text>
        <Row>
          {!data.cancelled ? (
            <Button
              label={t('attendance.allPresent')}
              onPress={allPresent}
              disabled={!canEdit || data.onlyExcused || allPresentTargets.length === 0}
              testID="attendance-all-present"
            />
          ) : null}
          <Button label={t('attendance.groupReport')} variant="secondary" onPress={() => router.push(`/trainings/group-report/${data.groupId}`)} />
        </Row>
      </Card>

      <SectionTitle>{t('attendance.members', { count: data.entries.length })}</SectionTitle>
      {data.entries.length === 0 ? <EmptyState text={t('attendance.noMembers')} /> : null}
      <View style={styles.list}>
        {data.entries.map((entry) => (
          <MemberRow
            key={entry.memberId}
            entry={entry}
            trainingId={trainingId}
            status={statusOf(entry)}
            pending={pending.has(entry.memberId)}
            disabled={!canEdit}
            onlyExcused={data.onlyExcused}
            showMemberReport={hasRole('ADMIN')}
            onSet={setStatus}
          />
        ))}
      </View>

      <Trainers list={data} canEdit={canEdit} onChange={(trainers) => setData({ ...data, trainers })} errorText={errorText} />
      <Guests list={data} canEdit={canEdit} onChange={(guests) => setData({ ...data, guests })} />
    </Screen>
  );
}

/** Banner with the number of changes not yet transferred and any rejected changes. */
function QueueStatus({ trainingId }: { trainingId: string }) {
  const { t } = useTranslation();
  const { queue, snapshot } = useAttendanceQueue();
  const count = snapshot.entries.length;
  const here = snapshot.entries.filter((e) => e.trainingId === trainingId).length;
  return (
    <>
      {count > 0 ? (
        <View style={[styles.banner, styles.pendingBanner]} accessibilityRole="alert" testID="attendance-pending-banner">
          <Text style={styles.bannerText}>
            {t('attendance.pending', { count })}
            {here !== count ? ` ${t('attendance.pendingHere', { count: here })}` : ''}
          </Text>
          <Text style={styles.bannerHint}>{snapshot.sending ? t('attendance.sending') : t('attendance.pendingHint')}</Text>
          {!snapshot.sending ? (
            <Button label={t('attendance.sendNow')} variant="secondary" compact onPress={() => queue?.retryNow()} />
          ) : null}
        </View>
      ) : null}
      {snapshot.rejections.length > 0 ? (
        <View style={[styles.banner, styles.rejectedBanner]} accessibilityRole="alert" testID="attendance-rejected">
          <Text style={styles.bannerText}>{t('attendance.rejected', { count: snapshot.rejections.length })}</Text>
          {snapshot.rejections.map((r) => (
            <Text key={r.entry.id} style={styles.bannerHint}>
              {`${r.entry.label ?? r.entry.memberId} – ${t(`attendance.status.${r.entry.status}`)}: ${r.message || t('common.errors.generic')}`}
            </Text>
          ))}
          <Button label={t('common.close')} variant="secondary" compact onPress={() => queue?.dismissRejections()} />
        </View>
      ) : null}
    </>
  );
}

type RowProps = {
  entry: AttendanceEntry;
  trainingId: string;
  status: AttendanceStatus | null;
  pending: boolean;
  disabled: boolean;
  onlyExcused: boolean;
  showMemberReport: boolean;
  onSet: (entry: AttendanceEntry, status: AttendanceStatus) => void;
};

const STATUS_COLOR: Record<AttendanceStatus, string> = {
  PRESENT: colors.success,
  EXCUSED: colors.warning,
  ABSENT: colors.danger,
};

/** One member: name, "nicht übertragen" marker, three large status buttons and the history on demand. */
const MemberRow = memo(function MemberRow({ entry, trainingId, status, pending, disabled, onlyExcused, showMemberReport, onSet }: RowProps) {
  const { t } = useTranslation();
  const [showHistory, setShowHistory] = useState(false);
  return (
    <View style={styles.row} testID={`attendance-row-${entry.memberId}`}>
      <View style={styles.rowHead}>
        <View style={styles.rowName}>
          <Text style={styles.name}>
            {entry.displayName}
            {entry.birthYear ? <Text style={styles.year}>{` (${entry.birthYear})`}</Text> : null}
          </Text>
          {entry.recordedBy && !pending ? (
            <Text style={styles.recorded}>{t('attendance.recordedBy', { user: entry.recordedBy, at: formatDateTime(entry.updatedAt ?? entry.recordedAt) })}</Text>
          ) : null}
        </View>
        {pending ? <Badge tone="warning" label={t('attendance.notTransferred')} /> : null}
        <Pressable
          accessibilityRole="button"
          accessibilityLabel={t('attendance.historyFor', { name: entry.displayName })}
          onPress={() => setShowHistory((v) => !v)}
          style={styles.historyToggle}
          hitSlop={8}
        >
          <Text style={styles.historyToggleText}>{showHistory ? '▴' : '⋯'}</Text>
        </Pressable>
      </View>
      <View style={styles.segments}>
        {STATUSES.map((value) => {
          const selected = status === value;
          const blocked = disabled || (onlyExcused && value !== 'EXCUSED');
          return (
            <Pressable
              key={value}
              accessibilityRole="button"
              accessibilityLabel={t('attendance.setStatus', { name: entry.displayName, status: t(`attendance.status.${value}`) })}
              aria-selected={selected}
              aria-disabled={blocked}
              disabled={blocked}
              onPress={() => {
                if (!selected) onSet(entry, value);
              }}
              style={({ pressed }) => [
                styles.segment,
                selected && { backgroundColor: STATUS_COLOR[value], borderColor: STATUS_COLOR[value] },
                blocked && !selected && styles.segmentBlocked,
                pressed && styles.pressed,
              ]}
            >
              <Text style={[styles.segmentText, selected && styles.segmentTextSelected]}>{t(`attendance.status.${value}`)}</Text>
            </Pressable>
          );
        })}
      </View>
      {showHistory ? <History trainingId={trainingId} memberId={entry.memberId} showMemberReport={showMemberReport} /> : null}
    </View>
  );
});

/** Who set which status when ("wer hat geändert"). */
function History({ trainingId, memberId, showMemberReport }: { trainingId: string; memberId: string; showMemberReport: boolean }) {
  const { t } = useTranslation();
  const { data, error, loading, reload } = useLoad<HistoryEntry[]>(() => attendanceApi.history(trainingId, memberId), [trainingId, memberId]);
  const label = (status: AttendanceStatus | null) => (status ? t(`attendance.status.${status}`) : '–');
  return (
    <View style={styles.history}>
      {loading && !data ? <Loading /> : null}
      <ErrorBanner error={error} onRetry={reload} />
      {data && data.length === 0 ? <Text style={styles.recorded}>{t('attendance.noHistory')}</Text> : null}
      {data?.map((h, index) => (
        <Text key={`${h.changedAt}-${index}`} style={styles.recorded}>
          {t('attendance.historyLine', {
            at: formatDateTime(h.changedAt),
            user: h.userEmail ?? '–',
            from: label(h.oldStatus),
            to: label(h.newStatus),
            recorded: formatDateTime(h.recordedAt),
          })}
        </Text>
      ))}
      {showMemberReport ? (
        <Button label={t('attendance.memberReport')} variant="ghost" compact onPress={() => router.push(`/trainings/member-report/${memberId}`)} />
      ) : null}
    </View>
  );
}

function Trainers({
  list,
  canEdit,
  onChange,
  errorText,
}: {
  list: LoadedList;
  canEdit: boolean;
  onChange: (trainers: TrainerRef[]) => void;
  errorText: (error: unknown) => string;
}) {
  const { t } = useTranslation();
  const { me } = useSession();
  const [error, setError] = useState<unknown>(null);
  const { data: group } = useLoad(() => attendanceApi.group(list.groupId).catch(() => null), [list.groupId]);

  const candidates = useMemo(() => {
    const all = new Map<string, TrainerRef>();
    for (const trainer of [...(group?.group.trainers ?? []), ...list.trainers]) all.set(trainer.userId, trainer);
    if (me && !all.has(me.id)) all.set(me.id, { userId: me.id, email: me.email, displayName: me.displayName });
    return [...all.values()];
  }, [group, list.trainers, me]);

  const name = (trainer: TrainerRef) => trainer.displayName || trainer.email;
  const save = async (userIds: string[]) => {
    setError(null);
    try {
      onChange(await attendanceApi.setTrainers(list.trainingId, userIds));
    } catch (e) {
      setError(e);
    }
  };

  return (
    <Card title={t('attendance.trainers')}>
      {canEdit ? (
        <MultiChips
          options={candidates.map((c) => ({ value: c.userId, label: name(c) }))}
          values={list.trainers.map((tr) => tr.userId)}
          onChange={(values) => void save(values)}
          testID="attendance-trainers"
        />
      ) : (
        <Text style={styles.meta}>{list.trainers.length ? list.trainers.map(name).join(', ') : t('attendance.noTrainers')}</Text>
      )}
      {error ? <Text style={styles.error}>{errorText(error)}</Text> : null}
    </Card>
  );
}

function Guests({ list, canEdit, onChange }: { list: LoadedList; canEdit: boolean; onChange: (guests: LoadedList['guests']) => void }) {
  const { t } = useTranslation();
  const confirm = useConfirm();
  const [name, setName] = useState('');
  const [phone, setPhone] = useState('');
  const [error, setError] = useState<unknown>(null);
  const [saving, setSaving] = useState(false);
  const fieldErrors = error instanceof ApiError ? error.fieldErrors : {};

  const add = async () => {
    setError(null);
    setSaving(true);
    try {
      const guest = await attendanceApi.addGuest(list.trainingId, name.trim(), phone.trim());
      onChange([...list.guests, guest]);
      setName('');
      setPhone('');
    } catch (e) {
      setError(e);
    } finally {
      setSaving(false);
    }
  };

  const remove = async (guestId: string, guestName: string) => {
    if (!(await confirm(t('attendance.removeGuestConfirm', { name: guestName }), { danger: true, confirmLabel: t('common.delete') }))) return;
    setError(null);
    try {
      await attendanceApi.removeGuest(list.trainingId, guestId);
      onChange(list.guests.filter((g) => g.id !== guestId));
    } catch (e) {
      setError(e);
    }
  };

  return (
    <Card title={t('attendance.guests')}>
      <Text style={styles.recorded}>{t('attendance.guestsHint')}</Text>
      {list.guests.length === 0 ? <Text style={styles.meta}>{t('attendance.noGuests')}</Text> : null}
      {list.guests.map((guest) => (
        <ListItem
          key={guest.id}
          title={guest.name}
          subtitle={guest.phone}
          right={
            canEdit ? (
              <Button label={t('common.delete')} variant="ghost" compact accessibilityLabel={t('attendance.removeGuest', { name: guest.name })} onPress={() => remove(guest.id, guest.name)} />
            ) : undefined
          }
        />
      ))}
      {!fieldErrors.name ? <ErrorBanner error={error} /> : null}
      {canEdit ? (
        <View style={styles.guestForm}>
          <TextField label={t('attendance.guestName')} value={name} onChangeText={setName} error={fieldErrors.name} />
          <TextField label={t('attendance.guestPhone')} value={phone} onChangeText={setPhone} keyboardType="phone-pad" error={fieldErrors.phone} />
          <Button label={t('attendance.addGuest')} onPress={add} loading={saving} disabled={!name.trim()} testID="attendance-add-guest" />
        </View>
      ) : null}
    </Card>
  );
}

const styles = StyleSheet.create({
  heading: { fontSize: 20, fontWeight: '700', color: colors.text },
  meta: { fontSize: 14, color: colors.muted },
  list: { gap: spacing.sm },
  row: {
    backgroundColor: colors.surface,
    borderRadius: 10,
    borderWidth: 1,
    borderColor: colors.border,
    padding: spacing.md,
    gap: spacing.sm,
  },
  rowHead: { flexDirection: 'row', alignItems: 'center', gap: spacing.sm },
  rowName: { flex: 1, gap: 2 },
  name: { fontSize: 16, fontWeight: '600', color: colors.text },
  year: { fontWeight: '400', color: colors.muted },
  recorded: { fontSize: 12, color: colors.muted },
  historyToggle: { minWidth: 44, minHeight: 44, alignItems: 'center', justifyContent: 'center' },
  historyToggleText: { fontSize: 20, color: colors.primary },
  segments: { flexDirection: 'row', gap: spacing.xs },
  segment: {
    flex: 1,
    minHeight: 48,
    borderRadius: 8,
    borderWidth: 1,
    borderColor: colors.border,
    backgroundColor: colors.surface,
    alignItems: 'center',
    justifyContent: 'center',
    paddingHorizontal: spacing.xs,
  },
  segmentBlocked: { opacity: 0.4 },
  pressed: { opacity: 0.7 },
  segmentText: { fontSize: 14, fontWeight: '600', color: colors.text },
  segmentTextSelected: { color: colors.primaryText },
  history: { gap: spacing.xs, paddingTop: spacing.xs, borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: colors.border },
  banner: { borderRadius: 8, borderWidth: 1, padding: spacing.md, gap: spacing.xs },
  pendingBanner: { backgroundColor: '#FEF3E0', borderColor: colors.warning },
  rejectedBanner: { backgroundColor: '#FCE8E6', borderColor: colors.danger },
  bannerText: { fontSize: 15, fontWeight: '600', color: colors.text },
  bannerHint: { fontSize: 13, color: colors.text },
  error: { fontSize: 13, color: colors.danger },
  guestForm: { gap: spacing.sm },
});
