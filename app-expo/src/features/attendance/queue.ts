/**
 * Offline queue for attendance changes (spec attendance-tracking "Erfassung bei schlechter Verbindung", design
 * decision 6). Every change is stored first, then sent in order via the idempotent
 * `PUT /api/trainings/{id}/attendance/{memberId}`. Network errors and 5xx are retried with exponential backoff;
 * permanent rejections (4xx) are dropped and reported. Plain TypeScript without React, so it can be unit tested with
 * injected storage, clock, sender and timer.
 */

export type AttendanceStatus = 'PRESENT' | 'EXCUSED' | 'ABSENT';

export type QueueEntry = {
  id: string;
  trainingId: string;
  memberId: string;
  status: AttendanceStatus;
  /** Time of the tap (ISO); the server keeps the newest one. */
  recordedAt: string;
  /** Shown when the entry is rejected, e.g. "Lea Muster, 18.12.2026". */
  label?: string;
  attempts: number;
};

export type NewEntry = Pick<QueueEntry, 'trainingId' | 'memberId' | 'status' | 'label'>;

export type Rejection = { entry: QueueEntry; status: number; message: string };

export type QueueSnapshot = {
  entries: readonly QueueEntry[];
  rejections: readonly Rejection[];
  /** True while a request is under way. */
  sending: boolean;
  /** Epoch ms of the next automatic retry, or null. */
  nextRetryAt: number | null;
  loaded: boolean;
};

export type KeyValueStorage = {
  getItem(key: string): Promise<string | null>;
  setItem(key: string, value: string): Promise<void>;
};

export type Timer = {
  set(callback: () => void, ms: number): unknown;
  clear(handle: unknown): void;
};

/** What the sender throws: `status` 0 = no connection (like `ApiError`). */
export type SendError = { status?: number; detail?: string; message?: string };

export type QueueOptions = {
  storage: KeyValueStorage;
  /** Entries belong to one user in one club; another login on the same device never sees them. */
  scope: { userId: string; clubId: string };
  send: (entry: QueueEntry) => Promise<unknown>;
  now?: () => number;
  timer?: Timer;
  minDelayMs?: number;
  maxDelayMs?: number;
};

const defaultTimer: Timer = {
  set: (callback, ms) => setTimeout(callback, ms),
  clear: (handle) => clearTimeout(handle as ReturnType<typeof setTimeout>),
};

export function queueKey(scope: { userId: string; clubId: string }): string {
  return `clubnesh.attendanceQueue.v1.${scope.userId}.${scope.clubId}`;
}

/** Network errors, timeouts, rate limits, server errors and 401 (token renewed after login) are worth retrying. */
export function isRetryable(error: unknown): boolean {
  const status = (error as SendError | null)?.status;
  if (typeof status !== 'number') return true;
  return status === 0 || status === 401 || status === 408 || status === 429 || status >= 500;
}

let counter = 0;

export class AttendanceQueue {
  private entries: QueueEntry[] = [];
  private rejections: Rejection[] = [];
  private sending = false;
  private inFlight: QueueEntry | null = null;
  private loaded = false;
  private disposed = false;
  private failures = 0;
  private retryHandle: unknown = null;
  private nextRetryAt: number | null = null;
  private started = false;
  private listeners = new Set<() => void>();
  private sentListeners = new Set<(entry: QueueEntry, result: unknown) => void>();
  private snapshot: QueueSnapshot;
  private readonly key: string;
  private readonly loading: Promise<void>;
  private finishLoading: () => void = () => undefined;
  private writes: Promise<void>;
  private readonly now: () => number;
  private readonly timer: Timer;
  private readonly minDelay: number;
  private readonly maxDelay: number;

  constructor(private readonly options: QueueOptions) {
    this.key = queueKey(options.scope);
    this.now = options.now ?? Date.now;
    this.timer = options.timer ?? defaultTimer;
    this.minDelay = options.minDelayMs ?? 1_000;
    this.maxDelay = options.maxDelayMs ?? 60_000;
    this.snapshot = this.buildSnapshot();
    this.loading = new Promise((resolve) => {
      this.finishLoading = resolve;
    });
    // Writes wait for the load, so a change made during start-up never overwrites stored entries.
    this.writes = this.loading;
  }

  /** Loads the stored entries (first call) and resumes sending; also undoes {@link dispose}. */
  start(): Promise<void> {
    this.disposed = false;
    if (!this.started) {
      this.started = true;
      void this.load();
    } else {
      void this.flush();
    }
    return this.loading;
  }

  /** Resolves once the stored entries are loaded. */
  ready(): Promise<void> {
    return this.loading;
  }

  getSnapshot = (): QueueSnapshot => this.snapshot;

  subscribe = (listener: () => void): (() => void) => {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  };

  /** Called for every entry the server accepted, with its answer (`applied` false if a newer one was stored). */
  onSent(listener: (entry: QueueEntry, result: unknown) => void): () => void {
    this.sentListeners.add(listener);
    return () => this.sentListeners.delete(listener);
  }

  /** Stores changes (time of the tap = now) and starts sending; resolves when they are persisted. */
  enqueue(changes: NewEntry | NewEntry[]): Promise<void> {
    const list = Array.isArray(changes) ? changes : [changes];
    if (list.length === 0) return Promise.resolve();
    const recordedAt = new Date(this.now()).toISOString();
    for (const change of list) {
      // An older unsent change of the same entry is obsolete (the newest wins anyway); the one in flight stays.
      this.entries = this.entries.filter(
        (e) => e === this.inFlight || e.trainingId !== change.trainingId || e.memberId !== change.memberId,
      );
      this.entries.push({ ...change, id: `${this.now()}-${++counter}`, recordedAt, attempts: 0 });
    }
    this.changed();
    const persisted = this.persist();
    void this.loading.then(() => this.flush());
    return persisted;
  }

  /** Sends now instead of waiting for the backoff (app back in the foreground, browser online again). */
  retryNow(): void {
    if (this.disposed) return;
    this.cancelRetry();
    this.failures = 0;
    void this.flush();
  }

  dismissRejections(): void {
    this.rejections = [];
    this.changed();
  }

  /** Stops sending and timers; the stored entries stay for the next start or login. */
  dispose(): void {
    this.disposed = true;
    this.cancelRetry();
  }

  /** Sends all entries in order; stops at the first temporary failure and schedules a retry. */
  async flush(): Promise<void> {
    await this.loading;
    if (this.sending || this.disposed || this.retryHandle !== null) return;
    this.sending = true;
    this.changed();
    try {
      while (this.entries.length > 0 && !this.disposed) {
        const entry = this.entries[0];
        this.inFlight = entry;
        try {
          const result = await this.options.send(entry);
          this.inFlight = null;
          this.remove(entry);
          this.failures = 0;
          for (const listener of this.sentListeners) listener(entry, result);
        } catch (error) {
          this.inFlight = null;
          if (isRetryable(error)) {
            entry.attempts += 1;
            this.failures += 1;
            this.scheduleRetry();
            await this.persist();
            return;
          }
          const problem = error as SendError;
          this.remove(entry);
          this.rejections = [
            ...this.rejections,
            { entry, status: problem.status ?? 0, message: problem.detail || problem.message || '' },
          ];
        }
        await this.persist();
        this.changed();
      }
    } finally {
      this.sending = false;
      this.changed();
    }
  }

  /** Delay of the n-th failure in a row: 1 s, 2 s, 4 s, … up to the cap. */
  delayFor(failures: number): number {
    return Math.min(this.maxDelay, this.minDelay * 2 ** Math.max(0, failures - 1));
  }

  // ---------------------------------------------------------------- internals

  private async load(): Promise<void> {
    try {
      const raw = await this.options.storage.getItem(this.key);
      const stored = raw ? (JSON.parse(raw) as QueueEntry[]) : [];
      if (Array.isArray(stored)) {
        const fresh = new Set(this.entries.map((e) => `${e.trainingId}/${e.memberId}`));
        this.entries = [...stored.filter((e) => !fresh.has(`${e.trainingId}/${e.memberId}`)), ...this.entries];
      }
    } catch {
      // Unreadable data is ignored rather than blocking attendance recording.
    }
    this.loaded = true;
    this.finishLoading();
    this.changed();
    void this.flush();
  }

  private persist(): Promise<void> {
    this.writes = this.writes
      .then(() => this.options.storage.setItem(this.key, JSON.stringify(this.entries)))
      .catch(() => undefined);
    return this.writes;
  }

  private remove(entry: QueueEntry): void {
    this.entries = this.entries.filter((e) => e !== entry);
  }

  private scheduleRetry(): void {
    const delay = this.delayFor(this.failures);
    this.nextRetryAt = this.now() + delay;
    this.retryHandle = this.timer.set(() => {
      this.retryHandle = null;
      this.nextRetryAt = null;
      void this.flush();
    }, delay);
  }

  private cancelRetry(): void {
    if (this.retryHandle !== null) this.timer.clear(this.retryHandle);
    this.retryHandle = null;
    this.nextRetryAt = null;
  }

  private buildSnapshot(): QueueSnapshot {
    return {
      entries: [...this.entries],
      rejections: this.rejections,
      sending: this.sending,
      nextRetryAt: this.nextRetryAt,
      loaded: this.loaded,
    };
  }

  private changed(): void {
    this.snapshot = this.buildSnapshot();
    for (const listener of this.listeners) listener();
  }
}
