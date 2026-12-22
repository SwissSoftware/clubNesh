import { useEffect, useState } from 'react';
import { useTranslation } from 'react-i18next';

import { getLanguagePreference, setLanguagePreference, type LanguagePreference } from '@/i18n/language';
import { Card, ChoiceChips } from '@/ui';

/** Language of the app, stored on this device (change add-language-switch). Language names are in their own language. */
export function LanguageCard() {
  const { t } = useTranslation();
  const [preference, setPreference] = useState<LanguagePreference | null>(null);

  useEffect(() => {
    let active = true;
    void getLanguagePreference().then((p) => active && setPreference(p));
    return () => {
      active = false;
    };
  }, []);

  const choose = (next: LanguagePreference) => {
    setPreference(next);
    void setLanguagePreference(next);
  };

  return (
    <Card title={t('club.language.title')} testID="language-card">
      <ChoiceChips<LanguagePreference>
        options={[
          { value: 'auto', label: t('club.language.auto') },
          { value: 'de', label: 'Deutsch' },
          { value: 'en', label: 'English' },
        ]}
        value={preference}
        onChange={choose}
        testID="language-choice"
      />
    </Card>
  );
}
