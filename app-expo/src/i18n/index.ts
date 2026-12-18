import { createInstance } from 'i18next';
import { getLocales } from 'expo-localization';
import { initReactI18next } from 'react-i18next';

import de from './locales/de.json';
import en from './locales/en.json';

/** German is the source language; every other language must have the same keys (see __tests__/i18n.test.ts). */
export const resources = { de: { translation: de }, en: { translation: en } } as const;

export const supportedLanguages = Object.keys(resources) as (keyof typeof resources)[];

function deviceLanguage(): string {
  const code = getLocales()[0]?.languageCode ?? 'de';
  return supportedLanguages.includes(code as keyof typeof resources) ? code : 'de';
}

const i18n = createInstance();

void i18n.use(initReactI18next).init({
  resources,
  lng: deviceLanguage(),
  fallbackLng: 'de',
  interpolation: { escapeValue: false },
});

export default i18n;
