import { api } from '@/api/client';

import type { AttendanceStatus, QueueEntry } from './queue';

/** Shapes of `ch.clubnesh.attendance.AttendanceService` / `AttendanceReports`. */

export type AttendanceEntry = {
  memberId: string;
  number: number;
  displayName: string;
  firstName: string | null;
  lastName: string | null;
  birthYear: number | null;
  status: AttendanceStatus | null;
  recordedAt: string | null;
  /** E-mail of the user who set the status. */
  recordedBy: string | null;
  updatedAt: string | null;
};

export type Guest = { id: string; name: string; phone: string | null };

export type TrainerRef = { userId: string; email: string; displayName: string | null };

export type AttendanceList = {
  trainingId: string;
  groupId: string;
  groupName: string;
  date: string;
  startTime: string | null;
  endTime: string | null;
  location: string | null;
  cancelled: boolean;
  cancelReason: string | null;
  /** Whether the current user may still change the list (14-day limit for trainers). */
  editable: boolean;
  /** Training more than a day ahead: only "excused" is allowed. */
  onlyExcused: boolean;
  entries: AttendanceEntry[];
  guests: Guest[];
  trainers: TrainerRef[];
};

export type SetResult = { entry: AttendanceEntry; applied: boolean };

export type HistoryEntry = {
  oldStatus: AttendanceStatus | null;
  newStatus: AttendanceStatus;
  recordedAt: string;
  userEmail: string | null;
  changedAt: string;
};

export type MemberRate = {
  memberId: string;
  number: number;
  displayName: string;
  birthYear: number | null;
  trainings: number;
  present: number;
  excused: number;
  absent: number;
  notRecorded: number;
  /** Percent, null without trainings. */
  rate: number | null;
};

export type GroupReport = { groupId: string; from: string; to: string; trainings: number; members: MemberRate[] };

export type MemberTraining = {
  trainingId: string;
  groupId: string;
  groupName: string;
  date: string;
  startTime: string | null;
  status: AttendanceStatus | null;
};

export type MemberReport = { memberId: string; displayName: string; from: string; to: string; trainings: MemberTraining[] };

/** Only the parts of `GET /api/groups/{id}` used here. */
export type GroupInfo = { group: { id: string; name: string; trainers: TrainerRef[] } };

export const STATUSES: AttendanceStatus[] = ['PRESENT', 'EXCUSED', 'ABSENT'];

const training = (id: string) => `/api/trainings/${encodeURIComponent(id)}`;

export const attendanceApi = {
  list: (trainingId: string) => api.get<AttendanceList>(`${training(trainingId)}/attendance`),
  /** Used by the offline queue only. */
  send: (entry: QueueEntry) =>
    api.put<SetResult>(`${training(entry.trainingId)}/attendance/${encodeURIComponent(entry.memberId)}`, {
      status: entry.status,
      recordedAt: entry.recordedAt,
    }),
  history: (trainingId: string, memberId: string) =>
    api.get<HistoryEntry[]>(`${training(trainingId)}/attendance/${encodeURIComponent(memberId)}/history`),
  setTrainers: (trainingId: string, userIds: string[]) =>
    api.put<TrainerRef[]>(`${training(trainingId)}/trainers`, { userIds }),
  addGuest: (trainingId: string, name: string, phone: string) =>
    api.post<Guest>(`${training(trainingId)}/guests`, { name, phone: phone || null }),
  removeGuest: (trainingId: string, guestId: string) =>
    api.delete(`${training(trainingId)}/guests/${encodeURIComponent(guestId)}`),
  group: (groupId: string) => api.get<GroupInfo>(`/api/groups/${encodeURIComponent(groupId)}`),
  groupReport: (groupId: string, from: string, to: string) =>
    api.get<GroupReport>(`/api/groups/${encodeURIComponent(groupId)}/attendance-report`, { from, to }),
  exportPath: (groupId: string) => `/api/groups/${encodeURIComponent(groupId)}/attendance-export`,
  memberReport: (memberId: string, from: string, to: string) =>
    api.get<MemberReport>(`/api/members/${encodeURIComponent(memberId)}/attendance`, { from, to }),
};
