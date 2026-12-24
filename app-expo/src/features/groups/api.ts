/**
 * Shapes and calls of `GroupController` and `TrainingController` (backend packages `ch.clubnesh.group` and
 * `ch.clubnesh.training`). Times are `HH:mm` or `HH:mm:ss`, dates ISO.
 */
import { api } from '@/api/client';
import type { Role } from '@/auth/types';
import type { Gender } from '@/features/members/api';

export type GroupType = 'TRAINING' | 'ORGANIZATION';

export type Trainer = { userId: string; email: string; displayName: string | null };

export type Group = {
  id: string;
  name: string;
  type: GroupType;
  description: string | null;
  season: string | null;
  location: string | null;
  archivedAt: string | null;
  trainers: Trainer[];
  memberCount: number;
  leaders: string[];
};

export type GroupInput = {
  name: string;
  type: GroupType;
  description: string | null;
  season: string | null;
  location: string | null;
};

export type GuardianContact = { relation: string | null; name: string | null; phone: string | null; email: string | null };

/** What a trainer sees of a group member: no address, no invoices. */
export type GroupMember = {
  membershipId: string;
  memberId: string;
  number: number;
  displayName: string;
  firstName: string | null;
  lastName: string | null;
  birthYear: number | null;
  phonePrivate: string | null;
  phoneMobile: string | null;
  email: string | null;
  guardians: GuardianContact[];
  remarks: string | null;
  customFields: Record<string, string> | null;
  functionId: string | null;
  function: string | null;
  leader: boolean;
  validFrom: string;
  validTo: string | null;
};

/** `POST /api/groups/{id}/new-member`: a new member entered in the group. */
export type NewGroupMember = {
  firstName: string | null;
  lastName: string | null;
  birthDate: string | null;
  gender: Gender | null;
  street: string | null;
  addressExtra: string | null;
  postalCode: string | null;
  city: string | null;
  phoneMobile: string | null;
  phonePrivate: string | null;
  email: string | null;
  guardians: GuardianContact[];
  customFields: Record<string, string>;
  remarks: string | null;
  functionId: string | null;
  validFrom: string | null;
  /** Create the member even if he may exist already. */
  allowDuplicate: boolean;
};

/** Property `duplicate` of the 409 answer: a member who may be the same person. */
export type Duplicate =
  | { state: 'ASSIGNABLE'; memberId: string; displayName: string; number: number }
  | { state: 'IN_GROUP' | 'LEFT'; displayName: string; number: number }
  /** Same name only; trainers get no data of the existing member. */
  | { state: 'NAME_ONLY'; displayName?: undefined; number?: undefined };

export type GroupDetail = { group: Group; leaders: GroupMember[]; participants: GroupMember[] };

export type GroupFunction = { id: string; name: string; leader: boolean; usage: number };

export type Series = {
  id: string;
  groupId: string;
  /** ISO weekday, 1 = Monday … 7 = Sunday. */
  weekday: number;
  startTime: string;
  endTime: string;
  location: string | null;
  validFrom: string;
  validTo: string;
  generatedUntil: string | null;
};

export type SeriesInput = {
  weekday: number | null;
  startTime: string | null;
  endTime: string | null;
  location: string | null;
  validFrom: string | null;
  validTo: string | null;
};

export type Training = {
  id: string;
  groupId: string;
  groupName: string;
  seriesId: string | null;
  date: string;
  startTime: string;
  endTime: string;
  location: string | null;
  cancelled: boolean;
  cancelReason: string | null;
  closureId: string | null;
};

export type TrainingInput = { date: string | null; startTime: string | null; endTime: string | null; location: string | null };

export type Closure = { id: string; label: string; fromDate: string; toDate: string };

/** `GET /api/users` (admin): users of the club. */
export type ClubUser = { id: string; email: string; displayName: string | null; invitationPending: boolean; roles: Role[] };

/** `GET /api/members` row (admin/treasurer), used to find a member to add. */
export type MemberRow = {
  id: string;
  number: number;
  displayName: string;
  status: string;
  birthDate: string | null;
  groups: string | null;
};

export const groupsApi = {
  list: (archived: boolean) => api.get<Group[]>('/api/groups', { archived }),
  get: (id: string) => api.get<GroupDetail>(`/api/groups/${id}`),
  create: (input: GroupInput) => api.post<Group>('/api/groups', input),
  update: (id: string, input: GroupInput) => api.put<Group>(`/api/groups/${id}`, input),
  archive: (id: string, archived: boolean) => api.post<Group>(`/api/groups/${id}/${archived ? 'archive' : 'unarchive'}`),

  addMember: (id: string, memberId: string, functionId: string | null, validFrom: string | null) =>
    api.post<GroupMember>(`/api/groups/${id}/members`, { memberId, functionId, validFrom }),
  createMember: (id: string, input: NewGroupMember) => api.post<GroupMember>(`/api/groups/${id}/new-member`, input),
  setFunction: (id: string, membershipId: string, functionId: string | null) =>
    api.put<GroupMember>(`/api/groups/${id}/members/${membershipId}`, { functionId }),
  removeMember: (id: string, membershipId: string, date: string | null) =>
    api.delete(`/api/groups/${id}/members/${membershipId}`, { date }),

  addTrainer: (id: string, userId: string) => api.post<Group>(`/api/groups/${id}/trainers`, { userId }),
  removeTrainer: (id: string, userId: string) => api.delete<Group>(`/api/groups/${id}/trainers/${userId}`),
  users: () => api.get<ClubUser[]>('/api/users'),
  searchMembers: (q: string) => api.get<MemberRow[]>('/api/members', { q }),

  functions: () => api.get<GroupFunction[]>('/api/functions'),
  createFunction: (name: string, leader: boolean) => api.post<GroupFunction>('/api/functions', { name, leader }),
  updateFunction: (id: string, name: string, leader: boolean) => api.put<GroupFunction>(`/api/functions/${id}`, { name, leader }),
  deleteFunction: (id: string) => api.delete(`/api/functions/${id}`),
};

export const trainingsApi = {
  series: (groupId: string) => api.get<Series[]>(`/api/groups/${groupId}/series`),
  createSeries: (groupId: string, input: SeriesInput) => api.post<Series>(`/api/groups/${groupId}/series`, input),
  /** Changes the series from `from` on (server default today); earlier trainings stay. */
  changeSeries: (id: string, from: string | null, input: SeriesInput) => api.put<Series>(`/api/series/${id}`, input, { from }),
  deleteSeries: (id: string) => api.delete(`/api/series/${id}`),

  list: (groupId: string, from: string, to: string) => api.get<Training[]>(`/api/groups/${groupId}/trainings`, { from, to }),
  create: (groupId: string, input: TrainingInput) => api.post<Training>(`/api/groups/${groupId}/trainings`, input),
  update: (id: string, input: TrainingInput) => api.put<Training>(`/api/trainings/${id}`, input),
  cancel: (id: string, reason: string) => api.post<Training>(`/api/trainings/${id}/cancel`, { reason }),
  uncancel: (id: string) => api.post<Training>(`/api/trainings/${id}/uncancel`),
  upcoming: (days: number) => api.get<Training[]>('/api/trainings/upcoming', { days }),

  closures: () => api.get<Closure[]>('/api/closures'),
  createClosure: (label: string, fromDate: string | null, toDate: string | null) =>
    api.post<Closure>('/api/closures', { label, fromDate, toDate }),
  deleteClosure: (id: string) => api.delete(`/api/closures/${id}`),
};
