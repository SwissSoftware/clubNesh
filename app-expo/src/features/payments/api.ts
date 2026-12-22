import type { DocumentPickerAsset } from 'expo-document-picker';
import type { TFunction } from 'i18next';

import { api } from '@/api/client';
import { appendPickedFile } from '@/api/files';

/** Types and calls of the payment API (`backend/.../payment/PaymentController.java`). */

export type ImportFormat = 'CAMT' | 'BANK_CSV' | 'RAISENOW' | 'PAYPAL';
export const IMPORT_FORMATS: ImportFormat[] = ['CAMT', 'BANK_CSV', 'RAISENOW', 'PAYPAL'];

export type ReviewReason = 'NO_REFERENCE' | 'FOREIGN_REFERENCE' | 'CANCELLED_INVOICE' | 'ALREADY_PAID' | 'OVERPAYMENT';

export type Account = { id: string; label: string; iban: string; isDefault: boolean };

/** Bank-CSV column mapping; column values are header names, `null` = not used. */
export type Mapping = {
  dateColumn: string | null;
  amountColumn: string | null;
  creditColumn: string | null;
  textColumn: string | null;
  payerColumn: string | null;
  referenceColumn: string | null;
  dateFormat: string | null;
  decimalSeparator: string | null;
  thousandsSeparator: string | null;
};

export type ParsedCredit = {
  bookingDate: string | null;
  amount: number;
  fee: number | null;
  reference: string | null;
  payerName: string | null;
  phone: string | null;
  message: string | null;
};

export type CsvPreview = { header: string[]; sample: string[][]; mapping: Mapping; credits: ParsedCredit[] };

export type ImportResult = {
  importId: string;
  format: ImportFormat;
  accountId: string | null;
  newCount: number;
  duplicateCount: number;
  assignedCount: number;
  reviewCount: number;
  payoutCount: number;
  message: string | null;
};

export type ImportLog = {
  id: string;
  format: ImportFormat;
  fileName: string;
  accountId: string | null;
  accountLabel: string | null;
  userEmail: string | null;
  newCount: number;
  duplicateCount: number;
  assignedCount: number;
  reviewCount: number;
  payoutCount: number;
  createdAt: string;
  undoneAt: string | null;
};

export type Allocation = {
  id: string;
  invoiceId: string;
  invoiceNumber: number | null;
  recipientName: string | null;
  title: string | null;
  amount: number;
  automatic: boolean;
};

export type Payment = {
  id: string;
  importId: string | null;
  accountId: string | null;
  accountLabel: string | null;
  source: string;
  method: string | null;
  kind: 'PAYMENT' | 'COLLECTIVE_PAYOUT';
  bookingDate: string;
  amount: number;
  fee: number | null;
  reference: string | null;
  payerName: string | null;
  payerAddress: string | null;
  phone: string | null;
  email: string | null;
  message: string | null;
  externalId: string | null;
  allocated: number;
  remainder: number;
  reviewReason: ReviewReason | null;
  settledReason: string | null;
  settledAt: string | null;
  allocations: Allocation[];
};

export type SuggestionReason = 'PHONE' | 'NAME' | 'AMOUNT' | 'PARTIAL_AMOUNT';

export type Suggestion = {
  invoiceId: string;
  number: number | null;
  recipientName: string | null;
  title: string | null;
  openAmount: number;
  score: number;
  reasons: SuggestionReason[];
};

export type AllocationInput = { invoiceId: string; amount: number | null };

export type OpenItemState = 'OPEN' | 'PARTIAL' | 'OVERDUE';

export type OpenItem = {
  invoiceId: string;
  runId: string | null;
  runTitle: string | null;
  number: number | null;
  recipientName: string | null;
  title: string | null;
  total: number;
  paid: number;
  openAmount: number;
  dueDate: string | null;
  daysOverdue: number;
  reminderLevel: number;
  lastReminderDate: string | null;
  state: OpenItemState;
};

export type OpenItems = { items: OpenItem[]; totalOpen: number; count: number };

export type OpenItemFilter = { runId?: string | null; reminderLevel?: number | null; overdue?: boolean };

export type SkipReason = 'NOT_FOUND' | 'NOT_OPEN' | 'NOT_OVERDUE' | 'NEVER_REMIND' | 'WRONG_LEVEL';

export type ReminderResult = {
  batchId: string;
  level: number;
  emailed: number;
  print: number;
  skipped: { invoiceId: string; number: number | null; recipientName: string | null; reason: SkipReason }[];
};

export type ReminderRow = {
  id: string;
  invoiceId: string;
  number: number | null;
  recipientName: string | null;
  level: number;
  reminderDate: string;
  openAmount: number;
  email: string | null;
  deliveryStatus: string | null;
  deliveryError: string | null;
  /** Set while the e-mail waits for a later day of the sending quota (spec mail-delivery). */
  expectedSendDate?: string | null;
};

export type InvoiceRun = { id: string; title: string; status: string };

function fileForm(asset: DocumentPickerAsset): FormData {
  const form = new FormData();
  appendPickedFile(form, 'file', asset);
  return form;
}

export const paymentsApi = {
  accounts: () => api.get<Account[]>('/api/club/accounts'),
  runs: () => api.get<InvoiceRun[]>('/api/invoice-runs'),

  importFile: (asset: DocumentPickerAsset, format: ImportFormat, accountId: string | null, mapping: Mapping | null) =>
    api.upload<ImportResult>('/api/payments/import', fileForm(asset), {
      format,
      accountId,
      mapping: mapping ? JSON.stringify(mapping) : undefined,
    }),
  preview: (asset: DocumentPickerAsset, accountId: string, mapping: Mapping | null) =>
    api.upload<CsvPreview>('/api/payments/import/preview', fileForm(asset), {
      accountId,
      mapping: mapping ? JSON.stringify(mapping) : undefined,
    }),
  importLogs: () => api.get<ImportLog[]>('/api/payment-imports'),
  undoImport: (id: string) => api.post<ImportLog>(`/api/payment-imports/${id}/undo`),

  /** `clubdesk`: only the amounts already paid in Clubdesk (left out of the other lists). */
  list: (query: { review?: boolean; importId?: string | null; invoiceId?: string | null; clubdesk?: boolean } = {}) =>
    api.get<Payment[]>('/api/payments', query),
  get: (id: string) => api.get<Payment>(`/api/payments/${id}`),
  suggestions: (id: string) => api.get<Suggestion[]>(`/api/payments/${id}/suggestions`),
  allocate: (id: string, allocations: AllocationInput[]) =>
    api.post<Payment>(`/api/payments/${id}/allocations`, { allocations }),
  unallocate: (id: string, invoiceId: string) => api.delete<Payment>(`/api/payments/${id}/allocations/${invoiceId}`),
  settle: (id: string, reason: string) => api.post<Payment>(`/api/payments/${id}/settle`, { reason }),
  unsettle: (id: string) => api.delete<Payment>(`/api/payments/${id}/settle`),
  manual: (body: { invoiceId: string; bookingDate: string; amount: number; accountId: string | null; remark: string | null }) =>
    api.post<Payment>('/api/payments/manual', body),

  openItems: (filter: OpenItemFilter = {}) =>
    api.get<OpenItems>('/api/open-items', {
      runId: filter.runId,
      reminderLevel: filter.reminderLevel,
      overdue: filter.overdue || undefined,
    }),
  sendReminders: (invoiceIds: string[], level: 1 | 2) => api.post<ReminderResult>('/api/reminders', { invoiceIds, level }),
  reminders: (query: { batchId?: string; invoiceId?: string } = {}) => api.get<ReminderRow[]>('/api/reminders', query),
  reminderPdfPath: (batchId: string) => `/api/reminders/batches/${batchId}/pdf`,
};

/** "Nr. 1042 · Muster Anna" */
export function invoiceLabel(
  t: TFunction,
  item: { number: number | null; recipientName: string | null },
): string {
  return [item.number != null ? t('payments.invoiceNo', { number: item.number }) : null, item.recipientName]
    .filter(Boolean)
    .join(' · ');
}
