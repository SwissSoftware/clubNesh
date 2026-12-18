import { useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { formatDate, formatTime, today } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import { Button, Card, ChoiceChips, DateField, EmptyState, ErrorBanner, ListItem, Loading, Notice, Row, SectionTitle, TextField, colors, spacing, useConfirm } from '@/ui';

import { trainingsApi, type Series, type SeriesInput } from './api';
import { useWeekdayOptions } from './labels';
import { TimeField } from './TimeField';
import { blankToNull, useSubmit } from './util';

/** Recurring training times of a group; the server creates the single trainings from them. */
export function SeriesSection({ groupId, editable, onChanged }: { groupId: string; editable: boolean; onChanged: () => void }) {
  const { t } = useTranslation();
  const confirm = useConfirm();
  const { data, error, loading, reload } = useLoad(() => trainingsApi.series(groupId), [groupId]);
  const [editing, setEditing] = useState<Series | 'new' | null>(null);
  const removal = useSubmit();

  const changed = async () => {
    setEditing(null);
    await reload();
    onChanged();
  };

  const remove = async (s: Series) => {
    if (!(await confirm(t('groups.series.deleteConfirm'), { danger: true, confirmLabel: t('groups.series.delete') }))) return;
    await removal.run(() => trainingsApi.deleteSeries(s.id));
    await changed();
  };

  return (
    <>
      <Row justify="space-between">
        <SectionTitle>{t('groups.series.title')}</SectionTitle>
        {editable && editing === null ? <Button label={t('groups.series.new')} compact onPress={() => setEditing('new')} testID="series-new" /> : null}
      </Row>
      <ErrorBanner error={error ?? removal.error} onRetry={error ? reload : undefined} />
      {editing === 'new' ? <SeriesForm groupId={groupId} onDone={changed} onCancel={() => setEditing(null)} /> : null}
      {loading && !data ? <Loading /> : null}
      {data && !data.length ? <EmptyState text={t('groups.series.empty')} /> : null}
      {data?.length ? (
        <Card>
          {data.map((s) =>
            editing !== 'new' && editing?.id === s.id ? (
              <SeriesForm key={s.id} groupId={groupId} series={s} onDone={changed} onCancel={() => setEditing(null)} />
            ) : (
              <View key={s.id} style={styles.series}>
                <ListItem
                  title={`${t(`groups.weekdays.${s.weekday}`)} ${formatTime(s.startTime)}–${formatTime(s.endTime)}`}
                  subtitle={[s.location, `${formatDate(s.validFrom)} – ${formatDate(s.validTo)}`].filter(Boolean).join(' · ')}
                />
                {editable ? (
                  <Row>
                    <Button label={t('groups.series.change')} variant="secondary" compact onPress={() => setEditing(s)} />
                    <Button label={t('groups.series.delete')} variant="ghost" compact onPress={() => remove(s)} />
                  </Row>
                ) : null}
              </View>
            ),
          )}
        </Card>
      ) : null}
    </>
  );
}

type FormProps = { groupId: string; series?: Series; onDone: () => void; onCancel: () => void };

function SeriesForm({ groupId, series, onDone, onCancel }: FormProps) {
  const { t } = useTranslation();
  const weekdays = useWeekdayOptions();
  const [weekday, setWeekday] = useState<string | null>(series ? String(series.weekday) : null);
  const [start, setStart] = useState<string | null>(series ? formatTime(series.startTime) : null);
  const [end, setEnd] = useState<string | null>(series ? formatTime(series.endTime) : null);
  const [location, setLocation] = useState(series?.location ?? '');
  const [validFrom, setValidFrom] = useState<string | null>(series?.validFrom ?? today());
  const [validTo, setValidTo] = useState<string | null>(series?.validTo ?? null);
  const [from, setFrom] = useState<string | null>(today());
  const submit = useSubmit();
  const errors = submit.fieldErrors;

  const save = async () => {
    const input: SeriesInput = {
      weekday: weekday ? Number(weekday) : null,
      startTime: start,
      endTime: end,
      location: blankToNull(location),
      validFrom,
      validTo,
    };
    const saved = await submit.run(() => (series ? trainingsApi.changeSeries(series.id, from, input) : trainingsApi.createSeries(groupId, input)));
    if (saved) onDone();
  };

  return (
    <Card title={series ? t('groups.series.changeTitle') : t('groups.series.new')}>
      <ErrorBanner error={submit.error} />
      <ChoiceChips label={t('groups.series.weekday')} options={weekdays} value={weekday} onChange={setWeekday} />
      {errors.weekday ? <Text style={styles.error}>{errors.weekday}</Text> : null}
      <View style={styles.pair}>
        <View style={styles.half}>
          <TimeField label={t('groups.training.start')} value={start} onChange={setStart} error={errors.startTime} />
        </View>
        <View style={styles.half}>
          <TimeField label={t('groups.training.end')} value={end} onChange={setEnd} error={errors.endTime} />
        </View>
      </View>
      <TextField label={t('groups.training.location')} value={location} onChangeText={setLocation} hint={t('groups.training.locationHint')} />
      <View style={styles.pair}>
        <View style={styles.half}>
          <DateField label={t('groups.series.validFrom')} value={validFrom} onChange={setValidFrom} error={errors.validFrom} />
        </View>
        <View style={styles.half}>
          <DateField label={t('groups.series.validTo')} value={validTo} onChange={setValidTo} error={errors.validTo} />
        </View>
      </View>
      {series ? (
        <>
          <DateField label={t('groups.series.changeFrom')} value={from} onChange={setFrom} />
          <Notice text={t('groups.series.changeHint')} />
        </>
      ) : (
        <Notice text={t('groups.series.closuresHint')} />
      )}
      <Row justify="flex-end">
        <Button label={t('common.cancel')} variant="secondary" onPress={onCancel} />
        <Button label={t('common.save')} onPress={save} loading={submit.busy} testID="series-save" />
      </Row>
    </Card>
  );
}

const styles = StyleSheet.create({
  series: { gap: spacing.xs, paddingBottom: spacing.sm },
  pair: { flexDirection: 'row', flexWrap: 'wrap', gap: spacing.md },
  error: { fontSize: 13, color: colors.danger },
  half: { flexGrow: 1, flexBasis: 140 },
});
