import { act } from '@testing-library/react-native';

/**
 * Stand-in for `useFocusEffect` of expo-router in `jest.mock('expo-router', ...)`: runs the callback once when the
 * screen mounts (first focus); `focusAgain()` simulates coming back to the screen, e.g. from another tab.
 */
const callbacks = new Set<() => void>();

export function mockUseFocusEffect(callback: () => void) {
  if (!callbacks.has(callback)) {
    callbacks.add(callback);
    callback();
  }
}

export async function focusAgain() {
  await act(async () => {
    callbacks.forEach((callback) => callback());
  });
}

export function resetFocus() {
  callbacks.clear();
}
