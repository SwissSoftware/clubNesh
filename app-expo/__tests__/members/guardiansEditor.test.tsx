import { render, screen } from '@testing-library/react-native';

import { emptyGuardian, GuardiansEditor } from '@/features/members/GuardiansEditor';

import { mockFetch } from '../support/fetch';

const props = { guardians: [emptyGuardian()], onChange: jest.fn(), memberId: null, errors: {} };

describe('Guardians editor', () => {
  it('offers link and address by default', async () => {
    mockFetch({});
    await render(<GuardiansEditor {...props} />);
    expect(screen.getByLabelText('Mitglied verknüpfen 1')).toBeTruthy();
    expect(screen.getByLabelText('Strasse 1')).toBeTruthy();
  });

  it('has no member search and no address with simple', async () => {
    const { calls } = mockFetch({});
    await render(<GuardiansEditor {...props} simple />);
    expect(screen.getByLabelText('Name 1')).toBeTruthy();
    expect(screen.getByLabelText('Telefon 1')).toBeTruthy();
    expect(screen.queryByLabelText('Mitglied verknüpfen 1')).toBeNull();
    expect(screen.queryByLabelText('Strasse 1')).toBeNull();
    expect(screen.queryByLabelText('PLZ 1')).toBeNull();
    expect(calls).toHaveLength(0);
  });
});
