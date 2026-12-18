import { StyleSheet, Text, View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { formatAmount, formatChf, parseAmount } from '@/lib/format';
import { Button, Row, TextField, colors, spacing } from '@/ui';

import type { InvoiceLine, LineInput } from './api';

/** Invoice line as typed: description, quantity and unit price as text. */
export type LineDraft = { description: string; quantity: string; unitPrice: string };

export const emptyLine = (): LineDraft => ({ description: '', quantity: '1', unitPrice: '' });

export const toDrafts = (lines: InvoiceLine[]): LineDraft[] =>
  lines.map((l) => ({ description: l.description, quantity: String(l.quantity), unitPrice: formatAmount(l.unitPrice) }));

/** Parses the drafts; returns null if any line is incomplete (the editor then shows the field errors). */
export function parseLines(lines: LineDraft[]): LineInput[] | null {
  const parsed = lines.map((l) => ({ description: l.description.trim(), quantity: parseAmount(l.quantity), unitPrice: parseAmount(l.unitPrice) }));
  if (!parsed.length || parsed.some((l) => !l.description || l.quantity === null || l.quantity <= 0 || l.unitPrice === null)) return null;
  return parsed as LineInput[];
}

function lineTotal(l: LineDraft): number | null {
  const q = parseAmount(l.quantity);
  const p = parseAmount(l.unitPrice);
  return q === null || p === null ? null : Math.round(q * p * 100) / 100;
}

/** Editable invoice lines with add/remove and a running total. `showErrors` marks incomplete fields. */
export function LinesEditor({ lines, onChange, showErrors, error }: { lines: LineDraft[]; onChange: (lines: LineDraft[]) => void; showErrors?: boolean; error?: string | null }) {
  const { t } = useTranslation();
  const set = (i: number, patch: Partial<LineDraft>) => onChange(lines.map((l, j) => (j === i ? { ...l, ...patch } : l)));
  const total = lines.reduce((sum, l) => sum + (lineTotal(l) ?? 0), 0);

  return (
    <View style={styles.root}>
      {lines.map((l, i) => {
        const q = parseAmount(l.quantity);
        return (
          <View key={i} style={styles.line} testID={`line-${i}`}>
            <Text style={styles.position}>{t('billing.lines.position', { n: i + 1 })}</Text>
            <TextField
              label={t('billing.lines.description')}
              value={l.description}
              onChangeText={(description) => set(i, { description })}
              error={showErrors && !l.description.trim() ? t('common.errors.required') : null}
            />
            <View style={styles.numbers}>
              <View style={styles.qty}>
                <TextField
                  label={t('billing.lines.quantity')}
                  value={l.quantity}
                  keyboardType="decimal-pad"
                  onChangeText={(quantity) => set(i, { quantity })}
                  error={showErrors && (q === null || q <= 0) ? t('billing.lines.invalidQuantity') : null}
                />
              </View>
              <View style={styles.price}>
                <TextField
                  label={t('billing.lines.unitPrice')}
                  value={l.unitPrice}
                  keyboardType="numbers-and-punctuation"
                  onChangeText={(unitPrice) => set(i, { unitPrice })}
                  error={showErrors && parseAmount(l.unitPrice) === null ? t('common.errors.invalidAmount') : null}
                />
              </View>
            </View>
            <Row justify="space-between">
              <Text style={styles.amount}>{formatChf(lineTotal(l))}</Text>
              <Button label={t('billing.lines.remove')} variant="ghost" compact onPress={() => onChange(lines.filter((_, j) => j !== i))} disabled={lines.length === 1} />
            </Row>
          </View>
        );
      })}
      {error ? <Text style={styles.error}>{error}</Text> : null}
      <Row justify="space-between">
        <Button label={t('billing.lines.add')} variant="secondary" compact onPress={() => onChange([...lines, emptyLine()])} testID="line-add" />
        <Text style={styles.total}>{t('billing.lines.total', { amount: formatChf(total) })}</Text>
      </Row>
    </View>
  );
}

const styles = StyleSheet.create({
  root: { gap: spacing.md },
  line: { gap: spacing.sm, borderBottomWidth: StyleSheet.hairlineWidth, borderBottomColor: colors.border, paddingBottom: spacing.md },
  position: { fontSize: 13, fontWeight: '700', color: colors.muted },
  numbers: { flexDirection: 'row', gap: spacing.sm, flexWrap: 'wrap' },
  qty: { flexBasis: 90, flexGrow: 1 },
  price: { flexBasis: 140, flexGrow: 2 },
  amount: { fontSize: 14, color: colors.text, fontWeight: '600' },
  total: { fontSize: 16, fontWeight: '700', color: colors.text },
  error: { fontSize: 13, color: colors.danger },
});
