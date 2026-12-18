import * as DocumentPicker from 'expo-document-picker';
import { useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { formatDateTime } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import { Badge, Button, Card, Chip, EmptyState, ErrorBanner, KeyValue, ListItem, Loading, Notice, Row, Screen, SectionTitle, colors, spacing, useConfirm } from '@/ui';

import { membersApi, type ImportPreview, type ImportProtocol, type RowResult } from './api';
import { RemarkKeysEditor } from './RemarkKeysEditor';

/**
 * Import wizard (spec "CSV-Import mit Vorschau", "Clubdesk-Format importieren"): pick a CSV, check the preview, confirm,
 * read the protocol. The server recognises the profile (Clubdesk export or ClubNesh export) from the header row.
 */
export function ImportScreen() {
  const { t } = useTranslation();
  const confirm = useConfirm();
  const [preview, setPreview] = useState<ImportPreview | null>(null);
  const [protocol, setProtocol] = useState<ImportProtocol | null>(null);
  const [skip, setSkip] = useState<number[]>([]);
  const [busy, setBusy] = useState<'upload' | 'confirm' | 'discard' | null>(null);
  const [error, setError] = useState<unknown>(null);
  const protocols = useLoad(() => membersApi.protocols(), []);

  const pick = async () => {
    setError(null);
    const result = await DocumentPicker.getDocumentAsync({
      type: ['text/csv', 'text/comma-separated-values', 'application/vnd.ms-excel', 'text/plain'],
      copyToCacheDirectory: true,
    });
    if (result.canceled || !result.assets?.[0]) return;
    setBusy('upload');
    try {
      setProtocol(null);
      setSkip([]);
      setPreview(await membersApi.uploadImport(result.assets[0]));
    } catch (e) {
      setError(e);
    } finally {
      setBusy(null);
    }
  };

  const confirmImport = async () => {
    if (!preview) return;
    const count = preview.importable - preview.unchanged - skip.length;
    if (!(await confirm(t('members.import.confirmText', { count })))) return;
    setBusy('confirm');
    setError(null);
    try {
      setProtocol(await membersApi.confirmImport(preview.id, skip));
      setPreview(null);
      void protocols.reload();
    } catch (e) {
      setError(e);
    } finally {
      setBusy(null);
    }
  };

  const discard = async () => {
    if (!preview) return;
    setBusy('discard');
    try {
      await membersApi.discardImport(preview.id);
      setPreview(null);
    } catch (e) {
      setError(e);
    } finally {
      setBusy(null);
    }
  };

  return (
    <Screen title={t('members.import.title')}>
      {!preview ? (
        <Card title={t('members.import.step1')}>
          <Notice text={t('members.import.intro')} />
          <Button label={t('members.import.pick')} onPress={pick} loading={busy === 'upload'} testID="import-pick" />
        </Card>
      ) : null}
      <ErrorBanner error={error} />

      {preview ? (
        <PreviewView
          preview={preview}
          skip={skip}
          onToggleSkip={(line) => setSkip((s) => (s.includes(line) ? s.filter((l) => l !== line) : [...s, line]))}
          onConfirm={confirmImport}
          onDiscard={discard}
          busy={busy}
        />
      ) : null}

      {protocol ? <ProtocolView protocol={protocol} highlight /> : null}

      <SectionTitle>{t('members.import.protocols')}</SectionTitle>
      <ErrorBanner error={protocols.error} onRetry={() => void protocols.reload()} />
      {protocols.loading && !protocols.data ? <Loading /> : null}
      {protocols.data?.length === 0 ? <EmptyState text={t('members.import.noProtocols')} /> : null}
      {protocols.data?.map((p) => <ProtocolItem key={p.id} protocol={p} />)}

      <RemarkKeysEditor />
    </Screen>
  );
}

type PreviewProps = {
  preview: ImportPreview;
  skip: number[];
  onToggleSkip: (line: number) => void;
  onConfirm: () => void;
  onDiscard: () => void;
  busy: string | null;
};

function PreviewView({ preview: p, skip, onToggleSkip, onConfirm, onDiscard, busy }: PreviewProps) {
  const { t } = useTranslation();
  const newRows = p.changes.filter((r) => r.action === 'NEW');
  const changedRows = p.changes.filter((r) => r.action === 'CHANGED');
  return (
    <>
      <Card title={t('members.import.preview')} testID="import-preview">
        <KeyValue label={t('members.import.file')} value={p.fileName} />
        <KeyValue label={t('members.import.profile')} value={t(`members.import.profiles.${p.profile}`)} />
        <KeyValue label={t('members.import.format')} value={`${p.charset}, "${p.separator}"`} />
        <Row>
          <Badge label={t('members.import.rows', { count: p.rows })} />
          <Badge label={t('members.import.importable', { count: p.importable })} tone="info" />
          <Badge label={t('members.import.new', { count: p.created })} tone="success" />
          <Badge label={t('members.import.changed', { count: p.updated })} tone="info" />
          <Badge label={t('members.import.unchanged', { count: p.unchanged })} />
          <Badge label={t('members.import.errors', { count: p.errors.length })} tone={p.errors.length ? 'danger' : 'neutral'} />
          <Badge label={t('members.import.duplicates', { count: p.duplicates.length })} tone={p.duplicates.length ? 'warning' : 'neutral'} />
        </Row>
      </Card>

      {p.errors.length ? (
        <Card title={t('members.import.errorRows')}>
          <Notice text={t('members.import.errorHint')} tone="warning" />
          {p.errors.map((r) => <RowLine key={r.line} row={r} />)}
        </Card>
      ) : null}

      {p.duplicates.length ? (
        <Card title={t('members.import.duplicateRows')}>
          <Notice text={t('members.import.duplicateHint')} tone="warning" />
          {p.duplicates.map((r) => (
            <View key={r.line} style={styles.line}>
              <RowLine row={r} />
              <Chip label={t('members.import.skip')} selected={skip.includes(r.line)} onPress={() => onToggleSkip(r.line)} role="checkbox" />
            </View>
          ))}
        </Card>
      ) : null}

      {newRows.length ? (
        <Card title={t('members.import.newRows', { count: newRows.length })}>{newRows.map((r) => <RowLine key={r.line} row={r} />)}</Card>
      ) : null}
      {changedRows.length ? (
        <Card title={t('members.import.changedRows', { count: changedRows.length })}>{changedRows.map((r) => <RowLine key={r.line} row={r} />)}</Card>
      ) : null}

      <Row>
        <Button label={t('members.import.confirm')} onPress={onConfirm} loading={busy === 'confirm'} disabled={p.created + p.updated === 0} testID="import-confirm" />
        <Button label={t('members.import.discard')} variant="secondary" onPress={onDiscard} loading={busy === 'discard'} />
      </Row>
    </>
  );
}

function RowLine({ row }: { row: RowResult }) {
  const { t } = useTranslation();
  const errors = Object.entries(row.errors ?? {});
  return (
    <View style={styles.row}>
      <Text style={styles.rowTitle}>{t('members.import.line', { line: row.line, name: row.name || '–' })}</Text>
      {errors.map(([column, reason]) => (
        <Text key={column} style={styles.error}>
          {column}: {reason}
        </Text>
      ))}
      {row.duplicateOf ? <Text style={styles.muted}>{t('members.import.duplicateOf', { name: row.duplicateOf })}</Text> : null}
      {row.action === 'CHANGED' && row.changes?.length ? (
        <Text style={styles.muted}>{t('members.import.changedColumns', { columns: row.changes.join(', ') })}</Text>
      ) : null}
    </View>
  );
}

function ProtocolItem({ protocol }: { protocol: ImportProtocol }) {
  const [open, setOpen] = useState(false);
  return (
    <>
      <ListItem
        title={protocol.fileName}
        subtitle={[formatDateTime(protocol.confirmedAt ?? protocol.createdAt), protocol.userEmail].filter(Boolean).join(' · ')}
        onPress={() => setOpen((o) => !o)}
      />
      {open ? <ProtocolView protocol={protocol} /> : null}
    </>
  );
}

function ProtocolView({ protocol: p, highlight }: { protocol: ImportProtocol; highlight?: boolean }) {
  const { t } = useTranslation();
  return (
    <Card title={highlight ? t('members.import.done') : undefined} testID={highlight ? 'import-protocol' : undefined}>
      <KeyValue label={t('members.import.file')} value={p.fileName} />
      <KeyValue label={t('members.import.profile')} value={t(`members.import.profiles.${p.profile}`)} />
      <KeyValue label={t('members.import.createdCount')} value={String(p.created ?? 0)} />
      <KeyValue label={t('members.import.updatedCount')} value={String(p.updated ?? 0)} />
      <KeyValue label={t('members.import.unchangedCount')} value={String(p.unchanged ?? 0)} />
      <KeyValue label={t('members.import.skippedCount')} value={String(p.skipped ?? 0)} />
      <KeyValue label={t('members.import.errorCount')} value={String(p.errorCount ?? 0)} />
      {p.errors?.map((e) => (
        <Text key={e.line} style={styles.error}>
          {t('members.import.lineShort', { line: e.line })}{' '}
          {Object.entries(e.errors ?? {})
            .map(([c, r]) => `${c}: ${r}`)
            .join('; ')}
        </Text>
      ))}
    </Card>
  );
}

const styles = StyleSheet.create({
  row: { gap: 2, paddingVertical: spacing.xs, flexShrink: 1, flex: 1 },
  line: { flexDirection: 'row', alignItems: 'center', gap: spacing.sm, flexWrap: 'wrap' },
  rowTitle: { fontSize: 15, color: colors.text, fontWeight: '600' },
  error: { fontSize: 13, color: colors.danger },
  muted: { fontSize: 13, color: colors.muted },
});
