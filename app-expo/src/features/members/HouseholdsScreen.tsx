import { router } from 'expo-router';
import { useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { useSession } from '@/auth/session';
import { formatDate, formatDateTime } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import { Badge, Button, Card, EmptyState, ErrorBanner, Loading, Notice, Row, Screen, SectionTitle, colors, spacing, useConfirm } from '@/ui';

import { membersApi, type Household, type HouseholdOverview, type MemberRow } from './api';
import { MemberPicker } from './MemberPicker';

const address = (h: { street: string | null; postalCode: string | null; city: string | null }) =>
  [h.street, [h.postalCode, h.city].filter(Boolean).join(' ')].filter(Boolean).join(', ');

/** Household overview with suggestions and notices (spec "Haushalte automatisch erkennen" / "manuell pflegen"). */
export function HouseholdsScreen() {
  const { t } = useTranslation();
  const { hasRole } = useSession();
  const isAdmin = hasRole('ADMIN');
  const confirm = useConfirm();
  const overview = useLoad(() => membersApi.households(), []);
  const [busy, setBusy] = useState<string | null>(null);
  const [error, setError] = useState<unknown>(null);
  const [newMembers, setNewMembers] = useState<MemberRow[]>([]);

  /** Runs a change; most calls answer with the new overview. */
  const run = async (key: string, action: () => Promise<HouseholdOverview | void>) => {
    setBusy(key);
    setError(null);
    try {
      const result = await action();
      if (result) overview.setData(result);
      else await overview.reload();
    } catch (e) {
      setError(e);
    } finally {
      setBusy(null);
    }
  };

  const data = overview.data;
  return (
    <Screen
      title={t('members.households.title')}
      onRefresh={() => void overview.reload()}
      actions={
        isAdmin ? (
          <Button label={t('members.households.detect')} compact variant="secondary" loading={busy === 'detect'} onPress={() => run('detect', membersApi.detectHouseholds)} testID="household-detect" />
        ) : undefined
      }
    >
      <ErrorBanner error={overview.error} onRetry={() => void overview.reload()} />
      <ErrorBanner error={error} />
      {overview.loading && !data ? <Loading /> : null}

      {data?.notices.length ? (
        <>
          <SectionTitle>{t('members.households.notices')}</SectionTitle>
          {data.notices.map((n) => (
            <Card key={n.id}>
              <Text style={styles.text}>
                {t(`members.households.notice.${n.kind}`, { name: n.displayName, defaultValue: `${n.displayName}: ${n.kind}` })}
              </Text>
              <Text style={styles.muted}>{formatDateTime(n.createdAt)}</Text>
              <Row>
                <Button label={t('members.households.openMember')} variant="secondary" compact onPress={() => router.push(`/members/${n.memberId}`)} />
                {isAdmin ? (
                  <Button label={t('members.households.dismiss')} variant="ghost" compact loading={busy === n.id} onPress={() => run(n.id, () => membersApi.dismissNotice(n.id))} />
                ) : null}
              </Row>
            </Card>
          ))}
        </>
      ) : null}

      {data?.suggestions.length ? (
        <>
          <SectionTitle>{t('members.households.suggestions')}</SectionTitle>
          {data.suggestions.map((s) => (
            <Card key={s.id} testID={`suggestion-${s.id}`}>
              <Text style={styles.text}>{t('members.households.suggestionText', { a: s.memberA.displayName, b: s.memberB.displayName })}</Text>
              <Text style={styles.muted}>{address(s)}</Text>
              {isAdmin ? (
                <Row>
                  <Button label={t('members.households.confirm')} compact loading={busy === `c${s.id}`} onPress={() => run(`c${s.id}`, () => membersApi.confirmSuggestion(s.id))} />
                  <Button label={t('members.households.reject')} variant="secondary" compact loading={busy === `r${s.id}`} onPress={() => run(`r${s.id}`, () => membersApi.rejectSuggestion(s.id))} />
                </Row>
              ) : null}
            </Card>
          ))}
        </>
      ) : null}

      {data ? (
        <>
          <SectionTitle>{t('members.households.list', { count: data.households.length })}</SectionTitle>
          {data.households.length === 0 ? <EmptyState text={t('members.households.empty')} /> : null}
          {data.households.map((h) => (
            <HouseholdCard
              key={h.id}
              household={h}
              isAdmin={isAdmin}
              busy={busy}
              onRecipient={(memberId) => run(`p${memberId}`, () => membersApi.setRecipient(h.id, memberId))}
              onAdd={(memberId) => run(`a${h.id}`, () => membersApi.addToHousehold(h.id, memberId))}
              onRemove={async (memberId, name) => {
                if (await confirm(t('members.households.removeConfirm', { name }), { confirmLabel: t('members.households.remove') })) {
                  await run(`x${memberId}`, () => membersApi.removeFromHousehold(h.id, memberId));
                }
              }}
            />
          ))}
        </>
      ) : null}

      {isAdmin && data ? (
        <Card title={t('members.households.create')}>
          <Notice text={t('members.households.createHint')} />
          {newMembers.map((m) => (
            <Row key={m.id} justify="space-between">
              <Text style={styles.text}>{m.displayName}</Text>
              <Button label={t('members.households.remove')} variant="ghost" compact onPress={() => setNewMembers((list) => list.filter((x) => x.id !== m.id))} />
            </Row>
          ))}
          <MemberPicker label={t('members.households.pick')} exclude={newMembers.map((m) => m.id)} onPick={(m) => setNewMembers((list) => [...list, m])} />
          <Button
            label={t('common.create')}
            disabled={newMembers.length < 2}
            loading={busy === 'create'}
            onPress={() => run('create', async () => {
              const result = await membersApi.createHousehold(newMembers.map((m) => m.id));
              setNewMembers([]);
              return result;
            })}
          />
        </Card>
      ) : null}
    </Screen>
  );
}

type CardProps = {
  household: Household;
  isAdmin: boolean;
  busy: string | null;
  onRecipient: (memberId: string) => void;
  onAdd: (memberId: string) => void;
  onRemove: (memberId: string, name: string) => void;
};

function HouseholdCard({ household: h, isAdmin, busy, onRecipient, onAdd, onRemove }: CardProps) {
  const { t } = useTranslation();
  const [adding, setAdding] = useState(false);
  const suggested = h.suggestedRecipientId ? h.members.find((m) => m.id === h.suggestedRecipientId) : undefined;
  // Older backends do not send recipientHasEmail: no hint then.
  const noEmailAtAll = h.recipientHasEmail === false && !h.members.some((m) => m.email?.trim());
  return (
    <Card testID={`household-${h.id}`}>
      <Text style={styles.title}>{address(h) || t('members.households.noAddress')}</Text>
      {h.recipientHasEmail === false ? (
        <View style={styles.emailHint} testID={`household-email-${h.id}`}>
          <Badge
            label={
              noEmailAtAll
                ? t('members.households.noEmail')
                : suggested
                  ? t('members.households.recipientNoEmailSuggest', { name: suggested.displayName })
                  : t('members.households.recipientNoEmail')
            }
            tone="warning"
          />
          {isAdmin && suggested ? (
            <Button
              label={t('members.households.useSuggested', { name: suggested.displayName })}
              compact
              loading={busy === `p${suggested.id}`}
              onPress={() => onRecipient(suggested.id)}
            />
          ) : null}
        </View>
      ) : null}
      {h.members.map((m) => {
        const recipient = m.id === h.recipientId;
        return (
          <View key={m.id} style={styles.member}>
            <Row justify="space-between">
              <Text style={styles.text} onPress={() => router.push(`/members/${m.id}`)} accessibilityRole="link">
                {m.displayName}
                {m.birthDate ? ` (${formatDate(m.birthDate)})` : ''}
              </Text>
              <Row>
                {recipient ? (
                  <Badge label={h.recipientChosen ? t('members.households.recipient') : t('members.households.recipientAuto')} tone="success" />
                ) : null}
                {m.manual ? <Badge label={t('members.households.manual')} /> : null}
              </Row>
            </Row>
            {isAdmin ? (
              <Row>
                {!recipient || !h.recipientChosen ? (
                  <Button label={t('members.households.makeRecipient')} variant="secondary" compact loading={busy === `p${m.id}`} onPress={() => onRecipient(m.id)} />
                ) : null}
                <Button label={t('members.households.remove')} variant="ghost" compact loading={busy === `x${m.id}`} onPress={() => onRemove(m.id, m.displayName)} />
              </Row>
            ) : null}
          </View>
        );
      })}
      {isAdmin ? (
        adding ? (
          <MemberPicker
            label={t('members.households.add')}
            exclude={h.members.map((m) => m.id)}
            onPick={(m) => {
              setAdding(false);
              onAdd(m.id);
            }}
          />
        ) : (
          <Button label={t('members.households.add')} variant="ghost" compact loading={busy === `a${h.id}`} onPress={() => setAdding(true)} />
        )
      ) : null}
    </Card>
  );
}

const styles = StyleSheet.create({
  title: { fontSize: 16, fontWeight: '700', color: colors.text },
  text: { fontSize: 15, color: colors.text, flexShrink: 1 },
  muted: { fontSize: 13, color: colors.muted },
  emailHint: { flexDirection: 'row', flexWrap: 'wrap', alignItems: 'center', gap: spacing.sm },
  member: { gap: spacing.xs, paddingVertical: spacing.xs, borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: colors.border },
});
