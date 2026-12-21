import type { DocumentPickerAsset } from 'expo-document-picker';

import { api, type Query } from '@/api/client';
import { appendPickedFile, downloadFile } from '@/api/files';

/** Shapes of `backend/src/main/java/ch/clubnesh/member` (MemberData, MemberSearch, HouseholdService, …). */

export type MemberStatus = 'ACTIVE' | 'PASSIVE' | 'LEFT';
export type Gender = 'FEMALE' | 'MALE' | 'OTHER';
export type Shipping = 'EMAIL' | 'POST';

export type Guardian = {
  relation: string | null;
  linkedMemberId: string | null;
  name: string | null;
  email: string | null;
  phone: string | null;
  street: string | null;
  postalCode: string | null;
  city: string | null;
};

export type GroupMembership = {
  groupId: string;
  group: string;
  function: string | null;
  leader: boolean;
  validFrom: string | null;
  validTo: string | null;
};

export type MemberData = {
  id: string | null;
  number: number | null;
  externalId: string | null;
  displayName: string | null;
  salutation: string | null;
  title: string | null;
  firstName: string | null;
  lastName: string | null;
  company: string | null;
  street: string | null;
  addressExtra: string | null;
  postalCode: string | null;
  city: string | null;
  country: string | null;
  nationality: string | null;
  phonePrivate: string | null;
  phoneMobile: string | null;
  phoneBusiness: string | null;
  fax: string | null;
  email: string | null;
  emailAlt: string | null;
  gender: Gender | null;
  birthDate: string | null;
  civilStatus: string | null;
  entryDate: string | null;
  exitDate: string | null;
  status: MemberStatus;
  remarks: string | null;
  website: string | null;
  neverRemind: boolean;
  shipping: Shipping;
  iban: string | null;
  bic: string | null;
  accountHolder: string | null;
  guardians: Guardian[];
  customFields: Record<string, string>;
  groups: GroupMembership[];
  householdId: string | null;
};

export type MemberRow = {
  id: string;
  number: number;
  displayName: string;
  firstName: string | null;
  lastName: string | null;
  company: string | null;
  status: MemberStatus;
  birthDate: string | null;
  email: string | null;
  phoneMobile: string | null;
  postalCode: string | null;
  city: string | null;
  groups: string | null;
  householdId: string | null;
};

export type CustomFieldType = 'TEXT' | 'NUMBER' | 'DATE' | 'CHOICE';
export type CustomField = { id: string; name: string; type: CustomFieldType; options: string[]; position: number };

export type GroupRef = { id: string; name: string; archivedAt: string | null };
export type FunctionRef = { id: string; name: string; leader: boolean };

export type HouseholdMember = { id: string; displayName: string; birthDate: string | null; email: string | null; manual: boolean };
export type Household = {
  id: string;
  street: string | null;
  postalCode: string | null;
  city: string | null;
  recipientId: string | null;
  recipientChosen: boolean;
  members: HouseholdMember[];
  /** False if the invoice recipient has no e-mail (missing in older backends). */
  recipientHasEmail?: boolean;
  /** Oldest adult with e-mail, suggested when the recipient has none. */
  suggestedRecipientId?: string | null;
};
export type Suggestion = {
  id: string;
  memberA: HouseholdMember;
  memberB: HouseholdMember;
  street: string | null;
  postalCode: string | null;
  city: string | null;
};
export type HouseholdNotice = { id: string; memberId: string; displayName: string; kind: string; createdAt: string };
export type HouseholdOverview = { households: Household[]; suggestions: Suggestion[]; notices: HouseholdNotice[] };

export type ImportProfile = 'CLUBDESK' | 'CLUBNESH';
export type RowAction = 'NEW' | 'CHANGED' | 'UNCHANGED' | 'ERROR';
export type RowResult = {
  line: number;
  action: RowAction;
  name: string | null;
  changes: string[] | null;
  errors: Record<string, string> | null;
  duplicateOf: string | null;
};
export type ImportPreview = {
  id: string;
  fileName: string;
  profile: ImportProfile;
  charset: string;
  separator: string;
  rows: number;
  importable: number;
  created: number;
  updated: number;
  unchanged: number;
  errors: RowResult[];
  duplicates: RowResult[];
  changes: RowResult[];
};
export type ImportProtocol = {
  id: string;
  fileName: string;
  profile: ImportProfile;
  status: string;
  created: number | null;
  updated: number | null;
  unchanged: number | null;
  skipped: number | null;
  errorCount: number | null;
  errors: { line: number; errors: Record<string, string> }[];
  createdAt: string;
  confirmedAt: string | null;
  userEmail: string | null;
};

export type RemarkTarget = 'GUARDIAN' | 'CUSTOM_FIELD' | 'REMARK';
export type RemarkKey = { key: string; target: RemarkTarget; value: string | null };

/** List filters as query parameters of `GET /api/members` (custom fields as `cf.<name>`). */
export type MemberFilter = {
  q?: string;
  status?: MemberStatus | 'ALL' | '';
  groupId?: string;
  functionId?: string;
  birthYear?: string;
  householdId?: string;
  custom?: Record<string, string>;
  /** Members without e-mail (for children also without e-mail of the first guardian). */
  missingEmail?: boolean;
};

export function filterQuery(filter: MemberFilter): Query {
  const query: Query = {
    q: filter.q?.trim(),
    status: filter.status,
    groupId: filter.groupId,
    functionId: filter.functionId,
    birthYear: filter.birthYear?.trim(),
    householdId: filter.householdId,
    missingEmail: filter.missingEmail || undefined,
  };
  for (const [name, value] of Object.entries(filter.custom ?? {})) {
    if (value.trim()) query[`cf.${name}`] = value.trim();
  }
  return query;
}

export function emptyMember(): MemberData {
  return {
    id: null, number: null, externalId: null, displayName: null, salutation: null, title: null, firstName: null,
    lastName: null, company: null, street: null, addressExtra: null, postalCode: null, city: null, country: null,
    nationality: null, phonePrivate: null, phoneMobile: null, phoneBusiness: null, fax: null, email: null,
    emailAlt: null, gender: null, birthDate: null, civilStatus: null, entryDate: null, exitDate: null,
    status: 'ACTIVE', remarks: null, website: null, neverRemind: false, shipping: 'EMAIL', iban: null, bic: null,
    accountHolder: null, guardians: [], customFields: {}, groups: [], householdId: null,
  };
}

export const membersApi = {
  list: (filter: MemberFilter) => api.get<MemberRow[]>('/api/members', filterQuery(filter)),
  export: (filter: MemberFilter, fileName: string) => downloadFile('/api/members/export', fileName, filterQuery(filter)),
  get: (id: string) => api.get<MemberData>(`/api/members/${id}`),
  create: (member: MemberData) => api.post<MemberData>('/api/members', member),
  update: (id: string, member: MemberData) => api.put<MemberData>(`/api/members/${id}`, member),
  remove: (id: string) => api.delete<{ deleted: boolean; anonymized: boolean }>(`/api/members/${id}`),
  inviteTrainer: (id: string, email: string | null) =>
    api.post<{ id: string; name: string }[]>(`/api/members/${id}/invite-trainer`, { email }),

  customFields: () => api.get<CustomField[]>('/api/custom-fields'),
  createCustomField: (name: string, type: CustomFieldType, options: string[]) =>
    api.post<CustomField>('/api/custom-fields', { name, type, options }),
  deleteCustomField: (id: string) => api.delete(`/api/custom-fields/${id}`),
  groups: () => api.get<GroupRef[]>('/api/groups'),
  functions: () => api.get<FunctionRef[]>('/api/functions'),

  households: () => api.get<HouseholdOverview>('/api/households'),
  createHousehold: (memberIds: string[]) => api.post<HouseholdOverview>('/api/households', { memberIds }),
  detectHouseholds: () => api.post<HouseholdOverview>('/api/households/detect'),
  confirmSuggestion: (id: string) => api.post<HouseholdOverview>(`/api/households/suggestions/${id}/confirm`),
  rejectSuggestion: (id: string) => api.post<HouseholdOverview>(`/api/households/suggestions/${id}/reject`),
  addToHousehold: (id: string, memberId: string) => api.post<HouseholdOverview>(`/api/households/${id}/members`, { memberId }),
  removeFromHousehold: (id: string, memberId: string) => api.delete<HouseholdOverview>(`/api/households/${id}/members/${memberId}`),
  setRecipient: (id: string, memberId: string) => api.put<HouseholdOverview>(`/api/households/${id}/recipient`, { memberId }),
  dismissNotice: (id: string) => api.delete(`/api/households/notices/${id}`),

  /** Multipart upload (`file`); the server detects the profile (Clubdesk or ClubNesh) from the header row. */
  uploadImport: (asset: DocumentPickerAsset) => {
    const form = new FormData();
    appendPickedFile(form, 'file', asset);
    return api.upload<ImportPreview>('/api/member-imports', form);
  },
  confirmImport: (id: string, skipLines: number[]) =>
    api.post<ImportProtocol>(`/api/member-imports/${id}/confirm`, { skipLines }),
  discardImport: (id: string) => api.delete(`/api/member-imports/${id}`),
  protocols: () => api.get<ImportProtocol[]>('/api/member-imports'),
  remarkKeys: () => api.get<RemarkKey[]>('/api/member-imports/remark-keys'),
  saveRemarkKeys: (keys: RemarkKey[]) => api.put<RemarkKey[]>('/api/member-imports/remark-keys', keys),
};
