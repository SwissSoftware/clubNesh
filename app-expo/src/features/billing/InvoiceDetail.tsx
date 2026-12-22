import { useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { router } from 'expo-router';
import { useTranslation } from 'react-i18next';

import { ApiError } from '@/api/client';
import { openFile } from '@/api/files';
import { formatAmount, formatChf, formatDate, formatDateTime } from '@/lib/format';
import { useLoad } from '@/lib/useLoad';
import { Button, Card, ChoiceChips, DateField, ErrorBanner, KeyValue, Loading, Notice, Row, Screen, TextField, colors, spacing, useConfirm } from '@/ui';

import { NO_DEFAULT_ACCOUNT, invoicesApi, type Invoice } from './api';
import { DeliveryBadge, ImportBadges, StateBadge, fieldError, useAction } from './common';
import { LinesEditor, parseLines, toDrafts, type LineDraft } from './LinesEditor';

/** One invoice: lines, payment and delivery state; drafts can be edited and issued, issued ones resent or cancelled. */
export function InvoiceDetail({ invoiceId }: { invoiceId: string }) {
  const { t } = useTranslation();
  const { data: inv, error, reload, setData } = useLoad(() => invoicesApi.get(invoiceId), [invoiceId]);
  const [editing, setEditing] = useState(false);

  if (!inv) {
    return <Screen>{error ? <ErrorBanner error={error} onRetry={reload} /> : <Loading />}</Screen>;
  }
  const r = inv.recipient;
  return (
    <Screen onRefresh={reload}>
      <Card>
        <Row justify="space-between">
          <Text style={styles.title}>{inv.number ? t('billing.invoice.numbered', { number: inv.number, title: inv.title }) : inv.title}</Text>
          <Row>
            <StateBadge state={inv.state} />
            <DeliveryBadge status={inv.deliveryStatus} expectedSendDate={inv.expectedSendDate} />
            <ImportBadges source={inv.source} noMember={inv.noMember} />
          </Row>
        </Row>
        <KeyValue label={t('billing.invoice.invoiceDate')} value={formatDate(inv.invoiceDate)} />
        <KeyValue label={t('billing.invoice.dueDate')} value={formatDate(inv.dueDate)} />
        {inv.reference ? <KeyValue label={t('billing.invoice.reference')} value={inv.reference} /> : null}
        {inv.issuedAt ? <KeyValue label={t('billing.invoice.issuedAt')} value={formatDateTime(inv.issuedAt)} /> : null}
        {inv.externalId ? <KeyValue label={t('billing.import.externalId')} value={inv.externalId} /> : null}
        {inv.runId ? (
          <Button label={t('billing.invoice.toRun')} variant="ghost" compact onPress={() => router.push(`/finance/runs/${inv.runId}`)} />
        ) : null}
      </Card>

      <Card title={t('billing.invoice.recipient')}>
        <Text style={styles.address}>
          {[r.salutation, r.name, r.attention, r.street, r.addressExtra, [r.postalCode, r.city].filter(Boolean).join(' '), r.country && r.country !== 'CH' ? r.country : null]
            .filter(Boolean)
            .join('\n')}
        </Text>
        <KeyValue label={t('billing.invoice.shipping')} value={r.shipping ? t(`billing.shipping.${r.shipping}`, { defaultValue: r.shipping }) : '–'} />
        <KeyValue label={t('billing.invoice.email')} value={r.email ?? '–'} />
        {inv.deliveryError ? <Notice tone="warning" text={t('billing.invoice.deliveryError', { error: inv.deliveryError })} /> : null}
      </Card>

      {editing && inv.status === 'DRAFT' ? (
        <DraftForm invoice={inv} onDone={(next) => { if (next) setData(next); setEditing(false); }} />
      ) : (
        <Card title={t('billing.invoice.lines')}>
          {inv.lines.map((l) => (
            <View key={l.position} style={styles.line}>
              <Text style={styles.lineText}>
                {l.position}. {l.description}
                {l.quantity !== 1 ? ` (${formatAmount(l.quantity).replace(/\.00$/, '')} × ${formatAmount(l.unitPrice)})` : ''}
              </Text>
              <Text style={styles.amount}>{formatChf(l.amount)}</Text>
            </View>
          ))}
          <View style={[styles.line, styles.totalLine]}>
            <Text style={styles.strong}>{t('billing.preview.total')}</Text>
            <Text style={styles.strong}>{formatChf(inv.total)}</Text>
          </View>
          {inv.status !== 'DRAFT' ? (
            <>
              <KeyValue label={t('billing.invoice.paid')} value={formatChf(inv.paid)} />
              <KeyValue label={t('billing.invoice.openAmount')} value={formatChf(inv.openAmount)} />
              {inv.lastPaymentDate ? <KeyValue label={t('billing.invoice.lastPayment')} value={formatDate(inv.lastPaymentDate)} /> : null}
              {inv.reminderLevel ? <KeyValue label={t('billing.invoice.reminderLevel')} value={String(inv.reminderLevel)} /> : null}
            </>
          ) : null}
          {inv.status === 'CANCELLED' ? (
            <Notice tone="warning" text={t('billing.invoice.cancelled', { date: formatDateTime(inv.cancelledAt), reason: inv.cancelReason ?? '' })} />
          ) : null}
        </Card>
      )}

      {!editing ? <Actions invoice={inv} onChange={setData} onEdit={() => setEditing(true)} /> : null}
    </Screen>
  );
}

function Actions({ invoice: inv, onChange, onEdit }: { invoice: Invoice; onChange: (inv: Invoice) => void; onEdit: () => void }) {
  const { t } = useTranslation();
  const confirm = useConfirm();
  const action = useAction();
  const [email, setEmail] = useState(inv.recipient.email ?? '');
  const [reason, setReason] = useState('');
  const [cancelling, setCancelling] = useState(false);
  const imported = inv.source === 'CLUBDESK';

  const apply = async (key: string, call: () => Promise<Invoice>) => {
    const next = await action.run(key, call);
    if (next) onChange(next);
    return next;
  };

  const pdf = () => action.run('pdf', () => openFile(invoicesApi.pdfPath(inv.id), `${inv.number ?? 'Entwurf'}.pdf`));

  const issue = async () => {
    if (!(await confirm(t('billing.invoice.issueConfirm', { name: inv.recipient.name, amount: formatChf(inv.total) }), { confirmLabel: t('billing.run.issue') }))) return;
    await apply('issue', () => invoicesApi.issue(inv.id));
  };

  const remove = async () => {
    if (!(await confirm(t('billing.invoice.deleteDraftConfirm', { name: inv.recipient.name }), { danger: true, confirmLabel: t('common.delete') }))) return;
    const ok = await action.run('delete', () => invoicesApi.remove(inv.id).then(() => true));
    if (ok) router.back();
  };

  const cancel = async () => {
    if (!reason.trim()) {
      action.setError(new ApiError(400, '', { reason: t('common.errors.required') }));
      return;
    }
    if (!(await confirm(t('billing.invoice.cancelConfirm', { number: inv.number }), { danger: true, confirmLabel: t('billing.invoice.cancel') }))) return;
    if (await apply('cancel', () => invoicesApi.cancel(inv.id, reason.trim()))) setCancelling(false);
  };

  const noAccount = action.error instanceof ApiError && action.error.properties.code === NO_DEFAULT_ACCOUNT;
  const errorBanner = action.error instanceof ApiError && !action.error.detail && Object.keys(action.error.fieldErrors).length ? null : <ErrorBanner error={action.error} />;
  return (
    <Card title={t('billing.invoice.actions')}>
      {errorBanner}
      {noAccount ? <Button label={t('billing.run.toClubSettings')} variant="secondary" onPress={() => router.push('/club')} /> : null}
      <Row>
        <Button label={inv.status === 'DRAFT' ? t('billing.invoice.pdfPreview') : t('billing.invoice.pdf')} variant="secondary" onPress={pdf} loading={action.busy === 'pdf'} />
        {inv.status === 'DRAFT' ? (
          <>
            <Button label={t('common.edit')} variant="secondary" onPress={onEdit} testID="invoice-edit" />
            <Button label={t('billing.invoice.issue')} onPress={issue} loading={action.busy === 'issue'} testID="invoice-issue" />
            <Button label={t('billing.invoice.deleteDraft')} variant="danger" onPress={remove} loading={action.busy === 'delete'} />
          </>
        ) : null}
      </Row>

      {inv.status === 'ISSUED' ? (
        <>
          {imported ? (
            // Imported invoices were sent by Clubdesk; only reminders go out from ClubNesh (spec invoice-import).
            <Text style={styles.hint} testID="invoice-imported-hint">{t('billing.import.noSendHint')}</Text>
          ) : (
            <>
              <Text style={styles.hint}>{t('billing.invoice.issuedHint')}</Text>
              <TextField label={t('billing.invoice.resendEmail')} value={email} onChangeText={setEmail} keyboardType="email-address" autoCapitalize="none" error={fieldError(action.error, 'email')} />
              <Row>
                <Button label={t('billing.invoice.resend')} variant="secondary" onPress={() => apply('resend', () => invoicesApi.resend(inv.id, email.trim() || null))} loading={action.busy === 'resend'} />
                {inv.deliveryStatus !== 'PRINT' ? (
                  <Button label={t('billing.invoice.toPrint')} variant="secondary" onPress={() => apply('print', () => invoicesApi.toPrint(inv.id))} loading={action.busy === 'print'} />
                ) : null}
              </Row>
            </>
          )}
          {inv.paid > 0 ? (
            <Text style={styles.hint}>{t('billing.invoice.cancelPaid')}</Text>
          ) : cancelling ? (
            <>
              <TextField label={t('billing.invoice.cancelReason')} value={reason} onChangeText={setReason} error={fieldError(action.error, 'reason')} />
              <Row justify="flex-end">
                <Button label={t('common.cancel')} variant="secondary" onPress={() => setCancelling(false)} />
                <Button label={t('billing.invoice.cancel')} variant="danger" onPress={cancel} loading={action.busy === 'cancel'} testID="invoice-cancel-confirm" />
              </Row>
            </>
          ) : (
            <Row>
              <Button label={t('billing.invoice.cancel')} variant="danger" onPress={() => setCancelling(true)} />
            </Row>
          )}
        </>
      ) : null}
    </Card>
  );
}

/** Edit a draft: title, dates, shipping and the lines (all lines are replaced). */
function DraftForm({ invoice, onDone }: { invoice: Invoice; onDone: (next: Invoice | null) => void }) {
  const { t } = useTranslation();
  const [title, setTitle] = useState(invoice.title);
  const [invoiceDate, setInvoiceDate] = useState<string | null>(invoice.invoiceDate);
  const [dueDate, setDueDate] = useState<string | null>(invoice.dueDate);
  const [email, setEmail] = useState(invoice.recipient.email ?? '');
  const [shipping, setShipping] = useState<'EMAIL' | 'POST' | null>(
    invoice.recipient.shipping === 'POST' || invoice.recipient.shipping === 'EMAIL' ? invoice.recipient.shipping : null,
  );
  const [lines, setLines] = useState<LineDraft[]>(toDrafts(invoice.lines));
  const [showErrors, setShowErrors] = useState(false);
  const action = useAction();

  const save = async () => {
    const parsed = parseLines(lines);
    setShowErrors(!parsed);
    if (!parsed) return;
    const next = await action.run('save', () =>
      invoicesApi.update(invoice.id, { title: title.trim(), invoiceDate, dueDate, lines: parsed, recipientEmail: email.trim(), shipping: shipping ?? undefined }),
    );
    if (next) onDone(next);
  };

  const err = (field: string) => fieldError(action.error, field);
  return (
    <Card title={t('billing.invoice.editDraft')}>
      <TextField label={t('billing.invoice.title')} value={title} onChangeText={setTitle} error={err('title')} />
      <View style={styles.dates}>
        <View style={styles.date}>
          <DateField label={t('billing.invoice.invoiceDate')} value={invoiceDate} onChange={setInvoiceDate} error={err('invoiceDate')} />
        </View>
        <View style={styles.date}>
          <DateField label={t('billing.invoice.dueDate')} value={dueDate} onChange={setDueDate} error={err('dueDate')} />
        </View>
      </View>
      <ChoiceChips
        label={t('billing.invoice.shipping')}
        options={[
          { value: 'EMAIL', label: t('billing.shipping.EMAIL') },
          { value: 'POST', label: t('billing.shipping.POST') },
        ]}
        value={shipping}
        onChange={setShipping}
      />
      <TextField label={t('billing.invoice.email')} value={email} onChangeText={setEmail} keyboardType="email-address" autoCapitalize="none" error={err('recipientEmail')} />
      <LinesEditor lines={lines} onChange={setLines} showErrors={showErrors} error={err('lines')} />
      <ErrorBanner error={action.error} />
      <Row justify="flex-end">
        <Button label={t('common.cancel')} variant="secondary" onPress={() => onDone(null)} />
        <Button label={t('common.save')} onPress={save} loading={action.busy === 'save'} testID="draft-save" />
      </Row>
    </Card>
  );
}

const styles = StyleSheet.create({
  title: { fontSize: 20, fontWeight: '700', color: colors.text, flexShrink: 1 },
  address: { fontSize: 15, color: colors.text, lineHeight: 21 },
  line: { flexDirection: 'row', justifyContent: 'space-between', gap: spacing.md },
  lineText: { flex: 1, fontSize: 14, color: colors.text },
  amount: { fontSize: 14, color: colors.text },
  totalLine: { borderTopWidth: 1, borderTopColor: colors.border, paddingTop: spacing.sm },
  strong: { fontSize: 15, fontWeight: '700', color: colors.text },
  hint: { fontSize: 13, color: colors.muted },
  dates: { flexDirection: 'row', flexWrap: 'wrap', gap: spacing.md },
  date: { flexBasis: 160, flexGrow: 1 },
});
