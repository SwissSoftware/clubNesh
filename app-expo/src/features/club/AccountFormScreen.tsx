import { router } from 'expo-router';
import { useState } from 'react';
import { Text } from 'react-native';
import { useTranslation } from 'react-i18next';

import { ApiError } from '@/api/client';
import { useSession } from '@/auth/session';
import { useLoad } from '@/lib/useLoad';
import { Button, Card, ErrorBanner, Loading, Notice, Row, Screen, SwitchRow, TextField, colors, useConfirm } from '@/ui';

import { accountsApi, type PaymentAccount, type PaymentAccountInput } from './accountsApi';

const empty: PaymentAccountInput = {
  label: '',
  iban: '',
  holderName: '',
  holderStreet: '',
  holderPostalCode: '',
  holderCity: '',
  holderCountry: 'CH',
  referencePrefix: '',
  isDefault: false,
};

/** `/club/accounts/new` and `/club/accounts/[id]`: create, edit or delete a payment account; admin only. */
export default function AccountFormScreen({ accountId }: { accountId?: string }) {
  const { t } = useTranslation();
  const { hasRole } = useSession();
  const accounts = useLoad(() => accountsApi.list(), []);

  if (!hasRole('ADMIN')) {
    return (
      <Screen>
        <Notice tone="warning" text={t('common.errors.forbidden')} />
      </Screen>
    );
  }
  if (accounts.loading && !accounts.data) return <Loading />;
  if (accounts.error) {
    return (
      <Screen>
        <ErrorBanner error={accounts.error} onRetry={accounts.reload} />
      </Screen>
    );
  }
  const account = accountId ? accounts.data?.find((a) => a.id === accountId) : undefined;
  if (accountId && !account) {
    return (
      <Screen>
        <Notice tone="warning" text={t('common.errors.notFound')} />
      </Screen>
    );
  }
  return <AccountForm account={account} first={(accounts.data?.length ?? 0) === 0} />;
}

function AccountForm({ account, first }: { account?: PaymentAccount; first: boolean }) {
  const { t } = useTranslation();
  const confirm = useConfirm();
  const [values, setValues] = useState<PaymentAccountInput>(() =>
    account
      ? {
          label: account.label,
          iban: account.iban,
          holderName: account.holderName,
          holderStreet: account.holderStreet ?? '',
          holderPostalCode: account.holderPostalCode,
          holderCity: account.holderCity,
          holderCountry: account.holderCountry ?? 'CH',
          referencePrefix: account.referencePrefix ?? '',
          isDefault: account.isDefault,
        }
      : { ...empty, isDefault: first },
  );
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState<'save' | 'delete' | null>(null);
  const set = (patch: Partial<PaymentAccountInput>) => setValues((v) => ({ ...v, ...patch }));
  const fieldErrors = error instanceof ApiError ? error.fieldErrors : {};
  // The default account stays default until another one is chosen (server rule "error.account.defaultRequired").
  const defaultLocked = first || !!account?.isDefault;

  const save = async () => {
    setBusy('save');
    setError(null);
    try {
      if (account) await accountsApi.update(account.id, values);
      else await accountsApi.create(values);
      router.back();
    } catch (e) {
      setError(e);
    } finally {
      setBusy(null);
    }
  };

  const remove = async () => {
    if (!account) return;
    const ok = await confirm(t('club.accounts.deleteConfirm', { label: account.label }), {
      title: t('common.delete'),
      confirmLabel: t('common.delete'),
      danger: true,
    });
    if (!ok) return;
    setBusy('delete');
    setError(null);
    try {
      await accountsApi.remove(account.id);
      router.back();
    } catch (e) {
      setError(e);
    } finally {
      setBusy(null);
    }
  };

  return (
    <Screen>
      <Card title={account ? t('club.accounts.editTitle') : t('club.accounts.newTitle')} testID="account-form">
        <TextField label={t('club.accounts.label')} value={values.label} onChangeText={(label) => set({ label })} error={fieldErrors.label} hint={t('club.accounts.labelHint')} />
        <TextField
          label={t('club.accounts.iban')}
          value={values.iban}
          onChangeText={(iban) => set({ iban })}
          error={fieldErrors.iban}
          hint={t('club.accounts.ibanHint')}
          autoCapitalize="characters"
          autoCorrect={false}
        />
        <TextField label={t('club.accounts.holderName')} value={values.holderName} onChangeText={(holderName) => set({ holderName })} error={fieldErrors.holderName} />
        <TextField label={t('club.accounts.holderStreet')} value={values.holderStreet ?? ''} onChangeText={(holderStreet) => set({ holderStreet })} />
        <Row>
          <TextField
            label={t('club.accounts.holderPostalCode')}
            value={values.holderPostalCode}
            onChangeText={(holderPostalCode) => set({ holderPostalCode })}
            keyboardType="number-pad"
          />
          <TextField label={t('club.accounts.holderCity')} value={values.holderCity} onChangeText={(holderCity) => set({ holderCity })} error={fieldErrors.holderCity} />
        </Row>
        <TextField
          label={t('club.accounts.holderCountry')}
          value={values.holderCountry ?? ''}
          onChangeText={(holderCountry) => set({ holderCountry })}
          autoCapitalize="characters"
          maxLength={2}
        />
        <TextField
          label={t('club.accounts.referencePrefix')}
          value={values.referencePrefix ?? ''}
          onChangeText={(referencePrefix) => set({ referencePrefix })}
          error={fieldErrors.referencePrefix}
          hint={t('club.accounts.referencePrefixHint')}
          keyboardType="number-pad"
        />
        <SwitchRow
          label={t('club.accounts.isDefault')}
          value={values.isDefault}
          onChange={(isDefault) => (defaultLocked ? undefined : set({ isDefault }))}
          testID="account-default"
        />
        {defaultLocked ? <Text style={{ color: colors.muted }}>{t('club.accounts.defaultLocked')}</Text> : null}
        {fieldErrors.isDefault ? <Text style={{ color: colors.danger }}>{fieldErrors.isDefault}</Text> : null}
        <ErrorBanner error={Object.keys(fieldErrors).length ? null : error} />
        <Row justify="space-between">
          {account ? (
            <Button label={t('common.delete')} variant="danger" onPress={remove} loading={busy === 'delete'} testID="account-delete" />
          ) : (
            <Text />
          )}
          <Row>
            <Button label={t('common.cancel')} variant="secondary" onPress={() => router.back()} />
            <Button label={t('common.save')} onPress={save} loading={busy === 'save'} testID="account-save" />
          </Row>
        </Row>
      </Card>
    </Screen>
  );
}
