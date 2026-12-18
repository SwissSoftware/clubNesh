import { useEffect, useState } from 'react';
import { View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { ErrorBanner, ListItem, TextField } from '@/ui';

import { membersApi, type MemberRow } from './api';

type Props = {
  label: string;
  onPick: (member: MemberRow) => void;
  /** Members that must not be offered (e.g. the member itself). */
  exclude?: string[];
  testID?: string;
};

/** Search field with a short result list; picks one member. */
export function MemberPicker({ label, onPick, exclude = [], testID }: Props) {
  const { t } = useTranslation();
  const [q, setQ] = useState('');
  const [rows, setRows] = useState<MemberRow[]>([]);
  const [error, setError] = useState<unknown>(null);

  useEffect(() => {
    if (q.trim().length < 2) return;
    let active = true;
    const timer = setTimeout(() => {
      membersApi
        .list({ q, status: 'ALL' })
        .then((result) => active && (setRows(result), setError(null)))
        .catch((e: unknown) => active && setError(e));
    }, 250);
    return () => {
      active = false;
      clearTimeout(timer);
    };
  }, [q]);

  const shown = (q.trim().length < 2 ? [] : rows).filter((r) => !exclude.includes(r.id)).slice(0, 8);
  return (
    <View testID={testID}>
      <TextField label={label} value={q} onChangeText={setQ} placeholder={t('members.picker.placeholder')} autoCorrect={false} />
      <ErrorBanner error={error} />
      {shown.map((row) => (
        <ListItem
          key={row.id}
          title={row.displayName}
          subtitle={[`#${row.number}`, row.city].filter(Boolean).join(' · ')}
          onPress={() => {
            onPick(row);
            setQ('');
            setRows([]);
          }}
        />
      ))}
    </View>
  );
}
