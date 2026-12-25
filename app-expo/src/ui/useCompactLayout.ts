import { useWindowDimensions } from 'react-native';

import { compactBreakpoint } from './theme';

/** True on small screens (e.g. phones); follows window resizing and rotation. */
export function useCompactLayout(): boolean {
  return useWindowDimensions().width < compactBreakpoint;
}
