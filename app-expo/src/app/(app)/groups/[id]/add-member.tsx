import { router, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { useTranslation } from 'react-i18next';

import { groupsApi, type MemberRow } from '@/features/groups/api';
import { useSubmit } from '@/features/groups/util';
import { formatDate, today } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import { Badge, Button, Card, ChoiceChips, DateField, EmptyState, ErrorBanner, ListItem, Loading, Row, Screen, TextField } from '@/ui';

const NONE = '-';

/**
 * Adds an existing member to the group (admin). Trainers cannot search members (`GET /api/members` is admin/treasurer
 * only), so this screen is offered to admins only.
 */
export default function AddMemberScreen() {
  const { t } = useTranslation();
  const { id } = useLocalSearchParams<{ id: string }>();
  const [query, setQuery] = useState('');
  const [search, setSearch] = useState('');
  const [selected, setSelected] = useState<MemberRow | null>(null);
  const [functionId, setFunctionId] = useState(NONE);
  const [validFrom, setValidFrom] = useState<string | null>(today());
  const results = useLoad(() => (search ? groupsApi.searchMembers(search) : Promise.resolve([])), [search]);
  const functions = useLoad(() => groupsApi.functions(), []);
  const submit = useSubmit();

  const add = async () => {
    if (!selected) return;
    const added = await submit.run(() => groupsApi.addMember(id, selected.id, functionId === NONE ? null : functionId, validFrom));
    if (added) router.back();
  };

  return (
    <Screen>
      <Card>
        <TextField
          label={t('groups.addMember.search')}
          value={query}
          onChangeText={setQuery}
          onSubmitEditing={() => setSearch(query.trim())}
          returnKeyType="search"
          hint={t('groups.addMember.searchHint')}
        />
        <Row>
          <Button label={t('common.search')} variant="secondary" onPress={() => setSearch(query.trim())} testID="member-search" />
        </Row>
        <ErrorBanner error={results.error} onRetry={results.reload} />
        {search && results.loading ? <Loading /> : null}
        {search && results.data && !results.data.length ? <EmptyState text={t('groups.addMember.noResults')} /> : null}
        {(results.data ?? []).map((m) => (
          <ListItem
            key={m.id}
            title={`${m.displayName} (${m.number})`}
            subtitle={[m.birthDate ? formatDate(m.birthDate) : null, m.groups].filter(Boolean).join(' · ')}
            right={selected?.id === m.id ? <Badge label={t('groups.addMember.chosen')} tone="info" /> : null}
            onPress={() => setSelected(m)}
          />
        ))}
      </Card>

      {selected ? (
        <Card title={t('groups.addMember.selected', { name: selected.displayName })}>
          <ErrorBanner error={submit.error} />
          {functions.data ? (
            <ChoiceChips
              label={t('groups.member.function')}
              value={functionId}
              onChange={setFunctionId}
              options={[{ value: NONE, label: t('common.none') }, ...functions.data.map((f) => ({ value: f.id, label: f.name }))]}
            />
          ) : null}
          <DateField label={t('groups.addMember.validFrom')} value={validFrom} onChange={setValidFrom} error={submit.fieldErrors.validFrom} />
          <Row justify="flex-end">
            <Button label={t('common.add')} onPress={add} loading={submit.busy} testID="member-add" />
          </Row>
        </Card>
      ) : null}
    </Screen>
  );
}
