import de from '@/i18n/locales/de.json';
import en from '@/i18n/locales/en.json';

function keys(object: object, prefix = ''): string[] {
  return Object.entries(object).flatMap(([key, value]) =>
    typeof value === 'object' && value !== null ? keys(value, `${prefix}${key}.`) : [`${prefix}${key}`],
  );
}

describe('translations', () => {
  it('English has exactly the keys of the German source', () => {
    expect(keys(en).sort()).toEqual(keys(de).sort());
  });
});
