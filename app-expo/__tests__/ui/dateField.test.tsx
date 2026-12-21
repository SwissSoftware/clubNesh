import { useState } from 'react';
import { fireEvent, render, screen } from '@testing-library/react-native';

import { DateField } from '@/ui/DateField';

jest.mock('@/lib/format', () => ({ ...jest.requireActual('@/lib/format'), today: () => '2026-12-21' }));

const INVALID = 'Datum im Format TT.MM.JJJJ eingeben.';

/** Holds the value like a form does. */
function Form({ initial = null, onChange }: { initial?: string | null; onChange: (iso: string | null) => void }) {
  const [value, setValue] = useState<string | null>(initial);
  return (
    <DateField
      label="Eintritt"
      value={value}
      onChange={(iso) => {
        setValue(iso);
        onChange(iso);
      }}
    />
  );
}

async function renderField(initial: string | null = null) {
  const onChange = jest.fn();
  await render(<Form initial={initial} onChange={onChange} />);
  return onChange;
}

const openCalendar = () => fireEvent.press(screen.getByLabelText('Eintritt: Kalender öffnen'));

describe('DateField', () => {
  describe('typing', () => {
    it('reports a date in Swiss format', async () => {
      const onChange = await renderField();
      await fireEvent.changeText(screen.getByLabelText('Eintritt'), '18.12.2026');
      expect(onChange).toHaveBeenLastCalledWith('2026-12-18');
      expect(screen.queryByText(INVALID)).toBeNull();
    });

    it('reads a short year as 20YY', async () => {
      const onChange = await renderField();
      await fireEvent.changeText(screen.getByLabelText('Eintritt'), '1.2.27');
      expect(onChange).toHaveBeenLastCalledWith('2027-02-01');
    });

    it('shows a message for a date that does not exist and reports nothing', async () => {
      const onChange = await renderField();
      await fireEvent.changeText(screen.getByLabelText('Eintritt'), '31.02.2026');
      expect(onChange).toHaveBeenLastCalledWith(null);
      expect(screen.getByText(INVALID)).toBeTruthy();
    });

    it('treats an emptied field as empty without a message', async () => {
      const onChange = await renderField('2026-12-18');
      await fireEvent.changeText(screen.getByLabelText('Eintritt'), '');
      expect(onChange).toHaveBeenLastCalledWith(null);
      expect(screen.queryByText(INVALID)).toBeNull();
    });
  });

  describe('calendar', () => {
    it('opens at the current month for an empty field', async () => {
      await renderField();
      expect(screen.queryByText('Dezember 2026')).toBeNull();
      await openCalendar();
      expect(screen.getByText('Dezember 2026')).toBeTruthy();
    });

    it('shows a chosen day in Swiss format and reports it like a typed date', async () => {
      const onChange = await renderField();
      await openCalendar();
      for (let i = 0; i < 6; i++) await fireEvent.press(screen.getByLabelText('Nächster Monat'));
      expect(screen.getByText('Juni 2027')).toBeTruthy();
      await fireEvent.press(screen.getByLabelText('19.06.2027'));
      expect(screen.getByLabelText('Eintritt')).toHaveDisplayValue('19.06.2027');
      expect(onChange).toHaveBeenLastCalledWith('2027-06-19');
      expect(screen.queryByText('Juni 2027')).toBeNull();
    });

    it('replaces invalid text and removes the message; invalid text opens at today without a selection', async () => {
      const onChange = await renderField();
      await fireEvent.changeText(screen.getByLabelText('Eintritt'), '32.13');
      expect(screen.getByText(INVALID)).toBeTruthy();
      await openCalendar();
      expect(screen.getByText('Dezember 2026')).toBeTruthy();
      expect(screen.queryAllByRole('button', { selected: true })).toHaveLength(0);
      await fireEvent.press(screen.getByLabelText('Nächster Monat'));
      await fireEvent.press(screen.getByLabelText('03.01.2027'));
      expect(screen.getByLabelText('Eintritt')).toHaveDisplayValue('03.01.2027');
      expect(screen.queryByText(INVALID)).toBeNull();
      expect(onChange).toHaveBeenLastCalledWith('2027-01-03');
    });

    it('opens at the date in the field and keeps it on cancel', async () => {
      const onChange = await renderField('2025-03-05');
      await openCalendar();
      expect(screen.getByText('März 2025')).toBeTruthy();
      expect(screen.getByLabelText('05.03.2025')).toBeSelected();
      await fireEvent.press(screen.getByLabelText('Nächster Monat'));
      await fireEvent.press(screen.getByText('Abbrechen'));
      expect(screen.queryByText('April 2025')).toBeNull();
      expect(screen.getByLabelText('Eintritt')).toHaveDisplayValue('05.03.2025');
      expect(onChange).not.toHaveBeenCalled();
    });
  });
});
