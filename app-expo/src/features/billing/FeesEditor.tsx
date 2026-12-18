import { useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { formatChf, parseAmount } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import { Badge, Button, Card, EmptyState, ErrorBanner, Loading, Notice, Row, Screen, TextField, colors, spacing, useConfirm } from '@/ui';

import { feesApi, type FamilyPackage, type FeeSettings } from './api';
import { amountText, fieldError, useAction } from './common';

/** Fee rules (task 7.2): group and function fees, family packages and the limits. */
export function FeesEditor() {
  const { t } = useTranslation();
  const { data, error, loading, reload, setData } = useLoad(() => feesApi.rules(), []);

  if (!data) {
    return <Screen>{loading ? <Loading /> : <ErrorBanner error={error} onRetry={reload} />}</Screen>;
  }
  return (
    <Screen onRefresh={reload}>
      <Notice text={t('billing.fees.intro')} />
      <SettingsCard settings={data.settings} onSaved={(settings) => setData({ ...data, settings })} />
      <FeeListCard
        kind="groups"
        items={data.groups.filter((g) => !g.archived).map((g) => ({ id: g.id, name: g.name, fee: g.annualFee, badge: g.type === 'ORGANIZATION' ? t('billing.fees.organization') : null }))}
        save={(id, fee) => feesApi.setGroupFee(id, fee).then(() => undefined)}
        onSaved={reload}
      />
      <FeeListCard
        kind="functions"
        items={data.functions.map((f) => ({ id: f.id, name: f.name, fee: f.fee, badge: f.leader ? t('billing.fees.leader') : null }))}
        save={(id, fee) => feesApi.setFunctionFee(id, fee).then(() => undefined)}
        onSaved={reload}
      />
      <PackagesCard packages={data.packages} onChange={(packages) => setData({ ...data, packages })} />
    </Screen>
  );
}

function SettingsCard({ settings, onSaved }: { settings: FeeSettings; onSaved: (s: FeeSettings) => void }) {
  const { t } = useTranslation();
  const [child, setChild] = useState(String(settings.childMaxAge));
  const [adult, setAdult] = useState(String(settings.adultMinAge));
  const [discount, setDiscount] = useState(amountText(settings.leaderDiscount));
  const [local, setLocal] = useState<Record<string, string>>({});
  const [saved, setSaved] = useState(false);
  const action = useAction();

  const save = async () => {
    setSaved(false);
    const errors: Record<string, string> = {};
    const age = (text: string, field: string) => {
      const value = /^\d{1,2}$/.test(text.trim()) ? Number(text.trim()) : null;
      if (value === null) errors[field] = t('billing.fees.invalidAge');
      return value ?? 0;
    };
    const body: FeeSettings = { childMaxAge: age(child, 'childMaxAge'), adultMinAge: age(adult, 'adultMinAge'), leaderDiscount: parseAmount(discount) ?? 0 };
    if (parseAmount(discount) === null) errors.leaderDiscount = t('common.errors.invalidAmount');
    setLocal(errors);
    if (Object.keys(errors).length) return;
    const result = await action.run('settings', () => feesApi.saveSettings(body));
    if (result) {
      setSaved(true);
      onSaved(result);
    }
  };

  const err = (field: string) => local[field] ?? fieldError(action.error, field);
  return (
    <Card title={t('billing.fees.settings')}>
      <TextField label={t('billing.fees.childMaxAge')} hint={t('billing.fees.childMaxAgeHint')} value={child} onChangeText={setChild} keyboardType="number-pad" error={err('childMaxAge')} />
      <TextField label={t('billing.fees.adultMinAge')} value={adult} onChangeText={setAdult} keyboardType="number-pad" error={err('adultMinAge')} />
      <TextField label={t('billing.fees.leaderDiscount')} hint={t('billing.fees.leaderDiscountHint')} value={discount} onChangeText={setDiscount} keyboardType="decimal-pad" error={err('leaderDiscount')} />
      <ErrorBanner error={action.error} />
      {saved ? <Notice tone="success" text={t('common.saved')} /> : null}
      <Row justify="flex-end">
        <Button label={t('common.save')} onPress={save} loading={action.busy === 'settings'} testID="fees-settings-save" />
      </Row>
    </Card>
  );
}

type FeeItem = { id: string; name: string; fee: number | null; badge: string | null };

/** One amount field per group or function; empty means "no fee". Saves only the changed rows. */
function FeeListCard({ kind, items, save, onSaved }: { kind: 'groups' | 'functions'; items: FeeItem[]; save: (id: string, fee: number | null) => Promise<void>; onSaved: () => void }) {
  const { t } = useTranslation();
  const [texts, setTexts] = useState<Record<string, string>>(() => Object.fromEntries(items.map((i) => [i.id, amountText(i.fee)])));
  const [invalid, setInvalid] = useState<Record<string, boolean>>({});
  const [saved, setSaved] = useState(false);
  const action = useAction();

  const changed = items.filter((i) => {
    const text = (texts[i.id] ?? '').trim();
    return (text ? parseAmount(text) ?? NaN : null) !== (i.fee ?? null);
  });
  const submit = async () => {
    setSaved(false);
    const bad: Record<string, boolean> = {};
    const values = changed.map((i) => {
      const text = (texts[i.id] ?? '').trim();
      const fee = text ? parseAmount(text) : null;
      if (text && fee === null) bad[i.id] = true;
      return { id: i.id, fee };
    });
    setInvalid(bad);
    if (Object.keys(bad).length) return;
    const ok = await action.run(kind, async () => {
      for (const v of values) await save(v.id, v.fee);
      return true;
    });
    if (ok) {
      setSaved(true);
      onSaved();
    }
  };

  return (
    <Card title={t(`billing.fees.${kind}`)}>
      <Text style={styles.hint}>{t(`billing.fees.${kind}Hint`)}</Text>
      {items.length === 0 ? <EmptyState text={t(`billing.fees.${kind}Empty`)} /> : null}
      {items.map((item) => (
        <View key={item.id} style={styles.feeRow}>
          <View style={styles.feeField}>
            <TextField
              label={item.name}
              value={texts[item.id] ?? ''}
              placeholder={t('billing.fees.noFee')}
              keyboardType="decimal-pad"
              onChangeText={(text) => setTexts((s) => ({ ...s, [item.id]: text }))}
              error={invalid[item.id] ? t('common.errors.invalidAmount') : null}
            />
          </View>
          {item.badge ? <Badge label={item.badge} tone="info" /> : null}
        </View>
      ))}
      <ErrorBanner error={action.error} />
      {saved ? <Notice tone="success" text={t('common.saved')} /> : null}
      {items.length ? (
        <Row justify="flex-end">
          <Button label={t('common.save')} onPress={submit} disabled={!changed.length} loading={action.busy === kind} testID={`fees-${kind}-save`} />
        </Row>
      ) : null}
    </Card>
  );
}

type PackageDraft = { id: string | null; name: string; amount: string; adults: string };

function PackagesCard({ packages, onChange }: { packages: FamilyPackage[]; onChange: (p: FamilyPackage[]) => void }) {
  const { t } = useTranslation();
  const confirm = useConfirm();
  const [draft, setDraft] = useState<PackageDraft | null>(null);
  const [local, setLocal] = useState<Record<string, string>>({});
  const action = useAction();

  const edit = (p: FamilyPackage | null) => {
    action.setError(null);
    setLocal({});
    setDraft(p ? { id: p.id, name: p.name, amount: amountText(p.amount), adults: String(p.adults) } : { id: null, name: '', amount: '', adults: '1' });
  };

  const save = async () => {
    if (!draft) return;
    const amount = parseAmount(draft.amount);
    const adults = /^\d$/.test(draft.adults.trim()) ? Number(draft.adults.trim()) : null;
    const errors: Record<string, string> = {};
    if (!draft.name.trim()) errors.name = t('common.errors.required');
    if (amount === null) errors.amount = t('common.errors.invalidAmount');
    if (adults === null || adults < 1) errors.adults = t('billing.fees.invalidAdults');
    setLocal(errors);
    if (Object.keys(errors).length) return;
    const body = { name: draft.name.trim(), amount, adults };
    const result = await action.run('package', () => (draft.id ? feesApi.updatePackage(draft.id, body) : feesApi.createPackage(body)));
    if (!result) return;
    const next = draft.id ? packages.map((p) => (p.id === result.id ? result : p)) : [...packages, result];
    onChange(next.sort((a, b) => a.adults - b.adults || a.name.localeCompare(b.name)));
    setDraft(null);
  };

  const remove = async (p: FamilyPackage) => {
    if (!(await confirm(t('billing.fees.deletePackageConfirm', { name: p.name }), { danger: true, confirmLabel: t('common.delete') }))) return;
    const ok = await action.run(`delete-${p.id}`, () => feesApi.deletePackage(p.id).then(() => true));
    if (ok) onChange(packages.filter((x) => x.id !== p.id));
  };

  const err = (field: string) => local[field] ?? fieldError(action.error, field);
  return (
    <Card title={t('billing.fees.packages')}>
      <Text style={styles.hint}>{t('billing.fees.packagesHint')}</Text>
      {packages.length === 0 ? <EmptyState text={t('billing.fees.packagesEmpty')} /> : null}
      {packages.map((p) => (
        <View key={p.id} style={styles.packageRow}>
          <View style={styles.packageText}>
            <Text style={styles.packageName}>{p.name}</Text>
            <Text style={styles.hint}>{t('billing.fees.packageSummary', { amount: formatChf(p.amount), count: p.adults })}</Text>
          </View>
          <Button label={t('common.edit')} variant="secondary" compact onPress={() => edit(p)} accessibilityLabel={`${t('common.edit')} ${p.name}`} />
          <Button label={t('common.delete')} variant="ghost" compact onPress={() => remove(p)} loading={action.busy === `delete-${p.id}`} accessibilityLabel={`${t('common.delete')} ${p.name}`} />
        </View>
      ))}
      {draft ? (
        <View style={styles.form}>
          <TextField label={t('billing.fees.packageName')} value={draft.name} onChangeText={(name) => setDraft({ ...draft, name })} error={err('name')} />
          <TextField label={t('billing.fees.packageAmount')} value={draft.amount} onChangeText={(amount) => setDraft({ ...draft, amount })} keyboardType="decimal-pad" error={err('amount')} />
          <TextField label={t('billing.fees.packageAdults')} hint={t('billing.fees.packageAdultsHint')} value={draft.adults} onChangeText={(adults) => setDraft({ ...draft, adults })} keyboardType="number-pad" error={err('adults')} />
          <ErrorBanner error={action.error} />
          <Row justify="flex-end">
            <Button label={t('common.cancel')} variant="secondary" onPress={() => setDraft(null)} />
            <Button label={t('common.save')} onPress={save} loading={action.busy === 'package'} testID="fees-package-save" />
          </Row>
        </View>
      ) : (
        <>
          <ErrorBanner error={action.error} />
          <Row justify="flex-end">
            <Button label={t('billing.fees.addPackage')} variant="secondary" onPress={() => edit(null)} testID="fees-package-add" />
          </Row>
        </>
      )}
    </Card>
  );
}

const styles = StyleSheet.create({
  hint: { fontSize: 13, color: colors.muted },
  feeRow: { flexDirection: 'row', alignItems: 'flex-end', gap: spacing.sm },
  feeField: { flex: 1 },
  packageRow: { flexDirection: 'row', alignItems: 'center', gap: spacing.sm, flexWrap: 'wrap', borderBottomWidth: StyleSheet.hairlineWidth, borderBottomColor: colors.border, paddingBottom: spacing.sm },
  packageText: { flex: 1, minWidth: 160 },
  packageName: { fontSize: 16, fontWeight: '600', color: colors.text },
  form: { gap: spacing.md, paddingTop: spacing.sm },
});
