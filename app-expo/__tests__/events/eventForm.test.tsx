import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import { EventForm } from '@/features/events/EventForm';
import { ApiError } from '@/api/client';

import { testSession, withSession } from '../support/session';

describe('Event form', () => {
  it('marks missing fields and an end before the start, then saves Swiss times as instants', async () => {
    const onSave = jest.fn().mockResolvedValue(undefined);
    await render(<EventForm onSave={onSave} onCancel={jest.fn()} />, { wrapper: withSession(testSession()) });

    await fireEvent.press(screen.getByTestId('event-save'));
    expect(screen.getAllByText('Pflichtfeld.')).toHaveLength(3);
    expect(onSave).not.toHaveBeenCalled();

    await fireEvent.changeText(screen.getByLabelText('Titel'), 'Sommerfest');
    // Typed character by character: "19.06.20" is already a valid date (2020); the end date must follow to 2027.
    await fireEvent.changeText(screen.getByLabelText('Beginn (Datum)'), '19.06.20');
    await fireEvent.changeText(screen.getByLabelText('Beginn (Datum)'), '19.06.2027');
    expect(screen.getByLabelText('Ende (Datum)')).toHaveDisplayValue('19.06.2027');
    await fireEvent.changeText(screen.getByLabelText('Beginn (Zeit)'), '14:00');
    await fireEvent.changeText(screen.getByLabelText('Ende (Zeit)'), '13:00');
    await fireEvent.press(screen.getByTestId('event-save'));
    expect(screen.getByText('Das Ende muss nach dem Beginn liegen.')).toBeTruthy();
    expect(onSave).not.toHaveBeenCalled();

    await fireEvent.changeText(screen.getByLabelText('Ende (Zeit)'), '23:30');
    await fireEvent.press(screen.getByTestId('event-save'));
    await waitFor(() =>
      expect(onSave).toHaveBeenCalledWith({
        title: 'Sommerfest',
        description: null,
        location: null,
        startsAt: '2027-06-19T12:00:00.000Z',
        endsAt: '2027-06-19T21:30:00.000Z',
        signupDeadline: null,
      }),
    );
  });

  it('fills the empty end date when the start is chosen in the calendar', async () => {
    await render(<EventForm onSave={jest.fn()} onCancel={jest.fn()} />, { wrapper: withSession(testSession()) });
    await fireEvent.press(screen.getByLabelText('Beginn (Datum): Kalender öffnen'));
    // The calendar opens at today's month: jump to 2027, then step to June.
    await fireEvent.press(screen.getByText(/^\S+ \d{4}$/));
    await fireEvent.press(screen.getByText('2027'));
    const months = ['Januar', 'Februar', 'März', 'April', 'Mai', 'Juni', 'Juli', 'August', 'September', 'Oktober', 'November', 'Dezember'];
    const shown = months.indexOf(screen.getByText(/^\S+ 2027$/).props.children.split(' ')[0]);
    const step = shown < 5 ? 'Nächster Monat' : 'Vorheriger Monat';
    for (let i = 0; i < Math.abs(5 - shown); i++) await fireEvent.press(screen.getByLabelText(step));
    expect(screen.getByText('Juni 2027')).toBeTruthy();

    await fireEvent.press(screen.getByLabelText('19.06.2027'));
    expect(screen.getByLabelText('Beginn (Datum)')).toHaveDisplayValue('19.06.2027');
    expect(screen.getByLabelText('Ende (Datum)')).toHaveDisplayValue('19.06.2027');
  });

  it('shows field errors of the server', async () => {
    const onSave = jest.fn().mockRejectedValue(new ApiError(400, 'Die Eingaben sind ungültig.', { endsAt: 'Ende vom Server.' }));
    await render(<EventForm onSave={onSave} onCancel={jest.fn()} />, { wrapper: withSession(testSession()) });
    await fireEvent.changeText(screen.getByLabelText('Titel'), 'Fest');
    await fireEvent.changeText(screen.getByLabelText('Beginn (Datum)'), '19.06.2027');
    await fireEvent.changeText(screen.getByLabelText('Beginn (Zeit)'), '14:00');
    await fireEvent.changeText(screen.getByLabelText('Ende (Zeit)'), '18:00');
    await fireEvent.press(screen.getByTestId('event-save'));
    expect(await screen.findByText('Ende vom Server.')).toBeTruthy();
  });
});
