import { router } from 'expo-router';
import { useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { addDays, formatDate, formatTime, today } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import { Badge, Button, Card, DateField, EmptyState, ErrorBanner, Loading, Row, SectionTitle, TextField, colors, spacing } from '@/ui';

import { trainingsApi, type Training, type TrainingInput } from './api';
import { useWeekday } from './labels';
import { timeRange } from './StartPage';
import { TimeField } from './TimeField';
import { blankToNull, useSubmit } from './util';

const DEFAULT_DAYS = 28;

/** Single trainings of a group in a period: cancel, take place again, move, add an extra training. */
export function TrainingsSection({ groupId, editable, version }: { groupId: string; editable: boolean; version: number }) {
  const { t } = useTranslation();
  const [from, setFrom] = useState<string | null>(today());
  const [to, setTo] = useState<string | null>(addDays(today(), DEFAULT_DAYS - 1));
  const [adding, setAdding] = useState(false);
  const [open, setOpen] = useState<string | null>(null);
  const { data, error, loading, reload, setData } = useLoad(
    () => (from && to ? trainingsApi.list(groupId, from, to) : Promise.resolve([])),
    [groupId, from, to, version],
  );

  const replace = (training: Training) => {
    const list = (data ?? []).map((tr) => (tr.id === training.id ? training : tr));
    setData(list.sort((a, b) => (a.date + a.startTime).localeCompare(b.date + b.startTime)));
  };

  return (
    <>
      <Row justify="space-between">
        <SectionTitle>{t('groups.training.title')}</SectionTitle>
        {editable && !adding ? <Button label={t('groups.training.add')} compact onPress={() => setAdding(true)} testID="training-add" /> : null}
      </Row>
      {adding ? (
        <TrainingForm
          title={t('groups.training.add')}
          onCancel={() => setAdding(false)}
          onSave={async (input) => {
            await trainingsApi.create(groupId, input);
            setAdding(false);
            await reload();
          }}
        />
      ) : null}
      <View style={styles.pair}>
        <View style={styles.half}>
          <DateField label={t('groups.training.from')} value={from} onChange={setFrom} />
        </View>
        <View style={styles.half}>
          <DateField label={t('groups.training.to')} value={to} onChange={setTo} />
        </View>
      </View>
      <ErrorBanner error={error} onRetry={reload} />
      {loading && !data ? <Loading /> : null}
      {data && !data.length ? <EmptyState text={t('groups.training.empty')} /> : null}
      {data?.length ? (
        <Card>
          {data.map((tr) => (
            <TrainingItem
              key={tr.id}
              training={tr}
              editable={editable}
              open={open === tr.id}
              onToggle={() => setOpen(open === tr.id ? null : tr.id)}
              onChanged={(changed) => {
                replace(changed);
                setOpen(null);
              }}
            />
          ))}
        </Card>
      ) : null}
    </>
  );
}

type ItemProps = { training: Training; editable: boolean; open: boolean; onToggle: () => void; onChanged: (training: Training) => void };

function TrainingItem({ training, editable, open, onToggle, onChanged }: ItemProps) {
  const { t } = useTranslation();
  const weekday = useWeekday();
  const [mode, setMode] = useState<'cancel' | 'move' | null>(null);
  const [reason, setReason] = useState('');
  const submit = useSubmit();
  const title = `${weekday(training.date)}, ${formatDate(training.date)} · ${timeRange(training)}`;

  const done = (changed: Training | undefined) => {
    if (!changed) return;
    setMode(null);
    setReason('');
    onChanged(changed);
  };

  return (
    <View style={styles.item} testID={`training-${training.id}`}>
      <Pressable accessibilityRole="button" accessibilityLabel={title} onPress={onToggle} style={styles.itemHead}>
        <View style={styles.itemText}>
          <Text style={[styles.title, training.cancelled && styles.struck]}>{title}</Text>
          {training.location ? <Text style={styles.subtitle}>{training.location}</Text> : null}
          {training.cancelled && training.cancelReason ? <Text style={styles.reason}>{training.cancelReason}</Text> : null}
        </View>
        {training.cancelled ? <Badge label={t('groups.training.cancelled')} tone="danger" /> : null}
      </Pressable>
      {open ? (
        <View style={styles.actions}>
          <ErrorBanner error={submit.error} />
          <Row>
            {!training.cancelled ? (
              <Button label={t('groups.training.attendance')} compact onPress={() => router.push(`/trainings/${training.id}`)} />
            ) : null}
            {editable && !training.cancelled ? (
              <Button label={t('groups.training.cancel')} variant="secondary" compact onPress={() => setMode('cancel')} testID="training-cancel" />
            ) : null}
            {editable && training.cancelled ? (
              <Button
                label={t('groups.training.uncancel')}
                variant="secondary"
                compact
                loading={submit.busy}
                onPress={async () => done(await submit.run(() => trainingsApi.uncancel(training.id)))}
              />
            ) : null}
            {editable ? <Button label={t('groups.training.move')} variant="secondary" compact onPress={() => setMode('move')} /> : null}
          </Row>
          {mode === 'cancel' ? (
            <>
              <TextField
                label={t('groups.training.reason')}
                value={reason}
                onChangeText={setReason}
                placeholder={t('groups.training.reasonPlaceholder')}
                error={submit.fieldErrors.reason}
              />
              <Row justify="flex-end">
                <Button label={t('common.cancel')} variant="ghost" compact onPress={() => setMode(null)} />
                <Button
                  label={t('groups.training.cancelConfirm')}
                  variant="danger"
                  compact
                  loading={submit.busy}
                  testID="training-cancel-confirm"
                  onPress={async () => done(await submit.run(() => trainingsApi.cancel(training.id, reason.trim())))}
                />
              </Row>
            </>
          ) : null}
          {mode === 'move' ? (
            <TrainingForm
              title={t('groups.training.move')}
              training={training}
              onCancel={() => setMode(null)}
              onSave={async (input) => done(await trainingsApi.update(training.id, input))}
            />
          ) : null}
        </View>
      ) : null}
    </View>
  );
}

type FormProps = { title: string; training?: Training; onSave: (input: TrainingInput) => Promise<unknown>; onCancel: () => void };

function TrainingForm({ title, training, onSave, onCancel }: FormProps) {
  const { t } = useTranslation();
  const [date, setDate] = useState<string | null>(training?.date ?? null);
  const [start, setStart] = useState<string | null>(training ? formatTime(training.startTime) : null);
  const [end, setEnd] = useState<string | null>(training ? formatTime(training.endTime) : null);
  const [location, setLocation] = useState(training?.location ?? '');
  const submit = useSubmit();
  const errors = submit.fieldErrors;
  return (
    <Card title={title}>
      <ErrorBanner error={submit.error} />
      <DateField label={t('groups.training.date')} value={date} onChange={setDate} error={errors.date} />
      <View style={styles.pair}>
        <View style={styles.half}>
          <TimeField label={t('groups.training.start')} value={start} onChange={setStart} error={errors.startTime} />
        </View>
        <View style={styles.half}>
          <TimeField label={t('groups.training.end')} value={end} onChange={setEnd} error={errors.endTime} />
        </View>
      </View>
      <TextField label={t('groups.training.location')} value={location} onChangeText={setLocation} hint={t('groups.training.locationHint')} />
      <Row justify="flex-end">
        <Button label={t('common.cancel')} variant="secondary" onPress={onCancel} />
        <Button
          label={t('common.save')}
          loading={submit.busy}
          onPress={() => submit.run(() => onSave({ date, startTime: start, endTime: end, location: blankToNull(location) }))}
        />
      </Row>
    </Card>
  );
}

const styles = StyleSheet.create({
  item: { borderBottomWidth: StyleSheet.hairlineWidth, borderBottomColor: colors.border, paddingVertical: spacing.xs },
  itemHead: { flexDirection: 'row', alignItems: 'center', gap: spacing.md, minHeight: 48 },
  itemText: { flex: 1, gap: 2 },
  title: { fontSize: 16, color: colors.text },
  struck: { textDecorationLine: 'line-through', color: colors.muted },
  subtitle: { fontSize: 13, color: colors.muted },
  reason: { fontSize: 13, color: colors.danger },
  actions: { gap: spacing.sm, paddingBottom: spacing.sm },
  pair: { flexDirection: 'row', flexWrap: 'wrap', gap: spacing.md },
  half: { flexGrow: 1, flexBasis: 140 },
});
