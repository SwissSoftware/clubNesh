import AsyncStorage from '@react-native-async-storage/async-storage';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import i18n, { deviceLanguage } from '@/i18n';
import { getLanguagePreference, loadStoredLanguage, setLanguagePreference } from '@/i18n/language';
import { LanguageCard } from '@/features/club/LanguageCard';

/** Change add-language-switch: choose the language in the club tab and keep it on the device. */

beforeEach(async () => {
  await AsyncStorage.clear();
  await i18n.changeLanguage('de');
});
afterAll(() => i18n.changeLanguage('de'));

describe('Language', () => {
  it('switches an English app to German at once and stores the choice (scenario "Auf Deutsch umstellen")', async () => {
    await i18n.changeLanguage('en');
    await render(<LanguageCard />);
    expect(await screen.findByText('Language')).toBeTruthy();
    expect(screen.getByText('Automatic (device language)')).toBeTruthy();

    await fireEvent.press(screen.getByLabelText('Deutsch'));

    expect(await screen.findByText('Sprache')).toBeTruthy();
    expect(screen.getByText('Automatisch (Gerätesprache)')).toBeTruthy();
    expect(i18n.language).toBe('de');
    await waitFor(async () => expect(await AsyncStorage.getItem('clubnesh.language')).toBe('de'));
  });

  it('applies the stored language at start (scenario "Neustart")', async () => {
    await AsyncStorage.setItem('clubnesh.language', 'en');
    await loadStoredLanguage();
    expect(i18n.language).toBe('en');
    expect(await getLanguagePreference()).toBe('en');
  });

  it('"Automatisch" removes the choice and follows the device', async () => {
    await setLanguagePreference('en');
    await setLanguagePreference('auto');
    expect(await AsyncStorage.getItem('clubnesh.language')).toBeNull();
    expect(i18n.language).toBe(deviceLanguage());
    expect(await getLanguagePreference()).toBe('auto');
  });

  it('ignores an unknown stored language', async () => {
    await AsyncStorage.setItem('clubnesh.language', 'fr');
    await loadStoredLanguage();
    expect(i18n.language).toBe('de');
    expect(await getLanguagePreference()).toBe('auto');
  });
});
