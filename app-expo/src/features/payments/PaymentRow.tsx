import { Text, View } from 'react-native';
import { useTranslation } from 'react-i18next';

import { formatAmount, formatDate } from '@/lib/format';
import { Badge, ListItem, spacing } from '@/ui';

import type { Payment } from './api';

/** One payment in a list: payer, date and reference, amount and its state. */
export function PaymentRow({ payment: p, onPress }: { payment: Payment; onPress?: () => void }) {
  const { t } = useTranslation();
  return (
    <ListItem
      testID={`payment-${p.id}`}
      title={p.payerName || p.phone || p.email || t('payments.payment.unknownPayer')}
      subtitle={[formatDate(p.bookingDate), t(`payments.source.${p.source}`, { defaultValue: p.source }), p.reference || p.message]
        .filter(Boolean)
        .join(' · ')}
      onPress={onPress}
      right={
        <View style={{ alignItems: 'flex-end', gap: spacing.xs }}>
          <Text style={{ fontWeight: '600' }}>{formatAmount(p.amount)}</Text>
          <PaymentStateBadge payment={p} />
        </View>
      }
    />
  );
}

export function PaymentStateBadge({ payment: p }: { payment: Payment }) {
  const { t } = useTranslation();
  if (p.kind === 'COLLECTIVE_PAYOUT') return <Badge label={t('payments.state.payout')} />;
  if (p.settledAt) return <Badge tone="info" label={t('payments.state.settled')} />;
  if (p.reviewReason) return <Badge tone="warning" label={t(`payments.reviewReason.${p.reviewReason}`)} />;
  return <Badge tone="success" label={t('payments.state.allocated')} />;
}
