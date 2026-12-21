import { monthGrid, shiftMonth } from '@/lib/calendar';

describe('monthGrid', () => {
  it('starts on the Monday before a month that begins on a Sunday', () => {
    // 1 February 2026 is a Sunday.
    const grid = monthGrid(2026, 2);
    expect(grid).toHaveLength(42);
    expect(grid[0]).toEqual({ iso: '2026-01-26', day: 26, inMonth: false });
    expect(grid[6]).toEqual({ iso: '2026-02-01', day: 1, inMonth: true });
    expect(grid.filter((d) => d.inMonth)).toHaveLength(28);
    expect(grid[41]).toEqual({ iso: '2026-03-08', day: 8, inMonth: false });
  });

  it('includes 29 February in a leap year', () => {
    // 1 February 2028 is a Tuesday.
    const grid = monthGrid(2028, 2);
    expect(grid[0].iso).toBe('2028-01-31');
    const inMonth = grid.filter((d) => d.inMonth);
    expect(inMonth).toHaveLength(29);
    expect(inMonth.at(-1)?.iso).toBe('2028-02-29');
  });

  it('starts directly on the 1st when the month begins on a Monday', () => {
    // 1 June 2026 is a Monday.
    expect(monthGrid(2026, 6)[0]).toEqual({ iso: '2026-06-01', day: 1, inMonth: true });
  });
});

describe('shiftMonth', () => {
  it('moves from December to January of the next year', () => {
    expect(shiftMonth(2026, 12, 1)).toEqual({ year: 2027, month: 1 });
  });

  it('moves from January to December of the previous year', () => {
    expect(shiftMonth(2027, 1, -1)).toEqual({ year: 2026, month: 12 });
  });

  it('moves several months', () => {
    expect(shiftMonth(2026, 3, 14)).toEqual({ year: 2027, month: 5 });
  });
});
