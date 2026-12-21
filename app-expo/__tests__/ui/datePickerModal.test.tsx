import { fireEvent, render, screen, within } from '@testing-library/react-native';

import i18n from '@/i18n';
import { DatePickerModal } from '@/ui/DatePickerModal';

jest.mock('@/lib/format', () => ({ ...jest.requireActual('@/lib/format'), today: () => '2026-12-21' }));

async function renderPicker(value: string | null) {
  const onSelect = jest.fn();
  const onClose = jest.fn();
  const result = await render(<DatePickerModal visible value={value} onSelect={onSelect} onClose={onClose} />);
  return { onSelect, onClose, ...result };
}

const weekdays = () => within(screen.getByTestId('date-picker-weekdays')).getAllByText(/^\w\w$/).map((n) => n.props.children);

describe('DatePickerModal', () => {
  it('opens at the month of the value and marks it as selected', async () => {
    await renderPicker('2025-03-05');
    expect(screen.getByText('März 2025')).toBeTruthy();
    expect(screen.getByLabelText('05.03.2025')).toBeSelected();
    expect(screen.getByLabelText('06.03.2025')).not.toBeSelected();
  });

  it('opens at the current month without a value; the week starts on Monday', async () => {
    await renderPicker(null);
    expect(screen.getByText('Dezember 2026')).toBeTruthy();
    expect(weekdays()).toEqual(['Mo', 'Di', 'Mi', 'Do', 'Fr', 'Sa', 'So']);
    // The grid starts with Monday 30 November 2026.
    expect(screen.getAllByRole('button', { name: /^\d\d\.\d\d\.\d{4}$/ })[0]).toHaveAccessibleName('30.11.2026');
  });

  it('moves across the year boundary in both directions', async () => {
    await renderPicker('2026-12-18');
    await fireEvent.press(screen.getByLabelText('Nächster Monat'));
    expect(screen.getByText('Januar 2027')).toBeTruthy();
    await fireEvent.press(screen.getByLabelText('Vorheriger Monat'));
    await fireEvent.press(screen.getByLabelText('Vorheriger Monat'));
    expect(screen.getByText('November 2026')).toBeTruthy();
  });

  it('jumps to another year in the same month', async () => {
    await renderPicker('2025-03-05');
    await fireEvent.press(screen.getByText('März 2025'));
    await fireEvent.press(screen.getByText('2012'));
    expect(screen.getByText('März 2012')).toBeTruthy();
    expect(screen.getByLabelText('01.03.2012')).toBeTruthy();
  });

  it('reports a tapped day as ISO date', async () => {
    const { onSelect, onClose } = await renderPicker('2027-06-01');
    await fireEvent.press(screen.getByLabelText('19.06.2027'));
    expect(onSelect).toHaveBeenCalledWith('2027-06-19');
    expect(onClose).not.toHaveBeenCalled();
  });

  it('only closes on cancel', async () => {
    const { onSelect, onClose } = await renderPicker('2025-03-05');
    await fireEvent.press(screen.getByLabelText('Nächster Monat'));
    await fireEvent.press(screen.getByText('Abbrechen'));
    expect(onClose).toHaveBeenCalledTimes(1);
    expect(onSelect).not.toHaveBeenCalled();
  });

  it('starts again at the month of the value when reopened', async () => {
    const { rerender } = await renderPicker('2025-03-05');
    await fireEvent.press(screen.getByLabelText('Nächster Monat'));
    expect(screen.getByText('April 2025')).toBeTruthy();
    const props = { value: '2025-03-05', onSelect: jest.fn(), onClose: jest.fn() };
    await rerender(<DatePickerModal visible={false} {...props} />);
    await rerender(<DatePickerModal visible {...props} />);
    expect(screen.getByText('März 2025')).toBeTruthy();
  });

  describe('in English', () => {
    beforeAll(() => i18n.changeLanguage('en'));
    afterAll(() => i18n.changeLanguage('de'));

    it('shows English month names and starts the week on Monday', async () => {
      await renderPicker('2025-03-05');
      expect(screen.getByText('March 2025')).toBeTruthy();
      expect(weekdays()).toEqual(['Mo', 'Tu', 'We', 'Th', 'Fr', 'Sa', 'Su']);
    });
  });
});
