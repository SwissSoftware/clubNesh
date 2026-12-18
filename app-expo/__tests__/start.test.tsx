import '@/i18n';

import { render, screen } from '@testing-library/react-native';

import i18n from '@/i18n';
import StartPage from '@/app/index';

describe('StartPage', () => {
  beforeAll(() => i18n.changeLanguage('de'));

  it('greets in German', async () => {
    await render(<StartPage />);
    expect(screen.getByText('Willkommen bei ClubNesh')).toBeTruthy();
  });
});
