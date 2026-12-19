import { router } from 'expo-router';
import { useState, type ReactNode } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { downloadFile } from '@/api/files';
import { Badge, Button, Card, EmptyState, ErrorBanner, KeyValue, ListItem, Loading, Notice, Row, Screen, SectionTitle, SwitchRow, colors, spacing, useConfirm } from '@/ui';

import { eventsApi, useEvent, type EventDetail, type EventStatus, type Shift, type Signup } from './api';
import { EventForm } from './EventForm';
import { fullName, STATUS_TONE } from './labels';
import { copyOrShare } from './share';
import { AdminSignupForm, ShiftForm } from './ShiftForms';
import { formatMoment, formatRange, toZurich } from './time';
import { isUnderstaffed } from './validation';

/**
 * One event for the admin: details, status, public link, shifts with occupancy and helpers, entries by hand and the
 * CSV export (spec event-staffing).
 */
export default function EventDetailScreen({ id }: { id: string }) {
  const { t, i18n } = useTranslation();
  const confirm = useConfirm();
  const { data: event, error, loading, reload, setData } = useEvent(id);
  const [editing, setEditing] = useState(false);
  const [editShift, setEditShift] = useState<string | null>(null);
  const [addTo, setAddTo] = useState<string | null>(null);
  const [notify, setNotify] = useState(true);
  const [actionError, setActionError] = useState<unknown>(null);
  const [copied, setCopied] = useState(false);

  if (loading && !event) return <Loading />;
  if (!event) return <Screen><ErrorBanner error={error} onRetry={() => void reload()} /></Screen>;

  /** Runs a change; shows its error and reloads the event if it fails. */
  const run = async (action: () => Promise<EventDetail | unknown>) => {
    setActionError(null);
    try {
      const result = await action();
      if (result && typeof result === 'object' && 'shifts' in result) setData(result as EventDetail);
      else await reload();
    } catch (e) {
      setActionError(e);
      await reload();
    }
  };

  const changeStatus = async (status: EventStatus) => {
    if (status === 'CANCELLED') {
      const ok = await confirm(t('events.detail.cancelConfirm', { count: event.taken }), {
        title: t('events.detail.cancel'),
        confirmLabel: t('events.detail.cancel'),
        danger: true,
      });
      if (!ok) return;
    }
    await run(() => eventsApi.setStatus(event.id, status));
  };

  const remove = async () => {
    const ok = await confirm(t('events.detail.deleteConfirm', { title: event.title }), { danger: true, confirmLabel: t('common.delete') });
    if (!ok) return;
    try {
      await eventsApi.remove(event.id);
      router.replace('/events');
    } catch (e) {
      setActionError(e);
    }
  };

  const renewLink = async () => {
    const ok = await confirm(t('events.link.renewConfirm'), { confirmLabel: t('events.link.renew') });
    if (ok) await run(() => eventsApi.renewLink(event.id));
  };

  const removeShift = async (shift: Shift) => {
    const message = shift.taken
      ? t(notify ? 'events.shift.deleteOccupiedConfirm' : 'events.shift.deleteOccupiedSilentConfirm', { task: shift.task, count: shift.taken })
      : t('events.shift.deleteConfirm', { task: shift.task });
    const ok = await confirm(message, { danger: true, confirmLabel: t('common.delete') });
    if (ok) await run(() => eventsApi.removeShift(event.id, shift.id, notify));
  };

  const removeSignup = async (signup: Signup) => {
    const name = fullName(signup.firstName, signup.lastName) || t('events.signup.anonymous');
    const message = t(notify && signup.email ? 'events.signup.removeConfirmMail' : 'events.signup.removeConfirm', { name });
    const ok = await confirm(message, { danger: true, confirmLabel: t('events.signup.remove') });
    if (ok) await run(() => eventsApi.removeSignup(event.id, signup.id, notify));
  };

  const move = async (index: number, delta: number) => {
    const ids = event.shifts.map((s) => s.id);
    const [moved] = ids.splice(index, 1);
    ids.splice(index + delta, 0, moved);
    await run(() => eventsApi.reorderShifts(event.id, ids));
  };

  const copy = async () => {
    setCopied(await copyOrShare(event.publicUrl));
  };

  const cancelled = event.status === 'CANCELLED';
  const statusActions: { status: EventStatus; label: string }[] = [];
  if (event.status === 'DRAFT') statusActions.push({ status: 'PUBLISHED', label: t('events.detail.publish') });
  if (event.status === 'PUBLISHED') statusActions.push({ status: 'CLOSED', label: t('events.detail.close') });
  if (event.status === 'CLOSED') statusActions.push({ status: 'PUBLISHED', label: t('events.detail.reopen') });
  if (event.status === 'PUBLISHED' || event.status === 'CLOSED') statusActions.push({ status: 'DRAFT', label: t('events.detail.toDraft') });

  return (
    <Screen refreshing={loading} onRefresh={() => void reload()}>
      <ErrorBanner error={actionError} />
      {editing ? (
        <EventForm
          event={event}
          onCancel={() => setEditing(false)}
          onSave={async (input) => {
            setData(await eventsApi.update(event.id, input));
            setEditing(false);
          }}
        />
      ) : (
        <Card title={event.title} testID="event-header">
          <Row>
            <Badge label={t(`events.status.${event.status}`)} tone={STATUS_TONE[event.status]} />
            <Badge
              label={t('events.occupancy', { taken: event.taken, needed: event.needed })}
              tone={event.taken < event.needed ? 'warning' : 'success'}
            />
          </Row>
          <KeyValue label={t('events.detail.when')} value={formatRange(event.startsAt, event.endsAt, i18n.language)} />
          {event.location ? <KeyValue label={t('events.form.location')} value={event.location} /> : null}
          <KeyValue
            label={t('events.detail.deadline')}
            value={event.signupDeadline ? formatMoment(event.signupDeadline) : t('events.detail.noDeadline')}
          />
          {event.description ? <Text style={styles.description}>{event.description}</Text> : null}
          {event.purgedAt ? <Notice text={t('events.detail.purged', { date: formatMoment(event.purgedAt) })} /> : null}
          <Row>
            {cancelled ? null : statusActions.map((a) => (
              <Button key={a.status} label={a.label} compact onPress={() => changeStatus(a.status)} testID={`status-${a.status}`} />
            ))}
            {cancelled ? null : (
              <Button label={t('events.detail.cancel')} variant="secondary" compact onPress={() => changeStatus('CANCELLED')} testID="status-CANCELLED" />
            )}
            <Button label={t('common.edit')} variant="secondary" compact onPress={() => setEditing(true)} />
            <Button label={t('common.delete')} variant="danger" compact onPress={remove} testID="event-delete" />
          </Row>
        </Card>
      )}

      <Card title={t('events.link.title')} testID="event-link">
        <Text selectable style={styles.link}>{event.publicUrl}</Text>
        {event.status === 'DRAFT' ? <Notice text={t('events.link.draftHint')} tone="warning" /> : null}
        {copied ? <Notice text={t('events.link.copied')} tone="success" /> : null}
        <Row>
          <Button label={t('events.link.copy')} compact onPress={copy} testID="link-copy" />
          <Button label={t('events.link.renew')} variant="secondary" compact onPress={renewLink} testID="link-renew" />
        </Row>
      </Card>

      <Row justify="space-between">
        <SectionTitle>{t('events.shift.sectionTitle')}</SectionTitle>
        <Button
          label={t('events.detail.exportCsv')}
          variant="secondary"
          compact
          onPress={() => run(() => downloadFile(eventsApi.csvPath(event.id), `Helfer-${event.title.replace(/[^\p{L}\p{N}]+/gu, '-')}.csv`))}
          testID="event-csv"
        />
      </Row>
      <SwitchRow label={t('events.detail.notify')} value={notify} onChange={setNotify} testID="event-notify" />
      {!event.shifts.length ? <EmptyState text={t('events.shift.empty')} /> : null}
      {event.shifts.map((shift, index) =>
        editShift === shift.id ? (
          <ShiftForm
            key={shift.id}
            shift={shift}
            defaultDate={toZurich(event.startsAt).date}
            onCancel={() => setEditShift(null)}
            onSave={async (input) => {
              await eventsApi.updateShift(event.id, shift.id, input);
              setEditShift(null);
              await reload();
            }}
          />
        ) : (
          <ShiftCard
            key={shift.id}
            shift={shift}
            first={index === 0}
            last={index === event.shifts.length - 1}
            onUp={() => move(index, -1)}
            onDown={() => move(index, 1)}
            onEdit={() => setEditShift(shift.id)}
            onDelete={() => removeShift(shift)}
            onAdd={() => setAddTo(addTo === shift.id ? null : shift.id)}
            onRemoveSignup={removeSignup}
            adding={addTo === shift.id}
            addForm={
              <AdminSignupForm
                onCancel={() => setAddTo(null)}
                onSave={async (input) => {
                  setData(await eventsApi.addSignup(event.id, shift.id, input));
                  setAddTo(null);
                }}
              />
            }
          />
        ),
      )}
      <ShiftForm
        defaultDate={toZurich(event.startsAt).date}
        onSave={async (input) => {
          await eventsApi.createShift(event.id, input);
          await reload();
        }}
      />
    </Screen>
  );
}

type ShiftCardProps = {
  shift: Shift;
  first: boolean;
  last: boolean;
  adding: boolean;
  addForm: ReactNode;
  onUp: () => void;
  onDown: () => void;
  onEdit: () => void;
  onDelete: () => void;
  onAdd: () => void;
  onRemoveSignup: (signup: Signup) => void;
};

/** A shift with occupancy; under-staffed shifts are highlighted (spec "Unterbesetzte Schicht erkennen"). */
export function ShiftCard({ shift, first, last, adding, addForm, onUp, onDown, onEdit, onDelete, onAdd, onRemoveSignup }: ShiftCardProps) {
  const { t, i18n } = useTranslation();
  const understaffed = isUnderstaffed(shift);
  return (
    <View style={[styles.shift, understaffed && styles.understaffed]} testID={`shift-${shift.id}`}>
      <Row justify="space-between">
        <View style={styles.shiftTitle}>
          <Text style={styles.task}>{shift.task}</Text>
          <Text style={styles.muted}>{formatRange(shift.startsAt, shift.endsAt, i18n.language)}</Text>
          {shift.description ? <Text style={styles.muted}>{shift.description}</Text> : null}
        </View>
        <Row>
          <Badge label={t('events.occupancy', { taken: shift.taken, needed: shift.needed })} tone={understaffed ? 'warning' : 'success'} />
          {understaffed ? <Badge label={t('events.shift.understaffed')} tone="warning" /> : null}
        </Row>
      </Row>
      {understaffed ? <Text style={styles.understaffedText} testID={`understaffed-${shift.id}`}>{t('events.shift.missing', { count: shift.needed - shift.taken })}</Text> : null}
      {shift.signups.map((s) => (
        <ListItem
          key={s.id}
          testID={`signup-${s.id}`}
          title={fullName(s.firstName, s.lastName) || t('events.signup.anonymous')}
          subtitle={[s.email, s.phone, s.comment, t('events.signup.at', { date: formatMoment(s.createdAt) })].filter(Boolean).join(' · ')}
          right={
            <Row>
              {s.memberName ? (
                <Badge label={t(s.memberMatch === 'GUARDIAN' ? 'events.signup.guardianOf' : 'events.signup.member', { name: s.memberName })} tone="info" />
              ) : null}
              {s.source === 'ADMIN' ? <Badge label={t('events.signup.byAdmin')} /> : null}
              <Button label={t('events.signup.remove')} variant="ghost" compact onPress={() => onRemoveSignup(s)} testID={`signup-remove-${s.id}`} />
            </Row>
          }
        />
      ))}
      {adding ? addForm : null}
      <Row>
        <Button label={t('events.manual.add')} variant="secondary" compact onPress={onAdd} disabled={shift.taken >= shift.needed} testID={`shift-add-signup-${shift.id}`} />
        <Button label={t('common.edit')} variant="ghost" compact onPress={onEdit} />
        <Button label="↑" accessibilityLabel={t('events.shift.up')} variant="ghost" compact onPress={onUp} disabled={first} />
        <Button label="↓" accessibilityLabel={t('events.shift.down')} variant="ghost" compact onPress={onDown} disabled={last} />
        <Button label={t('common.delete')} variant="ghost" compact onPress={onDelete} testID={`shift-delete-${shift.id}`} />
      </Row>
    </View>
  );
}

const styles = StyleSheet.create({
  description: { color: colors.text, fontSize: 14 },
  link: { color: colors.primary, fontSize: 14 },
  shift: {
    backgroundColor: colors.surface,
    borderRadius: 10,
    borderWidth: 1,
    borderColor: colors.border,
    borderLeftWidth: 4,
    borderLeftColor: colors.accent,
    padding: spacing.md,
    gap: spacing.sm,
  },
  understaffed: { borderLeftColor: colors.warning, backgroundColor: '#FFFBF3' },
  understaffedText: { color: colors.warning, fontSize: 13, fontWeight: '600' },
  shiftTitle: { flex: 1, gap: 2, minWidth: 180 },
  task: { fontSize: 16, fontWeight: '700', color: colors.text },
  muted: { color: colors.muted, fontSize: 13 },
});
