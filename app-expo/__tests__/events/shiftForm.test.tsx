import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import { ShiftForm } from '@/features/events/ShiftForms';

import { testSession, withSession } from '../support/session';

describe('Shift form', () => {
  it('is completely empty again after adding a shift, including the time fields', async () => {
    const onSave = jest.fn().mockResolvedValue(undefined);
    await render(<ShiftForm defaultDate="2027-06-19" onSave={onSave} />, { wrapper: withSession(testSession()) });

    await fireEvent.changeText(screen.getByLabelText('Aufgabe'), 'Bar');
    await fireEvent.changeText(screen.getByLabelText('Von'), '23:00');
    await fireEvent.changeText(screen.getByLabelText('Bis'), '01:00');
    expect(screen.getByText('Das Ende liegt vor dem Beginn: Die Schicht endet am nächsten Tag.')).toBeTruthy();
    await fireEvent.changeText(screen.getByLabelText('Personen'), '2');
    await fireEvent.press(screen.getByTestId('shift-add'));

    await waitFor(() =>
      expect(onSave).toHaveBeenCalledWith({
        task: 'Bar',
        description: null,
        startsAt: '2027-06-19T21:00:00.000Z',
        endsAt: '2027-06-19T23:00:00.000Z',
        needed: 2,
      }),
    );
    await waitFor(() => expect(screen.getByLabelText('Von')).toHaveDisplayValue(''));
    expect(screen.getByLabelText('Bis')).toHaveDisplayValue('');
    expect(screen.getByLabelText('Aufgabe')).toHaveDisplayValue('');
    expect(screen.getByLabelText('Datum')).toHaveDisplayValue('19.06.2027');
  });
});
