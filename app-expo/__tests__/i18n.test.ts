import { resources } from '@/i18n';

function keys(object: object, prefix = ''): string[] {
  return Object.entries(object).flatMap(([key, value]) =>
    typeof value === 'object' && value !== null ? keys(value, `${prefix}${key}.`) : [`${prefix}${key}`],
  );
}

describe('translations', () => {
  it('English has exactly the keys of the German source', () => {
    expect(keys(resources.en.translation).sort()).toEqual(keys(resources.de.translation).sort());
  });
});
