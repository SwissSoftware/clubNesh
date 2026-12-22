import { createInstance } from 'i18next';
import { getLocales } from 'expo-localization';
import { initReactI18next } from 'react-i18next';

import de from './locales/de.json';
import deAttendance from './locales/de/attendance.json';
import deAudit from './locales/de/audit.json';
import deBilling from './locales/de/billing.json';
import deEvents from './locales/de/events.json';
import deGroups from './locales/de/groups.json';
import deMembers from './locales/de/members.json';
import dePayments from './locales/de/payments.json';
import en from './locales/en.json';
import enAttendance from './locales/en/attendance.json';
import enAudit from './locales/en/audit.json';
import enBilling from './locales/en/billing.json';
import enEvents from './locales/en/events.json';
import enGroups from './locales/en/groups.json';
import enMembers from './locales/en/members.json';
import enPayments from './locales/en/payments.json';

/**
 * German is the source language; every other language must have the same keys (see __tests__/i18n.test.ts).
 * Common texts live in `locales/<lang>.json`, each feature in `locales/<lang>/<feature>.json` under its own top-level
 * key (`t('members.title')`).
 */
export const resources = {
  de: {
    translation: {
      ...de,
      members: deMembers,
      groups: deGroups,
      attendance: deAttendance,
      billing: deBilling,
      payments: dePayments,
      audit: deAudit,
      events: deEvents,
    },
  },
  en: {
    translation: {
      ...en,
      members: enMembers,
      groups: enGroups,
      attendance: enAttendance,
      billing: enBilling,
      payments: enPayments,
      audit: enAudit,
      events: enEvents,
    },
  },
} as const;

export const supportedLanguages = Object.keys(resources) as (keyof typeof resources)[];

/** Language of the device or browser if the app has it, otherwise German. */
export function deviceLanguage(): string {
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
