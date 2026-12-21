import { useMemo, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { router } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { formatChf, formatDate } from '@/lib/format';
import { Badge, Button, Card, DateField, EmptyState, KeyValue, MultiChips, Row, SectionTitle, TextField, colors, spacing } from '@/ui';

import type { FeePreview, GroupFee, MemberRef, MissingEmail, PreviewRecipient, PreviewReview } from './api';
import { fieldError } from './common';

export type PreviewParams = { referenceDate: string | null; groupIds: string[] };

/** Default reference date: 1 January of the coming year (runs are usually prepared in December). */
export function defaultReferenceDate(): string {
  return `${new Date().getFullYear() + 1}-01-01`;
}

/** Stichtag and group selection, shared by the preview screen and the run wizard. */
export function PreviewParamsForm({ groups, value, onChange, error }: { groups: GroupFee[]; value: PreviewParams; onChange: (v: PreviewParams) => void; error?: unknown }) {
  const { t } = useTranslation();
  const active = groups.filter((g) => !g.archived);
  const options = active.map((g) => ({
    value: g.id,
    label: g.annualFee === null ? t('billing.preview.groupNoFee', { name: g.name }) : t('billing.preview.groupWithFee', { name: g.name, amount: formatChf(g.annualFee) }),
  }));
  return (
    <>
      <DateField label={t('billing.preview.referenceDate')} value={value.referenceDate} onChange={(referenceDate) => onChange({ ...value, referenceDate })} error={fieldError(error, 'referenceDate')} />
      <MultiChips label={t('billing.preview.groups')} options={options} values={value.groupIds} onChange={(groupIds) => onChange({ ...value, groupIds })} testID="preview-groups" />
      {fieldError(error, 'groupIds') ? <Text style={styles.error}>{fieldError(error, 'groupIds')}</Text> : null}
      <Row>
        <Button
          label={t('billing.preview.allWithFee')}
          variant="secondary"
          compact
          onPress={() => onChange({ ...value, groupIds: active.filter((g) => g.annualFee !== null && g.annualFee > 0).map((g) => g.id) })}
        />
        <Button label={t('billing.preview.clearGroups')} variant="ghost" compact onPress={() => onChange({ ...value, groupIds: [] })} />
      </Row>
    </>
  );
}

/** The result of a fee preview: totals, the cases "zu prüfen" and every recipient with rule, members and lines. */
export function FeePreviewResult({ preview }: { preview: FeePreview }) {
  const { t } = useTranslation();
  const [query, setQuery] = useState('');
  const shown = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return preview.recipients;
    return preview.recipients.filter((r) => [r.recipient, ...r.members].some((m) => (m.name ?? '').toLowerCase().includes(q)));
  }, [preview.recipients, query]);
  const totals = preview.totals;

  return (
    <View style={styles.result} testID="fee-preview">
      <Card title={t('billing.preview.totals', { date: formatDate(preview.referenceDate) })}>
        {totals.packages.map((p) => (
          <KeyValue key={p.name} label={t('billing.preview.packageCount', { name: p.name, count: p.count })} value={formatChf(p.amount)} />
        ))}
        <KeyValue label={t('billing.preview.individual', { count: totals.individual, children: totals.individualChildren })} value={formatChf(totals.groupFeeAmount)} />
        <KeyValue label={t('billing.preview.functionFees', { count: totals.functionFees })} value={formatChf(totals.functionFeeAmount)} />
        {totals.discountAmount !== 0 ? <KeyValue label={t('billing.preview.discounts')} value={formatChf(totals.discountAmount)} /> : null}
        <KeyValue label={t('billing.preview.recipients')} value={String(totals.recipients)} />
        <View style={styles.total}>
          <Text style={styles.totalLabel}>{t('billing.preview.total')}</Text>
          <Text style={styles.totalValue} testID="preview-total">{formatChf(totals.total)}</Text>
        </View>
        <Text style={styles.muted}>{t('billing.preview.nothingStored')}</Text>
      </Card>

      {preview.reviews.length ? <ReviewList reviews={preview.reviews} /> : null}
      {preview.missingEmail?.length ? <MissingEmailList entries={preview.missingEmail} /> : null}

      <SectionTitle>{t('billing.preview.recipientList', { count: preview.recipients.length })}</SectionTitle>
      {preview.recipients.length > 5 ? <TextField label={t('common.search')} value={query} onChangeText={setQuery} /> : null}
      {shown.length === 0 ? <EmptyState text={t('billing.preview.empty')} /> : null}
      {shown.map((r) => (
        <RecipientCard key={`${r.recipient.id}-${r.householdId ?? ''}`} recipient={r} />
      ))}
    </View>
  );
}

/** The cases "zu prüfen" with their reason; members are calculated individually until resolved. */
export function ReviewList({ reviews }: { reviews: PreviewReview[] }) {
  const { t } = useTranslation();
  return (
    <View style={styles.reviews} accessibilityRole="alert" testID="preview-reviews">
      <Text style={styles.reviewTitle}>{t('billing.preview.reviews', { count: reviews.length })}</Text>
      <Text style={styles.reviewHint}>{t('billing.preview.reviewsHint')}</Text>
      {reviews.map((r, i) => (
        <View key={`${r.reason}-${r.householdId ?? i}`} style={styles.review}>
          <Badge label={t(`billing.review.${r.reason}`)} tone="warning" />
          <MemberLinks members={r.members} />
        </View>
      ))}
    </View>
  );
}

/** Recipients with shipping by e-mail but no address: their invoice goes by post. Separate from "zu prüfen". */
export function MissingEmailList({ entries }: { entries: MissingEmail[] }) {
  const { t } = useTranslation();
  return (
    <View style={styles.missing} testID="preview-missing-email">
      <Text style={styles.missingTitle}>{t('billing.preview.missingEmail', { count: entries.length })}</Text>
      <Text style={styles.reviewHint}>{t('billing.preview.missingEmailHint')}</Text>
      {entries.map((e) => (
        <View key={`${e.recipient.id}-${e.householdId ?? ''}`} style={styles.review}>
          <View style={styles.cardHeader}>
            <Text style={styles.name}>{e.recipient.name ?? '?'}</Text>
            <Badge label={t('billing.preview.byPost')} tone="neutral" />
          </View>
          <MemberLinks members={e.members} />
        </View>
      ))}
    </View>
  );
}

function MemberLinks({ members }: { members: MemberRef[] }) {
  return (
    <Text style={styles.members}>
      {members.map((m, i) => (
        <Text key={m.id}>
          {i > 0 ? ', ' : ''}
          <Text accessibilityRole="link" style={styles.link} onPress={() => router.push(`/members/${m.id}`)}>
            {m.name ?? '?'}
          </Text>
        </Text>
      ))}
    </Text>
  );
}

function RecipientCard({ recipient: r }: { recipient: PreviewRecipient }) {
  const { t } = useTranslation();
  const others = r.members.filter((m) => m.id !== r.recipient.id);
  return (
    <View style={styles.card} testID="preview-recipient">
      <View style={styles.cardHeader}>
        <Text style={styles.name}>{r.recipient.name}</Text>
        <Badge label={t(`billing.rule.${r.rule}`)} tone={r.rule === 'PACKAGE' ? 'info' : 'neutral'} />
        {r.child ? <Badge label={t('billing.preview.child')} tone="neutral" /> : null}
      </View>
      {r.rule === 'PACKAGE' || others.length ? (
        <View style={styles.forRow}>
          <Text style={styles.muted}>{t('billing.preview.for')} </Text>
          <MemberLinks members={r.members} />
        </View>
      ) : null}
      {r.lines.map((l, i) => (
        <View key={i} style={styles.line}>
          <Text style={styles.lineText}>{l.description}</Text>
          <Text style={[styles.amount, l.amount < 0 && styles.negative]}>{formatChf(l.amount)}</Text>
        </View>
      ))}
      <View style={styles.line}>
        <Text style={styles.lineTotal}>{t('billing.preview.recipientTotal')}</Text>
        <Text style={styles.lineTotal}>{formatChf(r.total)}</Text>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  result: { gap: spacing.md },
  error: { fontSize: 13, color: colors.danger },
  total: { flexDirection: 'row', justifyContent: 'space-between', borderTopWidth: 1, borderTopColor: colors.border, paddingTop: spacing.sm },
  totalLabel: { fontSize: 16, fontWeight: '700', color: colors.text },
  totalValue: { fontSize: 16, fontWeight: '700', color: colors.text },
  muted: { fontSize: 13, color: colors.muted },
  reviews: { backgroundColor: '#FEF3E0', borderColor: colors.warning, borderWidth: 1, borderRadius: 10, padding: spacing.lg, gap: spacing.sm },
  reviewTitle: { fontSize: 17, fontWeight: '700', color: colors.warning },
  missing: { backgroundColor: colors.surface, borderColor: colors.border, borderWidth: 1, borderRadius: 10, padding: spacing.lg, gap: spacing.sm },
  missingTitle: { fontSize: 17, fontWeight: '700', color: colors.text },
  reviewHint: { fontSize: 13, color: colors.text },
  review: { gap: spacing.xs, paddingTop: spacing.xs },
  members: { fontSize: 14, color: colors.text, flexShrink: 1 },
  link: { color: colors.primary, textDecorationLine: 'underline' },
  card: { backgroundColor: colors.surface, borderRadius: 10, borderWidth: 1, borderColor: colors.border, padding: spacing.md, gap: spacing.xs },
  cardHeader: { flexDirection: 'row', flexWrap: 'wrap', alignItems: 'center', gap: spacing.sm },
  name: { fontSize: 16, fontWeight: '600', color: colors.text, flexShrink: 1 },
  forRow: { flexDirection: 'row', flexWrap: 'wrap' },
  line: { flexDirection: 'row', justifyContent: 'space-between', gap: spacing.md },
  lineText: { flex: 1, fontSize: 14, color: colors.text },
  amount: { fontSize: 14, color: colors.text, fontVariant: ['tabular-nums'] },
  negative: { color: colors.success },
  lineTotal: { fontSize: 14, fontWeight: '700', color: colors.text },
});
