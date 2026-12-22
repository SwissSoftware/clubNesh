import AsyncStorage from '@react-native-async-storage/async-storage';

import i18n, { deviceLanguage, supportedLanguages } from './index';

/** The language chosen in the app; `auto` follows the device (change add-language-switch). */
export type LanguagePreference = 'auto' | (typeof supportedLanguages)[number];

const KEY = 'clubnesh.language';

function isSupported(value: string | null): value is (typeof supportedLanguages)[number] {
  return !!value && (supportedLanguages as readonly string[]).includes(value);
}

/** The stored choice; `auto` when nothing (or an unknown language) is stored. */
export async function getLanguagePreference(): Promise<LanguagePreference> {
  const stored = await AsyncStorage.getItem(KEY);
  return isSupported(stored) ? stored : 'auto';
}

/** Applies the stored choice once at start; i18next starts with the device language until then. */
export async function loadStoredLanguage(): Promise<void> {
  const preference = await getLanguagePreference();
  if (preference !== 'auto' && preference !== i18n.language) await i18n.changeLanguage(preference);
}

/** Stores the choice on this device (it survives logout) and switches the app at once. */
export async function setLanguagePreference(preference: LanguagePreference): Promise<void> {
  if (preference === 'auto') await AsyncStorage.removeItem(KEY);
  else await AsyncStorage.setItem(KEY, preference);
  await i18n.changeLanguage(preference === 'auto' ? deviceLanguage() : preference);
}
