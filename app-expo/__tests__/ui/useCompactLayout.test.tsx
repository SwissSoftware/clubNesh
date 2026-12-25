import { Text } from 'react-native';
import { act, render, screen } from '@testing-library/react-native';

import { useCompactLayout } from '@/ui';

import { setWindowWidth, withWindowWidth } from '../support/window';

function Probe() {
  return <Text>{String(useCompactLayout())}</Text>;
}

describe('useCompactLayout', () => {
  withWindowWidth();

  it.each([
    [375, 'true'],
    [767, 'true'],
    [768, 'false'],
    [1280, 'false'],
  ])('at %d px is %s', async (width, expected) => {
    setWindowWidth(width);
    await render(<Probe />);
    expect(screen.getByText(expected)).toBeTruthy();
  });

  it('follows a change of the window width', async () => {
    setWindowWidth(1280);
    await render(<Probe />);
    await act(() => setWindowWidth(400));
    expect(screen.getByText('true')).toBeTruthy();
  });
});
