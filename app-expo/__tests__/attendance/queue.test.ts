import { AttendanceQueue, queueKey, type KeyValueStorage, type QueueEntry, type Timer } from '@/features/attendance/queue';

/** In-memory storage shared between queue instances, like AsyncStorage across an app restart. */
function memoryStorage(): KeyValueStorage & { data: Map<string, string> } {
  const data = new Map<string, string>();
  return {
    data,
    getItem: async (key) => data.get(key) ?? null,
    setItem: async (key, value) => {
      data.set(key, value);
    },
  };
}

/** Timer that only fires when the test says so. */
function manualTimer(): Timer & { pending: { ms: number; fire: () => void }[]; fireAll: () => void } {
  const pending: { ms: number; fire: () => void; handle: number }[] = [];
  let next = 0;
  return {
    pending,
    set(callback, ms) {
      const handle = ++next;
      pending.push({ ms, fire: callback, handle });
      return handle;
    },
    clear(handle) {
      const index = pending.findIndex((p) => p.handle === handle);
      if (index >= 0) pending.splice(index, 1);
    },
    fireAll() {
      for (const p of pending.splice(0)) p.fire();
    },
  };
}

/** Sender that fails with "no connection" while `online` is false. */
function network() {
  const state = { online: false, sent: [] as QueueEntry[], reject: null as null | ((e: QueueEntry) => unknown) };
  const send = jest.fn(async (entry: QueueEntry) => {
    if (!state.online) throw { status: 0, detail: '' };
    const rejection = state.reject?.(entry);
    if (rejection) throw rejection;
    state.sent.push(entry);
    return { entry: { memberId: entry.memberId, status: entry.status }, applied: true };
  });
  return { state, send };
}

const settle = async () => {
  for (let i = 0; i < 20; i++) await Promise.resolve();
};

const scope = { userId: 'user-1', clubId: 'club-a' };
const change = (memberId: string, status: 'PRESENT' | 'EXCUSED' | 'ABSENT' = 'PRESENT') => ({ trainingId: 't1', memberId, status });

describe('AttendanceQueue', () => {
  it('keeps entries during a network failure, retries with capped backoff and sends in order afterwards', async () => {
    const storage = memoryStorage();
    const timer = manualTimer();
    const net = network();
    let now = Date.parse('2026-12-18T18:00:00Z');
    const queue = new AttendanceQueue({ storage, scope, send: net.send, timer, now: () => now, minDelayMs: 1000, maxDelayMs: 8000 });
    await queue.start();

    await queue.enqueue(change('m1'));
    now += 1000;
    await queue.enqueue([change('m2'), change('m3', 'ABSENT')]);
    await settle();

    expect(queue.getSnapshot().entries.map((e) => e.memberId)).toEqual(['m1', 'm2', 'm3']);
    expect(queue.getSnapshot().entries[0].recordedAt).toBe('2026-12-18T18:00:00.000Z');
    expect(JSON.parse(storage.data.get(queueKey(scope))!)).toHaveLength(3);

    // Backoff doubles up to the cap: 1 s, 2 s, 4 s, 8 s, 8 s.
    const delays: number[] = [];
    for (let i = 0; i < 5; i++) {
      expect(timer.pending).toHaveLength(1);
      delays.push(timer.pending[0].ms);
      timer.fireAll();
      await settle();
    }
    expect(delays).toEqual([1000, 2000, 4000, 8000, 8000]);
    expect(net.state.sent).toEqual([]);

    net.state.online = true;
    timer.fireAll();
    await settle();

    expect(net.state.sent.map((e) => e.memberId)).toEqual(['m1', 'm2', 'm3']);
    expect(queue.getSnapshot().entries).toEqual([]);
    expect(JSON.parse(storage.data.get(queueKey(scope))!)).toEqual([]);
    expect(timer.pending).toHaveLength(0);
  });

  it('survives a restart and resumes sending', async () => {
    const storage = memoryStorage();
    const offline = network();
    const first = new AttendanceQueue({ storage, scope, send: offline.send, timer: manualTimer() });
    await first.start();
    await first.enqueue([change('m1'), change('m2', 'EXCUSED')]);
    first.dispose();

    const online = network();
    online.state.online = true;
    const second = new AttendanceQueue({ storage, scope, send: online.send, timer: manualTimer() });
    expect(second.getSnapshot().loaded).toBe(false);
    await second.start();
    await settle();

    expect(online.state.sent.map((e) => [e.memberId, e.status])).toEqual([
      ['m1', 'PRESENT'],
      ['m2', 'EXCUSED'],
    ]);
    expect(second.getSnapshot().entries).toEqual([]);
  });

  it('sends immediately when asked (foreground / online again) instead of waiting for the backoff', async () => {
    const timer = manualTimer();
    const net = network();
    const queue = new AttendanceQueue({ storage: memoryStorage(), scope, send: net.send, timer });
    await queue.start();
    await queue.enqueue(change('m1'));
    await settle();
    expect(timer.pending).toHaveLength(1);

    net.state.online = true;
    queue.retryNow();
    await settle();

    expect(net.state.sent).toHaveLength(1);
    expect(timer.pending).toHaveLength(0);
  });

  it('drops permanent rejections (4xx), reports them and goes on with the next entry', async () => {
    const net = network();
    net.state.online = true;
    net.state.reject = (e) => (e.memberId === 'm1' ? { status: 403, detail: 'Korrekturfrist abgelaufen' } : null);
    const queue = new AttendanceQueue({ storage: memoryStorage(), scope, send: net.send, timer: manualTimer() });
    await queue.start();

    await queue.enqueue([
      { ...change('m1'), label: 'Lea Muster, 01.12.2026' },
      change('m2'),
    ]);
    await settle();

    expect(net.state.sent.map((e) => e.memberId)).toEqual(['m2']);
    expect(net.send).toHaveBeenCalledTimes(2);
    const { rejections, entries } = queue.getSnapshot();
    expect(entries).toEqual([]);
    expect(rejections).toHaveLength(1);
    expect(rejections[0]).toMatchObject({ status: 403, message: 'Korrekturfrist abgelaufen', entry: { memberId: 'm1', label: 'Lea Muster, 01.12.2026' } });

    queue.dismissRejections();
    expect(queue.getSnapshot().rejections).toEqual([]);
  });

  it('retries server errors (5xx)', async () => {
    const timer = manualTimer();
    let fail = true;
    const send = jest.fn(async () => {
      if (fail) throw { status: 503 };
      return {};
    });
    const queue = new AttendanceQueue({ storage: memoryStorage(), scope, send, timer });
    await queue.start();
    await queue.enqueue(change('m1'));
    await settle();
    expect(queue.getSnapshot().entries[0].attempts).toBe(1);

    fail = false;
    timer.fireAll();
    await settle();
    expect(send).toHaveBeenCalledTimes(2);
    expect(queue.getSnapshot().entries).toEqual([]);
  });

  it('never sends entries of another user or club', async () => {
    const storage = memoryStorage();
    const offline = network();
    const anna = new AttendanceQueue({ storage, scope, send: offline.send, timer: manualTimer() });
    await anna.start();
    await anna.enqueue(change('m1'));
    anna.dispose();

    for (const other of [{ userId: 'user-2', clubId: 'club-a' }, { userId: 'user-1', clubId: 'club-b' }]) {
      const net = network();
      net.state.online = true;
      const queue = new AttendanceQueue({ storage, scope: other, send: net.send, timer: manualTimer() });
      await queue.start();
      await settle();
      expect(net.send).not.toHaveBeenCalled();
      expect(queue.getSnapshot().entries).toEqual([]);
    }
    expect(JSON.parse(storage.data.get(queueKey(scope))!)).toHaveLength(1);
  });

  it('keeps only the newest unsent change per member and notifies about accepted entries', async () => {
    const net = network();
    let now = 1_000_000;
    const queue = new AttendanceQueue({ storage: memoryStorage(), scope, send: net.send, timer: manualTimer(), now: () => now });
    const sent = jest.fn();
    queue.onSent(sent);
    await queue.start();

    await queue.enqueue(change('m1', 'PRESENT'));
    now += 5000;
    await queue.enqueue(change('m1', 'ABSENT'));
    await settle();
    expect(queue.getSnapshot().entries.map((e) => e.status)).toEqual(['ABSENT']);

    net.state.online = true;
    queue.retryNow();
    await settle();
    expect(net.state.sent).toHaveLength(1);
    expect(sent).toHaveBeenCalledWith(expect.objectContaining({ memberId: 'm1', status: 'ABSENT' }), expect.anything());
  });

  it('keeps changes made while the stored entries are still loading', async () => {
    const storage = memoryStorage();
    storage.data.set(queueKey(scope), JSON.stringify([{ id: 'old', trainingId: 't1', memberId: 'm1', status: 'PRESENT', recordedAt: '2026-12-18T17:00:00.000Z', attempts: 2 }]));
    const net = network();
    const queue = new AttendanceQueue({ storage, scope, send: net.send, timer: manualTimer() });
    const persisted = queue.enqueue(change('m2'));
    await queue.start();
    await persisted;
    await settle();

    expect(queue.getSnapshot().entries.map((e) => e.memberId)).toEqual(['m1', 'm2']);
    expect(JSON.parse(storage.data.get(queueKey(scope))!).map((e: QueueEntry) => e.memberId)).toEqual(['m1', 'm2']);
  });
});
