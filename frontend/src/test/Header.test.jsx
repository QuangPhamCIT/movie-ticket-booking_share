import React from 'react';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, useLocation } from 'react-router-dom';
import { afterEach, expect, it, vi } from 'vitest';
import Header from '../components/Header';

afterEach(() => {
  localStorage.clear();
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

const renderHeader = (role = 'USER') => {
  localStorage.setItem('token', 'token');
  localStorage.setItem('userInfo', JSON.stringify({
    id: 1, username: 'customer', role, membershipLevel: 'NORMAL', rewardPoints: 999
  }));
  render(<MemoryRouter><Header /></MemoryRouter>);
  fireEvent.click(screen.getByRole('button', { name: /customer/ }));
};

it('hiển thị hạng và điểm mới nhất, tải lại khi mở menu', async () => {
  const fetchMock = vi.fn()
    .mockResolvedValueOnce({ ok: true, json: async () => ({
      success: true, data: { id: 1, membershipLevel: 'SILVER', rewardPoints: 1234 }
    }) })
    .mockResolvedValueOnce({ ok: true, json: async () => ({
      success: true, data: { id: 1, membershipLevel: 'PLATINUM', rewardPoints: 0 }
    }) });
  vi.stubGlobal('fetch', fetchMock);
  renderHeader();
  expect(await screen.findByText('BẠC')).toBeInTheDocument();
  expect(screen.getByText('1.234 điểm')).toBeInTheDocument();
  expect(fetchMock.mock.calls[0][1].headers.Authorization).toBe('Bearer token');

  fireEvent.click(screen.getByRole('button', { name: /customer/ }));
  fireEvent.click(screen.getByRole('button', { name: /customer/ }));
  expect(await screen.findByText('BẠCH KIM')).toBeInTheDocument();
  expect(screen.getByText('0 điểm')).toBeInTheDocument();
});

it('thông báo lỗi thay vì hiển thị điểm cũ khi không tải được dữ liệu', async () => {
  vi.spyOn(console, 'error').mockImplementation(() => {});
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({
    ok: true, json: async () => ({ success: true, data: { id: 1, membershipLevel: 'GOLD' } })
  }));
  renderHeader();
  expect(await screen.findByText(/Không thể tải hạng thành viên và điểm/)).toBeInTheDocument();
  expect(screen.queryByText('999 điểm')).not.toBeInTheDocument();
});

it('không tải thông tin thành viên cho quản trị viên', async () => {
  const fetchMock = vi.fn();
  vi.stubGlobal('fetch', fetchMock);
  renderHeader('ADMIN');
  await waitFor(() => expect(screen.getByText('Quản trị hệ thống')).toBeInTheDocument());
  expect(fetchMock).not.toHaveBeenCalled();
});

it('hiển thị Vé của tôi và Rạp của tôi theo thứ tự trong menu', () => {
  vi.stubGlobal('fetch', vi.fn(() => new Promise(() => {})));
  renderHeader();
  const labels = screen.getAllByRole('button').map(button => button.textContent.trim());
  expect(labels.indexOf('Rạp của tôi')).toBe(labels.indexOf('Vé của tôi') + 1);
  expect(screen.queryByText('Phim của tôi')).not.toBeInTheDocument();
});

it.each([
  ['Vé của tôi', 'movies'],
  ['Rạp của tôi', 'theaters']
])('chuyển %s tới đúng mục tài khoản', (label, tab) => {
  vi.stubGlobal('fetch', vi.fn(() => new Promise(() => {})));
  localStorage.setItem('token', 'token');
  localStorage.setItem('userInfo', JSON.stringify({ id: 1, username: 'customer', role: 'USER' }));
  const Location = () => {
    const location = useLocation();
    return <span data-testid="location">{location.pathname}:{location.state?.activeTab}</span>;
  };
  render(<MemoryRouter><Header /><Location /></MemoryRouter>);
  fireEvent.click(screen.getByRole('button', { name: /customer/ }));
  fireEvent.click(screen.getByRole('button', { name: label }));
  expect(screen.getByTestId('location')).toHaveTextContent(`/account:${tab}`);
});

it('hiển thị các mục dropdown và đóng bằng Escape', () => {
  render(<MemoryRouter><Header /></MemoryRouter>);
  const movies = screen.getByRole('button', { name: 'Phim' });
  fireEvent.click(movies);
  expect(movies).toHaveAttribute('aria-expanded', 'true');
  expect(screen.getByRole('link', { name: 'Phim Đang Chiếu' })).toHaveAttribute('href', '/?status=NOW_SHOWING');
  expect(screen.getByRole('link', { name: 'Phim Sắp Chiếu' })).toHaveAttribute('href', '/?status=COMING_SOON');
  fireEvent.keyDown(movies, { key: 'Escape' });
  expect(movies).toHaveAttribute('aria-expanded', 'false');
  expect(screen.queryByRole('link', { name: 'Phim Đang Chiếu' })).not.toBeInTheDocument();

  fireEvent.click(screen.getByRole('button', { name: 'Rạp Chiếu Phim' }));
  expect(screen.getByRole('link', { name: 'Tất Cả Rạp' })).toHaveAttribute('href', '/theaters');
  expect(screen.getByRole('link', { name: 'Rạp Yêu Thích' })).toHaveAttribute('href', '/login');
  fireEvent.click(screen.getByRole('button', { name: 'Thành viên' }));
  expect(screen.getByRole('link', { name: 'Tài Khoản Movie' })).toHaveAttribute('href', '/login');
  expect(screen.getByRole('link', { name: 'Quyền Lợi' })).toHaveAttribute('href', '/membership');
  expect(screen.getByRole('link', { name: 'Mua vé ngay' })).toHaveAttribute('href', '/');
});

it.each([
  ['Rạp Chiếu Phim', 'Rạp Yêu Thích', 'theaters'],
  ['Thành viên', 'Tài Khoản Movie', 'profile']
])('điều hướng %s tới mục tài khoản tương ứng', (menu, label, tab) => {
  localStorage.setItem('userInfo', JSON.stringify({ id: 1, username: 'customer', role: 'USER' }));
  const Location = () => {
    const location = useLocation();
    return <span data-testid="location">{location.pathname}:{location.state?.activeTab}</span>;
  };
  render(<MemoryRouter><Header /><Location /></MemoryRouter>);
  fireEvent.click(screen.getByRole('button', { name: menu }));
  fireEvent.click(screen.getByRole('link', { name: label }));
  expect(screen.getByTestId('location')).toHaveTextContent(`/account:${tab}`);
});

it('mở dropdown khi rê chuột và đóng khi rời chuột', () => {
  render(<MemoryRouter><Header /></MemoryRouter>);
  const button = screen.getByRole('button', { name: 'Phim' });
  fireEvent.mouseEnter(button.parentElement);
  expect(screen.getByRole('link', { name: 'Phim Sắp Chiếu' })).toBeVisible();
  fireEvent.click(button);
  expect(screen.getByRole('link', { name: 'Phim Sắp Chiếu' })).toBeVisible();
  fireEvent.mouseLeave(button.parentElement);
  expect(button).toHaveAttribute('aria-expanded', 'false');
});
