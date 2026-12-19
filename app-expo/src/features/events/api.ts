/**
 * Shapes and calls of `EventController` (admin, `/api/events`) and `PublicEventController` (`/api/public/**`, no
 * login) of the backend package `ch.clubnesh.event`. Times are ISO instants; the app shows them in Swiss time.
 */
import { ApiError, api, buildUrl, toApiError, type Query } from '@/api/client';
import { useLoad } from '@/lib/useLoad';

export type EventStatus = 'DRAFT' | 'PUBLISHED' | 'CLOSED' | 'CANCELLED';

export type EventSummary = {
  id: string;
  title: string;
  location: string | null;
  startsAt: string;
  endsAt: string;
  signupDeadline: string | null;
  status: EventStatus;
  shiftCount: number;
  taken: number;
  needed: number;
};

/** A helper's entry. `memberId`/`memberName` are set when the e-mail belongs to a member (or a member's guardian). */
export type Signup = {
  id: string;
  firstName: string | null;
  lastName: string | null;
  email: string | null;
  phone: string | null;
  comment: string | null;
  source: 'PUBLIC' | 'ADMIN';
  createdAt: string;
  memberId: string | null;
  memberName: string | null;
  memberMatch: 'MEMBER' | 'GUARDIAN' | null;
};

export type Shift = {
  id: string;
  task: string;
  description: string | null;
  startsAt: string;
  endsAt: string;
  needed: number;
  position: number;
  taken: number;
  signups: Signup[];
};

export type EventDetail = {
  id: string;
  title: string;
  description: string | null;
  location: string | null;
  startsAt: string;
  endsAt: string;
  signupDeadline: string | null;
  status: EventStatus;
  publicToken: string;
  /** Link for helpers (`<app>/e/<token>`). */
  publicUrl: string;
  /** Set once the helpers' personal data was deleted (90 days after the end). */
  purgedAt: string | null;
  createdAt: string;
  taken: number;
  needed: number;
  shifts: Shift[];
};

export type EventInput = {
  title: string;
  description: string | null;
  location: string | null;
  startsAt: string;
  endsAt: string;
  signupDeadline: string | null;
};

export type ShiftInput = {
  task: string;
  description: string | null;
  startsAt: string;
  endsAt: string;
  needed: number;
};

export type AdminSignupInput = {
  firstName: string | null;
  lastName: string | null;
  email: string | null;
  phone: string | null;
  comment: string | null;
  sendMail: boolean;
};

const base = (id: string) => `/api/events/${encodeURIComponent(id)}`;

export const eventsApi = {
  list: () => api.get<EventSummary[]>('/api/events'),
  get: (id: string) => api.get<EventDetail>(base(id)),
  create: (input: EventInput) => api.post<EventDetail>('/api/events', input),
  update: (id: string, input: EventInput) => api.put<EventDetail>(base(id), input),
  remove: (id: string) => api.delete(base(id)),
  setStatus: (id: string, status: EventStatus) => api.post<EventDetail>(`${base(id)}/status`, { status }),
  renewLink: (id: string) => api.post<EventDetail>(`${base(id)}/token`),
  createShift: (id: string, input: ShiftInput) => api.post<Shift>(`${base(id)}/shifts`, input),
  updateShift: (id: string, shiftId: string, input: ShiftInput) =>
    api.put<Shift>(`${base(id)}/shifts/${encodeURIComponent(shiftId)}`, input),
  removeShift: (id: string, shiftId: string, notify: boolean) =>
    api.delete(`${base(id)}/shifts/${encodeURIComponent(shiftId)}`, { notify }),
  reorderShifts: (id: string, shiftIds: string[]) => api.put<EventDetail>(`${base(id)}/shift-order`, { shiftIds }),
  addSignup: (id: string, shiftId: string, input: AdminSignupInput) =>
    api.post<EventDetail>(`${base(id)}/shifts/${encodeURIComponent(shiftId)}/signups`, input),
  removeSignup: (id: string, signupId: string, notify: boolean) =>
    api.delete<EventDetail>(`${base(id)}/signups/${encodeURIComponent(signupId)}`, { notify }),
  csvPath: (id: string) => `${base(id)}/signups.csv`,
};

export function useEvents() {
  return useLoad(() => eventsApi.list(), []);
}

export function useEvent(id: string) {
  return useLoad(() => eventsApi.get(id), [id]);
}

// ---------------------------------------------------------------- public pages (no login)

export type PublicShift = {
  id: string;
  task: string;
  description: string | null;
  startsAt: string;
  endsAt: string;
  needed: number;
  taken: number;
  free: number;
  /** Free places and still before the deadline (or the start of the shift). */
  open: boolean;
};

export type PublicEvent = {
  clubName: string;
  hasLogo: boolean;
  title: string;
  description: string | null;
  location: string | null;
  startsAt: string;
  endsAt: string;
  signupDeadline: string | null;
  status: Exclude<EventStatus, 'DRAFT'>;
  acceptsSignups: boolean;
  /** Days after the event until the helpers' data is deleted, for the privacy notice. */
  retentionDays: number;
  shifts: PublicShift[];
};

export type SignupRequest = {
  firstName: string;
  lastName: string;
  email: string;
  phone: string;
  comment: string | null;
  consent: boolean;
  shiftIds: string[];
  /** Honeypot: hidden on the page, only bots fill it. */
  website: string;
};

export type SignedUpShift = { shiftId: string; task: string; startsAt: string; endsAt: string; canWithdraw: boolean };

export type SignupResult = { shifts: SignedUpShift[] };

export type PersonalView = {
  clubName: string;
  hasLogo: boolean;
  title: string;
  location: string | null;
  startsAt: string;
  endsAt: string;
  status: EventStatus;
  firstName: string | null;
  lastName: string | null;
  canWithdraw: boolean;
  shifts: SignedUpShift[];
};

/** Requests of the public pages: no session headers, even if someone is signed in on this device. */
async function open<T>(method: string, path: string, body?: unknown, query?: Query): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json, application/problem+json' };
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  let response: Response;
  try {
    response = await fetch(buildUrl(path, query), {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch {
    throw new ApiError(0, '');
  }
  if (!response.ok) throw await toApiError(response);
  const text = await response.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

const eventPath = (token: string) => `/api/public/events/${encodeURIComponent(token)}`;
const personalPath = (token: string) => `/api/public/signups/${encodeURIComponent(token)}`;

export const publicEventsApi = {
  get: (token: string) => open<PublicEvent>('GET', eventPath(token)),
  logoUrl: (token: string) => buildUrl(`${eventPath(token)}/logo`),
  signup: (token: string, request: SignupRequest) => open<SignupResult | undefined>('POST', `${eventPath(token)}/signups`, request),
  personal: (token: string) => open<PersonalView>('GET', personalPath(token)),
  personalLogoUrl: (token: string) => buildUrl(`${personalPath(token)}/logo`),
  withdraw: (token: string, shiftId: string) =>
    open<PersonalView>('DELETE', `${personalPath(token)}/shifts/${encodeURIComponent(shiftId)}`),
  withdrawAll: (token: string) => open<PersonalView>('DELETE', personalPath(token)),
};

export function usePublicEvent(token: string) {
  return useLoad(() => publicEventsApi.get(token), [token]);
}

export function usePersonalSignups(token: string) {
  return useLoad(() => publicEventsApi.personal(token), [token]);
}
