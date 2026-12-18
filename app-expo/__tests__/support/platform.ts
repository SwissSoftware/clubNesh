import { Platform } from 'react-native';

/** Lets a test render the web variant (jest-expo runs as iOS); restored after each test. */
export function runAsWeb(): void {
  let restore: (() => void) | null = null;
  beforeEach(() => {
    const original = Platform.OS;
    Object.defineProperty(Platform, 'OS', { value: 'web', configurable: true, writable: true });
    restore = () => Object.defineProperty(Platform, 'OS', { value: original, configurable: true, writable: true });
  });
  afterEach(() => restore?.());
}
