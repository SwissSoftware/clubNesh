import { router, Stack, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { Linking, StyleSheet, Text, View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { useSession } from '@/auth/session';
import { groupsApi } from '@/features/groups/api';
import { call, useSubmit } from '@/features/groups/util';
import { formatDate, today } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import { Button, Card, ChoiceChips, DateField, EmptyState, ErrorBanner, KeyValue, Loading, Row, Screen, SectionTitle, colors, spacing, useConfirm } from '@/ui';

const NONE = '-';

/** One member of a group as the trainer sees it: contacts and emergency contacts (tap to call), function, leaving. */
export default function GroupMemberScreen() {
  const { t } = useTranslation();
  const { id, membershipId } = useLocalSearchParams<{ id: string; membershipId: string }>();
  const { hasRole } = useSession();
  const confirm = useConfirm();
  const group = useLoad(() => groupsApi.get(id), [id]);
  const functions = useLoad(() => groupsApi.functions(), []);
  const [leaveDate, setLeaveDate] = useState<string | null>(today());
  const save = useSubmit();

  const member = group.data && [...group.data.leaders, ...group.data.participants].find((m) => m.membershipId === membershipId);
  if (!member) {
    return (
      <Screen>
        <ErrorBanner error={group.error} onRetry={group.reload} />
        {group.loading ? <Loading /> : <EmptyState text={t('common.errors.notFound')} />}
      </Screen>
    );
  }

  const setFunction = async (value: string) => {
    if (await save.run(() => groupsApi.setFunction(id, membershipId, value === NONE ? null : value))) await group.reload();
  };

  const remove = async () => {
    const message = t('groups.member.removeConfirm', { name: member.displayName, date: formatDate(leaveDate ?? today()) });
    if (!(await confirm(message, { danger: true, confirmLabel: t('groups.member.remove') }))) return;
    const done = await save.run(async () => {
      await groupsApi.removeMember(id, membershipId, leaveDate);
      return true;
    });
    if (done) router.back();
  };

  const phones = [
    { label: t('groups.member.mobile'), value: member.phoneMobile },
    { label: t('groups.member.phone'), value: member.phonePrivate },
  ].filter((p): p is { label: string; value: string } => !!p.value);

  return (
    <Screen>
      <Stack.Screen options={{ title: member.displayName }} />
      <ErrorBanner error={save.error} />
      <Card title={member.displayName}>
        {member.birthYear ? <KeyValue label={t('groups.member.birthYearLabel')} value={String(member.birthYear)} /> : null}
        <KeyValue label={t('groups.member.since')} value={formatDate(member.validFrom)} />
        {member.validTo ? <KeyValue label={t('groups.member.until')} value={formatDate(member.validTo)} /> : null}
        {phones.map((p) => (
          <CallRow key={p.label} label={p.label} phone={p.value} />
        ))}
        {member.email ? (
          <Row justify="space-between">
            <Text style={styles.label}>{t('groups.member.email')}</Text>
            <Button label={member.email} variant="ghost" compact onPress={() => Linking.openURL(`mailto:${member.email}`)} />
          </Row>
        ) : null}
      </Card>

      <SectionTitle>{t('groups.member.emergency')}</SectionTitle>
      <Card>
        {member.guardians.length === 0 && phones.length === 0 ? <EmptyState text={t('groups.member.noEmergency')} /> : null}
        {member.guardians.length === 0 && phones.length > 0 ? <Text style={styles.muted}>{t('groups.member.noGuardians')}</Text> : null}
        {member.guardians.map((g, i) => (
          <View key={i} style={styles.guardian}>
            <Text style={styles.guardianName}>{[g.name, g.relation ? `(${g.relation})` : null].filter(Boolean).join(' ')}</Text>
            {g.phone ? <CallRow label={t('groups.member.phone')} phone={g.phone} /> : null}
            {g.email ? <Text style={styles.muted}>{g.email}</Text> : null}
          </View>
        ))}
      </Card>

      {member.remarks || (member.customFields && Object.keys(member.customFields).length) ? (
        <Card title={t('groups.member.notes')}>
          {member.remarks ? <Text>{member.remarks}</Text> : null}
          {Object.entries(member.customFields ?? {}).map(([k, v]) => (
            <KeyValue key={k} label={k} value={v} />
          ))}
        </Card>
      ) : null}

      <Card title={t('groups.member.function')}>
        {functions.data ? (
          <ChoiceChips
            value={member.functionId ?? NONE}
            onChange={setFunction}
            options={[{ value: NONE, label: t('common.none') }, ...functions.data.map((f) => ({ value: f.id, label: f.name }))]}
          />
        ) : (
          <ErrorBanner error={functions.error} onRetry={functions.reload} />
        )}
      </Card>

      <Card title={t('groups.member.leave')}>
        <DateField label={t('groups.member.leaveDate')} value={leaveDate} onChange={setLeaveDate} error={save.fieldErrors.date} />
        <Text style={styles.muted}>{t('groups.member.leaveHint')}</Text>
        <Row>
          <Button label={t('groups.member.remove')} variant="danger" onPress={remove} loading={save.busy} testID="member-remove" />
        </Row>
      </Card>

      <Row>
        <Button label={t('groups.member.attendance')} variant="secondary" onPress={() => router.push(`/trainings/member-report/${member.memberId}`)} />
        {hasRole('ADMIN') ? (
          <Button label={t('groups.member.openMember')} variant="secondary" onPress={() => router.push(`/members/${member.memberId}`)} />
        ) : null}
      </Row>
    </Screen>
  );
}

function CallRow({ label, phone }: { label: string; phone: string }) {
  const { t } = useTranslation();
  return (
    <Row justify="space-between">
      <Text style={styles.label}>{`${label}: ${phone}`}</Text>
      <Button label={t('groups.member.call')} compact accessibilityLabel={t('groups.member.callLabel', { phone })} onPress={() => call(phone)} />
    </Row>
  );
}

const styles = StyleSheet.create({
  label: { fontSize: 15, color: colors.text, flexShrink: 1 },
  muted: { fontSize: 14, color: colors.muted },
  guardian: { gap: spacing.xs, paddingVertical: spacing.xs },
  guardianName: { fontSize: 16, fontWeight: '600', color: colors.text },
});
