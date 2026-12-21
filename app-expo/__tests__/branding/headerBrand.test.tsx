import { render, screen } from '@testing-library/react-native';

import { HeaderBrand } from '@/ui';

import { runAsWeb } from '../support/platform';

function sourceOf(testID: string): string {
  return JSON.stringify(screen.getByTestId(testID).props.source);
}

describe('ClubNesh logo in the header on the web', () => {
  runAsWeb();

  it('shows the logo with lettering', async () => {
    await render(<HeaderBrand />);

    expect(screen.getByLabelText('ClubNesh')).toBeTruthy();
    expect(sourceOf('header-brand')).toContain('clubnesh-logo.png');
    expect(screen.getByTestId('header-brand')).toHaveStyle({ width: 112, height: 28 });
  });
});

describe('ClubNesh logo in the header on phones', () => {
  it('shows only the mark', async () => {
    await render(<HeaderBrand />);

    expect(screen.getByLabelText('ClubNesh')).toBeTruthy();
    expect(sourceOf('header-brand')).toContain('clubnesh-mark-96.png');
    expect(screen.getByTestId('header-brand')).toHaveStyle({ width: 28, height: 28 });
  });
});
