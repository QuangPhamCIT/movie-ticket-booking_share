export const parseRoomLayout = (layout) => {
  try {
    if (!layout) return [];
    const parsed = typeof layout === 'string' ? JSON.parse(layout) : layout;
    return Array.isArray(parsed?.cells) ? parsed.cells : [];
  } catch {
    return [];
  }
};

export const countActualSeats = (rows, cols, cells = []) => {
  if (cells.length === 0) return rows * cols;
  const findCell = (row, col) => cells.find(cell => cell.row === row && cell.col === col);
  const couples = new Set();
  let count = 0;
  for (let row = 1; row <= rows; row++) {
    for (let col = 1; col <= cols; col++) {
      const cell = findCell(row, col);
      if (!cell) count++;
      else if (!cell.aisle && !cell.hidden && !cell.blocked) {
        if (cell.seatType === 'COUPLE') {
          if (!couples.has(cell.coupleId)) {
            couples.add(cell.coupleId);
            count++;
          }
        } else count++;
      }
    }
  }
  return count;
};

export const validateCouplePair = (row, leftCol, rightCol) =>
  row >= 1 && rightCol === leftCol + 1;

export const buildLayoutRows = (roomRows, roomCols, layoutCells = []) => {
  const findCell = (row, col) => layoutCells.find(cell =>
    cell.row === row && cell.col === col
  );
  return Array.from({ length: roomRows }, (_, rowIndex) => {
    const row = String.fromCharCode(65 + rowIndex);
    const cells = Array.from({ length: roomCols }, (_, colIndex) => {
      const rowNumber = rowIndex + 1;
      const col = colIndex + 1;
      return { row, rowNumber, col, config: findCell(rowNumber, col) || null };
    });
    return { row, cells };
  });
};

export const buildSeatCodes = (roomRows, roomCols, layoutCells = []) => {
  const findCell = (row, col) => layoutCells.find(cell =>
    cell.row === row && cell.col === col
  );
  const seatCodes = {};
  for (let row = 1; row <= roomRows; row++) {
    const rowLabel = String.fromCharCode(64 + row);
    let seatNumber = 1;
    const usedCouples = new Set();
    for (let col = 1; col <= roomCols; col++) {
      const cell = findCell(row, col);
      if (cell?.aisle || cell?.hidden || cell?.blocked) continue;
      if (cell?.seatType === 'COUPLE') {
        if (usedCouples.has(cell.coupleId)) continue;
        const pair = layoutCells.filter(item =>
          item.row === row && item.coupleId === cell.coupleId
        ).sort((a, b) => a.col - b.col);
        if (pair.length !== 2) continue;
        const code = `${rowLabel}${seatNumber}-${rowLabel}${seatNumber + 1}`;
        pair.forEach(item => { seatCodes[`${row}:${item.col}`] = code; });
        usedCouples.add(cell.coupleId);
        seatNumber += 2;
      } else {
        seatCodes[`${row}:${col}`] = `${rowLabel}${seatNumber}`;
        seatNumber++;
      }
    }
  }
  return seatCodes;
};
