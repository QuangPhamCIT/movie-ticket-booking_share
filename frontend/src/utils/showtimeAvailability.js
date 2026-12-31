export const isShowtimeBookable = (showtime, now = Date.now()) => {
  const startTime = new Date(`${showtime.showDate}T${showtime.showTime}`).getTime();
  return showtime.status === 'OPEN'
    && Number.isFinite(startTime) && now < startTime - 15 * 60 * 1000;
};
