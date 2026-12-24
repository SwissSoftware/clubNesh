import { api } from '@/api/client';

/** Audit log (`backend/.../audit/AuditController.java`, admins only). */

export const AUDIT_ACTIONS = [
  'LOGIN',
  'CLUB_CREATED',
  'USER_INVITED',
  'ROLES_CHANGED',
  'USER_REMOVED',
  'DATA_EXPORT',
  'MEMBER_CREATED_IN_GROUP',
  'MEMBER_DELETED',
  'MEMBER_IMPORT',
  'INVOICE_IMPORT',
  'INVOICE_IMPORT_UNDONE',
  'INVOICE_RUN',
  'INVOICE_CANCELLED',
  'PAYMENT_IMPORT',
  'PAYMENT_IMPORT_UNDONE',
  'PAYMENT_MANUAL',
  'PAYMENT_SETTLED',
  'REMINDERS_SENT',
  'EVENT_PUBLISHED',
  'EVENT_CLOSED',
  'EVENT_CANCELLED',
  'EVENT_STATUS_CHANGED',
  'EVENT_DELETED',
  'EVENT_LINK_RENEWED',
  'EVENT_SHIFT_DELETED',
  'EVENT_SIGNUP_ADDED',
  'EVENT_SIGNUP_REMOVED',
] as const;

export type AuditEntry = {
  id: string;
  createdAt: string;
  userId: string | null;
  userEmail: string | null;
  action: string;
  target: string | null;
  /** JSON object as text. */
  details: string | null;
};

export const auditApi = {
  list: (limit: number, action: string | null) => api.get<AuditEntry[]>('/api/audit', { limit, action }),
};

/** `{"a":1,"b":"x"}` → `[["a","1"],["b","x"]]`; unparsable text stays one entry. */
export function detailPairs(details: string | null): [string, string][] {
  if (!details) return [];
  try {
    const value: unknown = JSON.parse(details);
    if (value && typeof value === 'object' && !Array.isArray(value)) {
      return Object.entries(value).map(([k, v]) => [k, typeof v === 'string' ? v : JSON.stringify(v)]);
    }
  } catch {
    // fall through
  }
  return [['', details]];
}
