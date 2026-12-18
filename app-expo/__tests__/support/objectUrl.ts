/** Replaces `URL.createObjectURL`/`revokeObjectURL` with counters (`blob:1`, `blob:2`, …) for each test. */
export function mockObjectUrls() {
  const state = { created: [] as string[], revoked: [] as string[] };
  const original = { create: URL.createObjectURL, revoke: URL.revokeObjectURL };
  beforeEach(() => {
    state.created.length = 0;
    state.revoked.length = 0;
    URL.createObjectURL = jest.fn(() => {
      const url = `blob:${state.created.length + 1}`;
      state.created.push(url);
      return url;
    });
    URL.revokeObjectURL = jest.fn((url: string) => {
      state.revoked.push(url);
    });
  });
  afterEach(() => {
    URL.createObjectURL = original.create;
    URL.revokeObjectURL = original.revoke;
  });
  return state;
}
