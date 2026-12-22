import type { DocumentPickerAsset } from 'expo-document-picker';

import { api, type Query } from '@/api/client';
import { appendPickedFile } from '@/api/files';

/**
 * Types and calls of the fee and invoice API (backend `ch.clubnesh.billing`). The names follow the Java records,
 * because the OpenAPI schema names (`Preview`, `Settings`, `Row`) collide with other endpoints.
 */

// ---------------------------------------------------------------- fees (FeeService)

export type FeeSettings = { childMaxAge: number; adultMinAge: number; leaderDiscount: number };
export type GroupFee = { id: string; name: string; type: string; archived: boolean; annualFee: number | null };
export type FunctionFee = { id: string; name: string; leader: boolean; fee: number | null };
export type FamilyPackage = { id: string; name: string; amount: number; adults: number };
export type PackageInput = { name: string; amount: number | null; adults: number | null };
export type FeeRules = { settings: FeeSettings; groups: GroupFee[]; functions: FunctionFee[]; packages: FamilyPackage[] };

export type MemberRef = { id: string; name: string | null };
export type LineKind = 'GROUP_FEE' | 'FUNCTION_FEE' | 'PACKAGE' | 'LEADER_DISCOUNT';
export type PreviewLine = { kind: LineKind; description: string; amount: number };
export type PreviewRecipient = {
  rule: 'PACKAGE' | 'INDIVIDUAL';
  householdId: string | null;
  recipient: MemberRef;
  members: MemberRef[];
  lines: PreviewLine[];
  total: number;
  child: boolean;
};
export type ReviewReason = 'BIRTH_DATE_MISSING' | 'HOUSEHOLD_SUGGESTION';
export type PreviewReview = { reason: ReviewReason; householdId: string | null; members: MemberRef[] };
/** A recipient with shipping by e-mail but without address; the invoice will be printed. */
export type MissingEmail = { rule: 'PACKAGE' | 'INDIVIDUAL'; householdId: string | null; recipient: MemberRef; members: MemberRef[] };
export type PackageTotal = { name: string; count: number; amount: number };
export type PreviewTotals = {
  packages: PackageTotal[];
  individual: number;
  individualChildren: number;
  functionFees: number;
  groupFeeAmount: number;
  functionFeeAmount: number;
  packageAmount: number;
  discountAmount: number;
  total: number;
  recipients: number;
};
export type FeePreview = {
  referenceDate: string;
  groupIds: string[];
  recipients: PreviewRecipient[];
  totals: PreviewTotals;
  reviews: PreviewReview[];
  /** Missing in older backends; read with `?? []`. */
  missingEmail?: MissingEmail[];
};

export const feesApi = {
  rules: () => api.get<FeeRules>('/api/fees'),
  saveSettings: (body: FeeSettings) => api.put<FeeSettings>('/api/fees/settings', body),
  setGroupFee: (groupId: string, annualFee: number | null) => api.put<GroupFee>(`/api/fees/groups/${groupId}`, { annualFee }),
  setFunctionFee: (functionId: string, fee: number | null) => api.put<FunctionFee>(`/api/fees/functions/${functionId}`, { fee }),
  createPackage: (body: PackageInput) => api.post<FamilyPackage>('/api/fees/packages', body),
  updatePackage: (id: string, body: PackageInput) => api.put<FamilyPackage>(`/api/fees/packages/${id}`, body),
  deletePackage: (id: string) => api.delete(`/api/fees/packages/${id}`),
  /** Calculates only; stores nothing. */
  preview: (referenceDate: string | null, groupIds: string[]) => api.post<FeePreview>('/api/fees/preview', { referenceDate, groupIds }),
};

// ---------------------------------------------------------------- invoices (Invoices)

export type InvoiceState = 'DRAFT' | 'OPEN' | 'PARTIAL' | 'PAID' | 'OVERDUE' | 'CANCELLED';
export type DeliveryStatus = 'NONE' | 'EMAIL_QUEUED' | 'EMAIL_SENT' | 'EMAIL_FAILED' | 'PRINT';
export type RunStatus = 'DRAFT' | 'ISSUING' | 'ISSUED';

export type InvoiceLine = { position: number; description: string; quantity: number; unitPrice: number; amount: number; kind: string };
export type LineInput = { description: string; quantity: number; unitPrice: number };
export type Recipient = {
  kind: string;
  memberId: string | null;
  householdId: string | null;
  salutation: string | null;
  name: string;
  attention: string | null;
  street: string | null;
  addressExtra: string | null;
  postalCode: string | null;
  city: string | null;
  country: string | null;
  email: string | null;
  shipping: string | null;
};
export type Invoice = {
  id: string;
  runId: string | null;
  status: 'DRAFT' | 'ISSUED' | 'CANCELLED';
  state: InvoiceState;
  number: number | null;
  reference: string | null;
  title: string;
  invoiceDate: string;
  dueDate: string;
  recipient: Recipient;
  lines: InvoiceLine[];
  memberIds: string[];
  total: number;
  paid: number;
  openAmount: number;
  lastPaymentDate: string | null;
  deliveryStatus: DeliveryStatus;
  deliveryError: string | null;
  issuedAt: string | null;
  cancelledAt: string | null;
  cancelReason: string | null;
  reminderLevel: number;
  /** Set while the e-mail waits for a later day of the sending quota (spec mail-delivery). */
  expectedSendDate?: string | null;
  /** CLUBDESK for invoices imported from Clubdesk; these are not sent again (spec invoice-import). */
  source?: InvoiceSource;
  /** Clubdesk ID of the recipient of an imported invoice. */
  externalId?: string | null;
  /** Imported invoice whose Clubdesk ID matched no member. */
  noMember?: boolean;
};
export type InvoiceSource = 'CLUBNESH' | 'CLUBDESK';
/** A row of the overview (`Invoices.Row`). */
export type InvoiceRow = {
  id: string;
  runId: string | null;
  runTitle: string | null;
  number: number | null;
  recipientName: string;
  title: string;
  total: number;
  paid: number;
  openAmount: number;
  dueDate: string;
  status: string;
  state: InvoiceState;
  deliveryStatus: DeliveryStatus;
  reminderLevel: number;
  expectedSendDate?: string | null;
  source?: InvoiceSource;
  noMember?: boolean;
};
export type DraftInput = {
  title?: string;
  invoiceDate?: string | null;
  dueDate?: string | null;
  lines?: LineInput[];
  recipientEmail?: string;
  shipping?: 'EMAIL' | 'POST';
};
export type SingleInput = {
  memberId: string | null;
  householdId: string | null;
  title: string;
  invoiceDate: string | null;
  dueDate: string | null;
  lines: LineInput[];
};
export type RunInput = { title: string; referenceDate: string | null; invoiceDate: string | null; dueDate: string | null; groupIds: string[] };
export type Run = {
  id: string;
  title: string;
  referenceDate: string;
  invoiceDate: string;
  dueDate: string;
  groupIds: string[];
  status: RunStatus;
  issueTotal: number;
  issueDone: number;
  issueError: string | null;
  drafts: number;
  issued: number;
  emails: number;
  print: number;
  failed: number;
  total: number;
  createdAt: string;
  issuedAt: string | null;
  /** Drafts that will go by e-mail when issued. */
  draftEmails?: number;
  /** Drafts that will be printed when issued (shipping by post or no address). */
  draftPrint?: number;
};
export type RunCreated = { run: Run; created: number; skippedMembers: number; reviews: PreviewReview[]; missingEmail?: number };
export type RunDetail = { run: Run; invoices: InvoiceRow[] };
export type InvoiceFilter = {
  state?: InvoiceState | null;
  runId?: string | null;
  from?: string | null;
  to?: string | null;
  q?: string;
  /** Only drafts with shipping by e-mail but without address. */
  missingEmail?: boolean;
};

export const runsApi = {
  list: () => api.get<Run[]>('/api/invoice-runs'),
  get: (id: string) => api.get<RunDetail>(`/api/invoice-runs/${id}`),
  create: (body: RunInput) => api.post<RunCreated>('/api/invoice-runs', body),
  remove: (id: string) => api.delete(`/api/invoice-runs/${id}`),
  /** Starts the background job; poll {@link runsApi.get} for progress. */
  issue: (id: string) => api.post<Run>(`/api/invoice-runs/${id}/issue`),
  pdfPath: (id: string) => `/api/invoice-runs/${id}/pdf`,
  zipPath: (id: string) => `/api/invoice-runs/${id}/zip`,
};

export const filterQuery = (f: InvoiceFilter): Query => ({
  state: f.state,
  runId: f.runId,
  from: f.from,
  to: f.to,
  q: f.q?.trim(),
  missingEmail: f.missingEmail || undefined,
});

export const invoicesApi = {
  list: (filter: InvoiceFilter) => api.get<InvoiceRow[]>('/api/invoices', filterQuery(filter)),
  get: (id: string) => api.get<Invoice>(`/api/invoices/${id}`),
  createSingle: (body: SingleInput) => api.post<Invoice>('/api/invoices', body),
  update: (id: string, body: DraftInput) => api.put<Invoice>(`/api/invoices/${id}`, body),
  remove: (id: string) => api.delete(`/api/invoices/${id}`),
  issue: (id: string) => api.post<Invoice>(`/api/invoices/${id}/issue`),
  cancel: (id: string, reason: string) => api.post<Invoice>(`/api/invoices/${id}/cancel`, { reason }),
  resend: (id: string, email: string | null) => api.post<Invoice>(`/api/invoices/${id}/resend`, { email }),
  toPrint: (id: string) => api.post<Invoice>(`/api/invoices/${id}/to-print`),
  pdfPath: (id: string) => `/api/invoices/${id}/pdf`,
  exportPath: '/api/invoices/export',
};

// ---------------------------------------------------------------- Clubdesk invoice import (InvoiceImportService)

export type ImportAction = 'NEW' | 'ALREADY_IMPORTED' | 'CONFLICT' | 'SKIPPED' | 'ERROR';
export const IMPORT_ACTIONS: ImportAction[] = ['NEW', 'ALREADY_IMPORTED', 'CONFLICT', 'SKIPPED', 'ERROR'];

export type InvoiceImportLine = {
  line: number;
  action: ImportAction;
  number: number | null;
  recipientName: string;
  title: string;
  amount: number | null;
  openAmount: number | null;
  sourceStatus: string;
  target: 'OPEN' | 'PAID' | 'CANCELLED' | 'SKIPPED';
  invoiceDate: string | null;
  dueDate: string | null;
  reference: string | null;
  externalId: string | null;
  memberId: string | null;
  memberName: string | null;
  noMember: boolean;
  /** Reasons for skipped, conflicting and erroneous rows, ready to show. */
  messages: string[];
};
export type InvoiceImportPreview = {
  id: string;
  fileName: string;
  charset: string;
  separator: string;
  accountId: string;
  accountLabel: string;
  accountIban: string;
  accountHolderName: string;
  rows: number;
  newCount: number;
  alreadyImported: number;
  conflicts: number;
  skipped: number;
  errors: number;
  noMember: number;
  openTotal: number;
  lines: InvoiceImportLine[];
};
export type InvoiceImportStatus = 'PREVIEW' | 'DONE' | 'UNDONE';
export type InvoiceImportProtocol = {
  id: string;
  fileName: string;
  status: InvoiceImportStatus;
  accountId: string | null;
  accountLabel: string | null;
  userEmail: string | null;
  rows: number | null;
  newCount: number | null;
  alreadyImported: number | null;
  conflicts: number | null;
  skipped: number | null;
  errors: number | null;
  noMember: number | null;
  openTotal: number | null;
  createdAt: string;
  confirmedAt: string | null;
  undoneAt: string | null;
};
export type PaymentAccount = { id: string; label: string; iban: string; isDefault: boolean };

/** The error code when the import cannot be undone; `invoiceNumbers` lists the invoices with payments or reminders. */
export const UNDO_BLOCKED = 'UNDO_BLOCKED';

export const invoiceImportsApi = {
  accounts: () => api.get<PaymentAccount[]>('/api/club/accounts'),
  upload: (asset: DocumentPickerAsset, accountId: string | null) => {
    const form = new FormData();
    appendPickedFile(form, 'file', asset);
    return api.upload<InvoiceImportPreview>('/api/invoice-imports', form, { accountId });
  },
  preview: (id: string) => api.get<InvoiceImportPreview>(`/api/invoice-imports/${id}/preview`),
  confirm: (id: string) => api.post<InvoiceImportProtocol>(`/api/invoice-imports/${id}/confirm`),
  discard: (id: string) => api.delete(`/api/invoice-imports/${id}`),
  protocols: () => api.get<InvoiceImportProtocol[]>('/api/invoice-imports'),
  undo: (id: string) => api.post<InvoiceImportProtocol>(`/api/invoice-imports/${id}/undo`),
};

// ---------------------------------------------------------------- recipients for single invoices

export type MemberRow = { id: string; number: number; displayName: string; company: string | null; city: string | null; status: string };
export type HouseholdView = {
  id: string;
  street: string | null;
  postalCode: string | null;
  city: string | null;
  members: { id: string; displayName: string }[];
};

export const recipientsApi = {
  members: (q: string) => api.get<MemberRow[]>('/api/members', { q: q.trim() }),
  households: () => api.get<{ households: HouseholdView[] }>('/api/households').then((o) => o.households),
};

/** The error code the backend adds when no default payment account exists (409). */
export const NO_DEFAULT_ACCOUNT = 'NO_DEFAULT_ACCOUNT';
