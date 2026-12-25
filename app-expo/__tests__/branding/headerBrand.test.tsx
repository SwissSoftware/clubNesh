import { render, screen } from '@testing-library/react-native';

import { HeaderBrand } from '@/ui';

import { runAsWeb } from '../support/platform';
import { setWindowWidth, withWindowWidth } from '../support/window';

function sourceOf(testID: string): string {
  return JSON.stringify(screen.getByTestId(testID).props.source);
}

describe('ClubNesh logo in the header on the web', () => {
  runAsWeb();
  withWindowWidth();

  it('shows the logo with lettering on large screens', async () => {
    setWindowWidth(1280);
    await render(<HeaderBrand />);

    expect(screen.getByLabelText('ClubNesh')).toBeTruthy();
    expect(sourceOf('header-brand')).toContain('clubnesh-logo.png');
    expect(screen.getByTestId('header-brand')).toHaveStyle({ width: 112, height: 28 });
  });

  it('shows only the mark on small screens', async () => {
    setWindowWidth(375);
    await render(<HeaderBrand />);

    expect(screen.getByLabelText('ClubNesh')).toBeTruthy();
    expect(sourceOf('header-brand')).toContain('clubnesh-mark-96.png');
    expect(screen.getByTestId('header-brand')).toHaveStyle({ width: 28, height: 28 });
  });
});

describe('ClubNesh logo in the header of the apps', () => {
  withWindowWidth();

  it.each([375, 1280])('shows only the mark at %d px', async (width) => {
    setWindowWidth(width);
    await render(<HeaderBrand />);

    expect(screen.getByLabelText('ClubNesh')).toBeTruthy();
    expect(sourceOf('header-brand')).toContain('clubnesh-mark-96.png');
    expect(screen.getByTestId('header-brand')).toHaveStyle({ width: 28, height: 28 });
  });
});
