import { router } from 'expo-router';
import { StyleSheet, View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { useSession } from '@/auth/session';
import { useLoad } from '@/lib/useLoad';
import { useReloadOnFocus } from '@/lib/useReloadOnFocus';
import { Badge, Button, Card, EmptyState, ErrorBanner, ListItem, Loading, Notice, Screen, spacing } from '@/ui';

import { accountsApi, type PaymentAccount } from './accountsApi';

/** `CH44 3199 9123 0008 8901 2`: IBAN in groups of four. */
export function formatIban(iban: string): string {
  return iban.replace(/\s/g, '').replace(/(.{4})/g, '$1 ').trim();
}

/** `/club/accounts`: the club's payment accounts (spec club-tenancy, "Zahlungskonten"); the admin edits, the treasurer reads. */
export default function AccountsScreen() {
  const { t } = useTranslation();
  const { hasRole } = useSession();
  const canEdit = hasRole('ADMIN');
  const { data, error, loading, reload } = useLoad(() => accountsApi.list(), []);
  // After saving or deleting in the form, the list shows the change.
  useReloadOnFocus(reload);

  if (!hasRole('ADMIN', 'TREASURER')) {
    return (
      <Screen>
        <Notice tone="warning" text={t('common.errors.forbidden')} />
      </Screen>
    );
  }

  return (
    <Screen
      onRefresh={reload}
      refreshing={loading}
      actions={canEdit ? <Button label={t('club.accounts.new')} onPress={() => router.push('/club/accounts/new')} testID="account-new" /> : null}
    >
      <Notice text={t('club.accounts.intro')} />
      <ErrorBanner error={error} onRetry={reload} />
      {loading && !data ? <Loading /> : null}
      {data && data.length === 0 ? <EmptyState text={canEdit ? t('club.accounts.empty') : t('club.accounts.emptyReadOnly')} /> : null}
      {data && data.length > 0 ? (
        <Card>
          {data.map((a) => (
            <AccountItem key={a.id} account={a} canEdit={canEdit} />
          ))}
        </Card>
      ) : null}
    </Screen>
  );
}

function AccountItem({ account: a, canEdit }: { account: PaymentAccount; canEdit: boolean }) {
  const { t } = useTranslation();
  return (
    <ListItem
      title={a.label}
      subtitle={[formatIban(a.iban), a.holderName].join(' · ')}
      onPress={canEdit ? () => router.push({ pathname: '/club/accounts/[id]', params: { id: a.id } }) : undefined}
      testID={`account-${a.id}`}
      right={
        <View style={styles.badges}>
          {a.isDefault ? <Badge label={t('club.accounts.default')} tone="success" /> : null}
          {a.qrIban ? <Badge label={t('club.accounts.qrIban')} tone="info" /> : null}
        </View>
      }
    />
  );
}

const styles = StyleSheet.create({
  badges: { gap: spacing.xs, alignItems: 'flex-end' },
});
