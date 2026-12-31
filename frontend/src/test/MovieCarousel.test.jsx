import React from 'react';
import { act, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import MovieCarousel from '../components/MovieCarousel';

const movies = Array.from({ length: 6 }, (_, index) => ({
  id: index + 1, title: `Phim ${index + 1}`, imageUrl: '/poster.jpg'
}));

const resize = width => {
  window.innerWidth = width;
  fireEvent(window, new Event('resize'));
};

beforeEach(() => {
  vi.useFakeTimers();
  window.innerWidth = 1440;
});

afterEach(() => {
  vi.useRealTimers();
});

it('tính bước trượt theo số poster hiển thị và đổi kích thước màn hình', () => {
  const { container } = render(<MemoryRouter><MovieCarousel movies={movies} title="✨ Phim Mới" /></MemoryRouter>);
  const track = container.querySelector('.carousel-track');
  act(() => vi.advanceTimersByTime(50));
  expect(track.style.transform).toBe('translateX(calc(-120% - 24px))');
  fireEvent.click(screen.getByRole('button', { name: /Phim tiếp theo/ }));
  expect(track.style.transform).toBe('translateX(calc(-140% - 28px))');
  act(() => vi.advanceTimersByTime(500));
  resize(768);
  expect(track.style.transform).toBe('translateX(calc(-350% - 70px))');
  fireEvent.click(screen.getByRole('button', { name: /Phim trước/ }));
  expect(track.style.transform).toBe('translateX(calc(-300% - 60px))');
});

it('cuộn vòng hai chiều và tự động trượt', () => {
  render(<MemoryRouter><MovieCarousel movies={movies} title="✨ Phim Mới" /></MemoryRouter>);
  act(() => vi.advanceTimersByTime(50));
  fireEvent.click(screen.getByRole('button', { name: /Phim trước/ }));
  expect(screen.getByRole('button', { name: 'Phim 6 - ✨ Phim Mới' })).toHaveAttribute('aria-current', 'true');
  act(() => vi.advanceTimersByTime(550));
  fireEvent.click(screen.getByRole('button', { name: /Phim tiếp theo/ }));
  expect(screen.getByRole('button', { name: 'Phim 1 - ✨ Phim Mới' })).toHaveAttribute('aria-current', 'true');
  act(() => vi.advanceTimersByTime(3550));
  expect(screen.getByRole('button', { name: 'Phim 2 - ✨ Phim Mới' })).toHaveAttribute('aria-current', 'true');
});

it('hiện điều hướng khi danh sách vừa màn hình lớn nhưng tràn trên điện thoại', () => {
  const { container } = render(<MemoryRouter><MovieCarousel movies={movies.slice(0, 4)} title="🔥 Phim Hot" /></MemoryRouter>);
  expect(screen.queryByRole('button', { name: /Phim tiếp theo/ })).not.toBeInTheDocument();
  resize(375);
  expect(screen.getByRole('button', { name: /Phim tiếp theo/ })).toBeInTheDocument();
  act(() => vi.advanceTimersByTime(50));
  fireEvent.click(screen.getByRole('button', { name: /Phim tiếp theo/ }));
  expect(container.querySelector('.carousel-track').style.transform).toBe('translateX(calc(-500% - 100px))');
  resize(1440);
  expect(screen.queryByRole('button', { name: /Phim tiếp theo/ })).not.toBeInTheDocument();
  expect(container.querySelector('.carousel-track').style.transform).toBe('translateX(calc(-0% - 0px))');
});

it('khóa đặt vé cho phim sắp chiếu chưa có lịch trong carousel', () => {
  const movie = { ...movies[0], status: 'COMING_SOON', hasShowtimes: false };
  render(<MemoryRouter><MovieCarousel movies={[movie]} title="✨ Phim Mới" /></MemoryRouter>);
  expect(screen.getByText('Chưa có lịch chiếu')).toBeInTheDocument();
  expect(screen.getByRole('button', { name: 'Đặt vé' })).toBeDisabled();
});
