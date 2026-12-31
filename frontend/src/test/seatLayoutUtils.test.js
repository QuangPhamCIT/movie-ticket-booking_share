import { describe, expect, it } from 'vitest';
import { buildLayoutRows, buildSeatCodes, countActualSeats, parseRoomLayout, validateCouplePair } from '../utils/seatLayoutUtils';

describe('seat layout utilities', () => {
  it('counts aisle and blocked cells as no seats', () => {
    const cells = [
      { row: 1, col: 1, aisle: true, blocked: false, seatType: 'NORMAL' },
      { row: 1, col: 2, aisle: false, blocked: true, seatType: 'NORMAL' }
    ];
    expect(countActualSeats(2, 4, cells)).toBe(6);
  });

  it('counts a couple pair as one seat unit', () => {
    const cells = [
      { row: 1, col: 3, aisle: false, blocked: false, seatType: 'COUPLE', coupleId: 'c1' },
      { row: 1, col: 4, aisle: false, blocked: false, seatType: 'COUPLE', coupleId: 'c1' }
    ];
    expect(countActualSeats(2, 4, cells)).toBe(7);
  });

  it('does not count hidden seats', () => {
    const cells = [
      { row: 1, col: 1, hidden: true, aisle: false, blocked: false, seatType: 'NORMAL' },
      { row: 1, col: 2, hidden: false, aisle: false, blocked: false, seatType: 'NORMAL' }
    ];
    expect(countActualSeats(1, 2, cells)).toBe(1);
  });

  it('parses layout JSON and rejects cross-row pairing', () => {
    expect(parseRoomLayout('{\"cells\":[]}')).toEqual([]);
    expect(validateCouplePair(1, 3, 4)).toBe(true);
    expect(validateCouplePair(1, 3, 5)).toBe(false);
  });

  it('renders every row and column in the configured room frame', () => {
    const rows = buildLayoutRows(10, 8, [
      { row: 4, col: 4, aisle: true, seatType: 'NORMAL' },
      { row: 9, col: 1, aisle: false, seatType: 'VIP' },
      { row: 9, col: 5, aisle: false, seatType: 'COUPLE', coupleId: 'c9' },
      { row: 9, col: 6, aisle: false, seatType: 'COUPLE', coupleId: 'c9' }
    ]);
    expect(rows).toHaveLength(10);
    expect(rows[3].cells).toHaveLength(8);
    expect(rows[8].cells[0].config.seatType).toBe('VIP');
    expect(rows[8].cells[3].config).toBeNull();
    expect(rows[8].cells[4].config.coupleId).toBe('c9');
  });

  it('numbers seats left-to-right while skipping aisle, hidden and blocked cells', () => {
    const cells = [
      { row: 1, col: 1, aisle: false, hidden: false, blocked: false, seatType: 'NORMAL' },
      { row: 1, col: 2, aisle: true, hidden: false, blocked: false, seatType: 'NORMAL' },
      { row: 1, col: 3, aisle: false, hidden: true, blocked: false, seatType: 'NORMAL' },
      { row: 1, col: 4, aisle: false, hidden: false, blocked: false, seatType: 'VIP' },
      { row: 1, col: 5, aisle: false, hidden: false, blocked: false, seatType: 'COUPLE', coupleId: 'c1' },
      { row: 1, col: 6, aisle: false, hidden: false, blocked: false, seatType: 'COUPLE', coupleId: 'c1' }
    ];
    const codes = buildSeatCodes(1, 6, cells);
    expect(codes['1:1']).toBe('A1');
    expect(codes['1:4']).toBe('A2');
    expect(codes['1:5']).toBe('A3-A4');
    expect(codes['1:6']).toBe('A3-A4');
  });
});
