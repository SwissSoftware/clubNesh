import { useState } from 'react';
import { Image, Platform, Pressable, StyleSheet, Text, TextInput, View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { ApiError } from '@/api/client';
import { BrandLogo, Button, Card, ErrorBanner, Loading, Notice, Row, Screen, SwitchRow, TextField, colors, spacing } from '@/ui';

import { publicEventsApi, usePublicEvent, type PublicShift, type SignupResult } from './api';
import { formatMoment, formatRange } from './time';
import { checkSignup, type Errors, type SignupField, type SignupFormValues } from './validation';

/** ClubNesh logo, club logo and club name above the public pages. */
export function PublicHeader({ clubName, logoUrl }: { clubName: string; logoUrl: string | null }) {
  return (
    <View style={styles.header}>
      <BrandLogo />
      {logoUrl ? (
        <Image source={{ uri: logoUrl }} style={styles.clubLogo} resizeMode="contain" accessibilityLabel={clubName} testID="club-logo" />
      ) : null}
      <Text style={styles.clubName} accessibilityRole="header">{clubName}</Text>
    </View>
  );
}

/** "Event not found" for drafts, unknown and replaced links alike. */
export function NotFound({ text }: { text: string }) {
  return (
    <Screen>
      <BrandLogo textFallback />
      <Notice text={text} tone="warning" />
    </Screen>
  );
}

const EMPTY: SignupFormValues = { firstName: '', lastName: '', email: '', phone: '', comment: '', consent: false, shiftIds: [] };

/**
 * Public page of an event without login (spec "Öffentlicher Link", "Selbsteintrag in Schichten"): shifts with free
 * places, the signup form with privacy notice, and the states after the deadline, when closed or cancelled.
 */
export default function PublicEventScreen({ token }: { token: string }) {
  const { t, i18n } = useTranslation();
  const { data: event, error, loading, reload } = usePublicEvent(token);
  const [values, setValues] = useState<SignupFormValues>(EMPTY);
  const [honeypot, setHoneypot] = useState('');
  const [errors, setErrors] = useState<Errors<SignupField>>({});
  const [conflict, setConflict] = useState<{ message: string; shiftIds: string[] } | null>(null);
  const [submitError, setSubmitError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState<{ result: SignupResult | undefined; email: string } | null>(null);

  if (loading && !event) return <Loading />;
  if (!event) {
    if (error instanceof ApiError && error.status === 404) return <NotFound text={t('events.public.notFound')} />;
    return <Screen><ErrorBanner error={error} onRetry={() => void reload()} /></Screen>;
  }

  const set = (patch: Partial<SignupFormValues>) => setValues((v) => ({ ...v, ...patch }));
  const message = (field: SignupField) =>
    errors[field] ? t(`events.errors.${errors[field]}`, { defaultValue: errors[field], max: 10 }) : null;
  const toggle = (shift: PublicShift) =>
    set({ shiftIds: values.shiftIds.includes(shift.id) ? values.shiftIds.filter((s) => s !== shift.id) : [...values.shiftIds, shift.id] });

  const submit = async () => {
    const found = checkSignup(values);
    setErrors(found);
    setConflict(null);
    setSubmitError(null);
    if (Object.keys(found).length) return;
    setBusy(true);
    try {
      const result = await publicEventsApi.signup(token, {
        firstName: values.firstName.trim(),
        lastName: values.lastName.trim(),
        email: values.email.trim(),
        phone: values.phone.trim(),
        comment: values.comment.trim() || null,
        consent: values.consent,
        shiftIds: values.shiftIds,
        website: honeypot,
      });
      setDone({ result, email: values.email.trim() });
      setValues(EMPTY);
      void reload();
    } catch (e) {
      if (e instanceof ApiError && e.status === 409) {
        const full = (e.properties.fullShiftIds as string[] | undefined) ?? [];
        const duplicate = (e.properties.duplicateShiftIds as string[] | undefined) ?? [];
        setConflict({ message: e.detail, shiftIds: [...full, ...duplicate] });
        // Full shifts can no longer be chosen; the numbers on the page are updated.
        set({ shiftIds: values.shiftIds.filter((s) => !full.includes(s)) });
        void reload();
      } else if (e instanceof ApiError && Object.keys(e.fieldErrors).length) {
        setErrors(e.fieldErrors as Errors<SignupField>);
      } else {
        setSubmitError(e);
      }
    } finally {
      setBusy(false);
    }
  };

  const logoUrl = event.hasLogo ? publicEventsApi.logoUrl(token) : null;
  const cancelled = event.status === 'CANCELLED';

  return (
    <Screen testID="public-event">
      <PublicHeader clubName={event.clubName} logoUrl={logoUrl} />
      <Card title={event.title}>
        <Text style={styles.when}>{formatRange(event.startsAt, event.endsAt, i18n.language)}</Text>
        {event.location ? <Text style={styles.muted}>{event.location}</Text> : null}
        {event.description ? <Text style={styles.text}>{event.description}</Text> : null}
        {event.signupDeadline && !cancelled ? (
          <Text style={styles.muted}>{t('events.public.deadline', { date: formatMoment(event.signupDeadline) })}</Text>
        ) : null}
      </Card>

      {cancelled ? <Notice text={t('events.public.cancelled')} tone="warning" /> : null}
      {!cancelled && !event.acceptsSignups ? <Notice text={t('events.public.closed')} tone="warning" /> : null}
      {done ? (
        <View testID="signup-done">
          <Notice
            tone="success"
            text={[
              t('events.public.thanks', { email: done.email }),
              ...(done.result?.shifts ?? []).map((s) => `• ${s.task}: ${formatRange(s.startsAt, s.endsAt, i18n.language)}`),
            ].join('\n')}
          />
        </View>
      ) : null}

      <Card title={t('events.public.shifts')}>
        {event.shifts.map((s) => {
          const selectable = event.acceptsSignups && s.open;
          const checked = values.shiftIds.includes(s.id);
          return (
            <Pressable
              key={s.id}
              accessibilityRole="checkbox"
              accessibilityState={{ checked, disabled: !selectable }}
              accessibilityLabel={`${s.task}, ${formatRange(s.startsAt, s.endsAt, i18n.language)}`}
              disabled={!selectable}
              onPress={() => toggle(s)}
              testID={`public-shift-${s.id}`}
              style={[styles.shift, checked && styles.shiftChecked, conflict?.shiftIds.includes(s.id) && styles.shiftConflict]}
            >
              {event.acceptsSignups ? <View style={[styles.box, checked && styles.boxChecked, !selectable && styles.boxDisabled]} /> : null}
              <View style={styles.shiftText}>
                <Text style={styles.task}>{s.task}</Text>
                <Text style={styles.muted}>{formatRange(s.startsAt, s.endsAt, i18n.language)}</Text>
                {s.description ? <Text style={styles.muted}>{s.description}</Text> : null}
              </View>
              <Text style={[styles.free, s.free === 0 && styles.full]}>
                {s.free === 0 ? t('events.public.full') : t('events.public.free', { free: s.free, needed: s.needed })}
              </Text>
            </Pressable>
          );
        })}
        {message('shiftIds') ? <Text style={styles.error}>{message('shiftIds')}</Text> : null}
      </Card>

      {event.acceptsSignups ? (
        <Card title={t('events.public.formTitle')} testID="signup-form">
          {conflict ? <Notice text={conflict.message} tone="warning" /> : null}
          <Row>
            <TextField label={t('events.signupForm.firstName')} value={values.firstName} onChangeText={(firstName) => set({ firstName })} error={message('firstName')} autoComplete="given-name" />
            <TextField label={t('events.signupForm.lastName')} value={values.lastName} onChangeText={(lastName) => set({ lastName })} error={message('lastName')} autoComplete="family-name" />
          </Row>
          <TextField
            label={t('events.signupForm.email')}
            value={values.email}
            onChangeText={(email) => set({ email })}
            error={message('email')}
            keyboardType="email-address"
            autoCapitalize="none"
            autoComplete="email"
          />
          <TextField label={t('events.signupForm.phone')} value={values.phone} onChangeText={(phone) => set({ phone })} error={message('phone')} keyboardType="phone-pad" autoComplete="tel" />
          <TextField label={t('events.signupForm.comment')} value={values.comment} onChangeText={(comment) => set({ comment })} multiline />
          {/* Honeypot: invisible for people and screen readers, bots fill it in. */}
          <View style={styles.honeypot} aria-hidden importantForAccessibility="no-hide-descendants" accessibilityElementsHidden>
            <TextInput value={honeypot} onChangeText={setHoneypot} testID="honeypot" tabIndex={-1} autoComplete="off" {...(Platform.OS === 'web' ? { name: 'website' } : {})} />
          </View>
          <Text style={styles.privacy}>{t('events.public.privacy', { club: event.clubName, days: event.retentionDays })}</Text>
          <SwitchRow label={t('events.public.consent')} value={values.consent} onChange={(consent) => set({ consent })} testID="consent" />
          {message('consent') ? <Text style={styles.error}>{message('consent')}</Text> : null}
          <ErrorBanner error={submitError} />
          <Button label={t('events.public.submit')} onPress={submit} loading={busy} testID="signup-submit" />
        </Card>
      ) : null}
    </Screen>
  );
}

const styles = StyleSheet.create({
  header: { alignItems: 'center', gap: spacing.sm },
  clubLogo: { width: 160, height: 64 },
  clubName: { fontSize: 18, fontWeight: '700', color: colors.text, textAlign: 'center' },
  when: { fontSize: 15, fontWeight: '600', color: colors.text },
  text: { fontSize: 14, color: colors.text },
  muted: { fontSize: 13, color: colors.muted },
  shift: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.md,
    padding: spacing.md,
    borderWidth: 1,
    borderColor: colors.border,
    borderRadius: 8,
  },
  shiftChecked: { borderColor: colors.primary, backgroundColor: colors.selected },
  shiftConflict: { borderColor: colors.warning },
  shiftText: { flex: 1, gap: 2 },
  task: { fontSize: 16, fontWeight: '600', color: colors.text },
  free: { fontSize: 13, fontWeight: '600', color: colors.success },
  full: { color: colors.danger },
  box: { width: 22, height: 22, borderRadius: 4, borderWidth: 2, borderColor: colors.primary },
  boxChecked: { backgroundColor: colors.primary },
  boxDisabled: { borderColor: colors.border },
  honeypot: { position: 'absolute', left: -10000, width: 1, height: 1, overflow: 'hidden', opacity: 0 },
  privacy: { fontSize: 13, color: colors.muted },
  error: { fontSize: 13, color: colors.danger },
});
