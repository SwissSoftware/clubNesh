import { router, useLocalSearchParams } from 'expo-router';
import { useEffect, useMemo, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { useSession } from '@/auth/session';
import { formatDate, today } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import {
  Badge,
  Button,
  Card,
  ChoiceChips,
  EmptyState,
  ErrorBanner,
  ListItem,
  Loading,
  Row,
  Screen,
  SwitchRow,
  TextField,
  colors,
  spacing,
} from '@/ui';

import { membersApi, type MemberFilter, type MemberStatus } from './api';

type StatusFilter = '' | MemberStatus | 'ALL';

/** Member list with search, filters, CSV export of the current filter (spec "Mitglieder suchen und filtern"). */
export function MemberListScreen() {
  const { t } = useTranslation();
  const { hasRole } = useSession();
  const isAdmin = hasRole('ADMIN');
  const params = useLocalSearchParams<{ householdId?: string }>();

  const [q, setQ] = useState('');
  const [query, setQuery] = useState('');
  const [status, setStatus] = useState<StatusFilter>('');
  const [groupId, setGroupId] = useState('');
  const [functionId, setFunctionId] = useState('');
  const [birthYear, setBirthYear] = useState('');
  const [householdId, setHouseholdId] = useState(params.householdId ?? '');
  const [customName, setCustomName] = useState('');
  const [customValue, setCustomValue] = useState('');
  const [missingEmail, setMissingEmail] = useState(false);
  const [showFilters, setShowFilters] = useState(false);
  const [exporting, setExporting] = useState(false);
  const [exportError, setExportError] = useState<unknown>(null);

  // Follow a new household link (e.g. from a member) while the screen stays mounted.
  const [shownHousehold, setShownHousehold] = useState(params.householdId);
  if (params.householdId !== shownHousehold) {
    setShownHousehold(params.householdId);
    setHouseholdId(params.householdId ?? '');
  }

  // Search as you type, but not on every key stroke.
  useEffect(() => {
    const timer = setTimeout(() => setQuery(q), 300);
    return () => clearTimeout(timer);
  }, [q]);

  const validYear = /^\d{4}$/.test(birthYear.trim()) ? birthYear.trim() : '';
  const filter: MemberFilter = useMemo(
    () => ({
      q: query,
      status,
      groupId,
      functionId,
      birthYear: validYear,
      householdId,
      custom: customName && customValue.trim() ? { [customName]: customValue } : {},
      missingEmail,
    }),
    [query, status, groupId, functionId, validYear, householdId, customName, customValue, missingEmail],
  );

  const members = useLoad(() => membersApi.list(filter), [filter]);
  const groups = useLoad(() => membersApi.groups(), []);
  const functions = useLoad(() => membersApi.functions(), []);
  const fields = useLoad(() => membersApi.customFields(), []);

  const activeFilters = [status, groupId, functionId, validYear, householdId, customValue.trim(), missingEmail].filter(Boolean).length;

  const exportCsv = async () => {
    setExporting(true);
    setExportError(null);
    try {
      await membersApi.export(filter, `mitglieder-${today()}.csv`);
    } catch (e) {
      setExportError(e);
    } finally {
      setExporting(false);
    }
  };

  const resetFilters = () => {
    setStatus('');
    setGroupId('');
    setFunctionId('');
    setBirthYear('');
    setHouseholdId('');
    setCustomName('');
    setCustomValue('');
    setMissingEmail(false);
  };

  const statusOptions: { value: StatusFilter; label: string }[] = [
    { value: '', label: t('members.filter.statusDefault') },
    { value: 'ACTIVE', label: t('members.status.ACTIVE') },
    { value: 'PASSIVE', label: t('members.status.PASSIVE') },
    { value: 'LEFT', label: t('members.status.LEFT') },
    { value: 'ALL', label: t('common.all') },
  ];

  return (
    <Screen
      title={t('members.list.title')}
      onRefresh={() => void members.reload()}
      actions={
        <>
          {isAdmin ? <Button label={t('members.list.new')} compact onPress={() => router.push('/members/new')} testID="member-new" /> : null}
          <Button label={t('members.list.export')} variant="secondary" compact loading={exporting} onPress={exportCsv} testID="member-export" />
        </>
      }
    >
      <Row>
        <Button label={t('members.households.title')} variant="ghost" compact onPress={() => router.push('/members/households')} />
        {isAdmin ? <Button label={t('members.import.title')} variant="ghost" compact onPress={() => router.push('/members/import')} /> : null}
        {isAdmin ? <Button label={t('members.customFields.title')} variant="ghost" compact onPress={() => router.push('/members/fields')} /> : null}
      </Row>

      <TextField
        label={t('common.search')}
        value={q}
        onChangeText={setQ}
        placeholder={t('members.list.searchPlaceholder')}
        autoCorrect={false}
        testID="member-search"
      />
      <Row>
        <Button
          label={activeFilters ? t('members.filter.toggleCount', { count: activeFilters }) : t('members.filter.toggle')}
          variant="secondary"
          compact
          onPress={() => setShowFilters((s) => !s)}
        />
        {activeFilters ? <Button label={t('members.filter.reset')} variant="ghost" compact onPress={resetFilters} /> : null}
      </Row>

      {showFilters ? (
        <Card>
          <ChoiceChips label={t('members.fields.status')} options={statusOptions} value={status} onChange={setStatus} />
          {groups.data?.length ? (
            <ChoiceChips
              label={t('members.filter.group')}
              options={[{ value: '', label: t('common.all') }, ...groups.data.map((g) => ({ value: g.id, label: g.name }))]}
              value={groupId}
              onChange={setGroupId}
            />
          ) : null}
          {functions.data?.length ? (
            <ChoiceChips
              label={t('members.filter.function')}
              options={[{ value: '', label: t('common.all') }, ...functions.data.map((f) => ({ value: f.id, label: f.name }))]}
              value={functionId}
              onChange={setFunctionId}
            />
          ) : null}
          <TextField
            label={t('members.filter.birthYear')}
            value={birthYear}
            onChangeText={setBirthYear}
            keyboardType="number-pad"
            maxLength={4}
            placeholder="2015"
          />
          {fields.data?.length ? (
            <>
              <ChoiceChips
                label={t('members.filter.customField')}
                options={[{ value: '', label: t('common.none') }, ...fields.data.map((f) => ({ value: f.name, label: f.name }))]}
                value={customName}
                onChange={(name) => {
                  setCustomName(name);
                  setCustomValue('');
                }}
              />
              {customName ? (
                <TextField label={t('members.filter.customValue', { name: customName })} value={customValue} onChangeText={setCustomValue} />
              ) : null}
            </>
          ) : null}
          <SwitchRow label={t('members.filter.missingEmail')} value={missingEmail} onChange={setMissingEmail} testID="filter-missing-email" />
          {missingEmail ? <Text style={styles.hint}>{t('members.filter.missingEmailHint')}</Text> : null}
          {householdId ? (
            <Row>
              <Badge label={t('members.filter.household')} tone="info" />
              <Button label={t('members.filter.clearHousehold')} variant="ghost" compact onPress={() => setHouseholdId('')} />
            </Row>
          ) : null}
        </Card>
      ) : null}

      <ErrorBanner error={exportError} />
      <ErrorBanner error={members.error} onRetry={() => void members.reload()} />
      {members.loading && !members.data ? <Loading /> : null}
      {members.data ? (
        members.data.length === 0 ? (
          <EmptyState text={t('members.list.empty')} />
        ) : (
          <View style={styles.list}>
            <Text style={styles.count}>{t('members.list.count', { count: members.data.length })}</Text>
            {members.data.map((m) => (
              <ListItem
                key={m.id}
                testID={`member-row-${m.id}`}
                title={m.displayName}
                subtitle={[
                  `#${m.number}`,
                  m.birthDate ? formatDate(m.birthDate) : null,
                  [m.postalCode, m.city].filter(Boolean).join(' ') || null,
                  m.groups,
                ]
                  .filter(Boolean)
                  .join(' · ')}
                right={m.status !== 'ACTIVE' ? <Badge label={t(`members.status.${m.status}`)} tone={m.status === 'LEFT' ? 'danger' : 'neutral'} /> : undefined}
                onPress={() => router.push(`/members/${m.id}`)}
              />
            ))}
          </View>
        )
      ) : null}
    </Screen>
  );
}

const styles = StyleSheet.create({
  list: { borderRadius: 10, overflow: 'hidden', borderWidth: 1, borderColor: colors.border },
  hint: { fontSize: 13, color: colors.muted },
  count: { padding: spacing.sm, color: colors.muted, fontSize: 13, backgroundColor: colors.surface },
});
