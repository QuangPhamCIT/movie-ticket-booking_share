import React from 'react';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, expect, it, vi } from 'vitest';
import axios from 'axios';
import Theaters from '../components/Theaters';
import MembershipBenefits from '../components/MembershipBenefits';

vi.mock('axios', () => ({ default: Object.assign(vi.fn(), { get: vi.fn() }) }));
vi.mock('../components/Header', () => ({ default: () => null }));

afterEach(() => {
  localStorage.clear();
  vi.resetAllMocks();
  vi.restoreAllMocks();
});

it('hiển thị tất cả rạp từ API, kể cả rạp tạm ngưng', async () => {
  axios.get.mockResolvedValue({ data: { success: true, data: [
    { id: 1, name: 'Rạp A', city: 'Hội An' },
    { id: 2, name: 'Rạp B', status: 'PAUSED' }
  ] } });
  render(<MemoryRouter><Theaters /></MemoryRouter>);
  expect(await screen.findByText('Rạp A')).toBeInTheDocument();
  expect(screen.getByText('Rạp B')).toBeInTheDocument();
  expect(screen.getByText('Đang tạm ngưng')).toBeInTheDocument();
  expect(screen.getByText('Rạp B').closest('article')).toHaveClass('theater-card-paused');
  expect(screen.getByText('Rạp A').closest('article')).not.toHaveClass('theater-card-paused');
});

it('thêm và bỏ yêu thích trên trang rạp, kể cả rạp tạm ngưng', async () => {
  const token = `x.${btoa(JSON.stringify({ exp: Math.floor(Date.now() / 1000) + 3600 }))}.x`;
  localStorage.setItem('token', token);
  axios.get.mockImplementation(async url => ({ data: { success: true, data: url.endsWith('/api/theaters')
    ? [{ id: 1, name: 'Rạp A' }, { id: 2, name: 'Rạp B', status: 'PAUSED' }] : [1] } }));
  axios.mockResolvedValue({ data: { success: true } });
  render(<MemoryRouter><Theaters /></MemoryRouter>);
  const oldFavorite = await screen.findByRole('button', { name: 'Bỏ yêu thích Rạp A' });
  expect(oldFavorite).toHaveAttribute('aria-pressed', 'true');
  const pausedCard = screen.getByText('Rạp B').closest('article');
  fireEvent.click(within(pausedCard).getByRole('button', { name: 'Thêm yêu thích Rạp B' }));
  expect(await within(pausedCard).findByRole('button', { name: 'Bỏ yêu thích Rạp B' })).toHaveAttribute('aria-pressed', 'true');
  expect(axios).toHaveBeenCalledWith(expect.objectContaining({
    method: 'put', url: expect.stringContaining('/favorite-theaters/2'),
    headers: { Authorization: `Bearer ${token}` }
  }));
  fireEvent.click(oldFavorite);
  expect(await screen.findByRole('button', { name: 'Thêm yêu thích Rạp A' })).toHaveAttribute('aria-pressed', 'false');
  expect(axios).toHaveBeenCalledWith(expect.objectContaining({ method: 'delete', url: expect.stringContaining('/favorite-theaters/1') }));
});

it('chuyển đến đăng nhập nếu khách chưa đăng nhập chọn yêu thích', async () => {
  axios.get.mockResolvedValue({ data: { success: true, data: [{ id: 1, name: 'Rạp A' }] } });
  render(<MemoryRouter initialEntries={['/theaters']}><Routes>
    <Route path="/theaters" element={<Theaters />} /><Route path="/login" element={<p>Trang đăng nhập</p>} />
  </Routes></MemoryRouter>);
  fireEvent.click(await screen.findByRole('button', { name: 'Thêm yêu thích Rạp A' }));
  expect(screen.getByText('Trang đăng nhập')).toBeInTheDocument();
  expect(axios).not.toHaveBeenCalled();
});

it('thông báo lỗi khi tải yêu thích và cho phép thử lại', async () => {
  const token = `x.${btoa(JSON.stringify({ exp: Math.floor(Date.now() / 1000) + 3600 }))}.x`;
  localStorage.setItem('token', token);
  vi.spyOn(console, 'error').mockImplementation(() => {});
  let attempts = 0;
  axios.get.mockImplementation(async url => {
    if (url.endsWith('/api/theaters')) return { data: { success: true, data: [{ id: 1, name: 'Rạp A' }] } };
    if (attempts++ === 0) throw new Error('network');
    return { data: { success: true, data: [1] } };
  });
  render(<MemoryRouter><Theaters /></MemoryRouter>);
  expect(await screen.findByRole('alert')).toHaveTextContent('Không thể tải rạp yêu thích');
  expect(await screen.findByRole('button', { name: 'Thêm yêu thích Rạp A' })).toBeDisabled();
  fireEvent.click(screen.getByRole('button', { name: 'Thử lại' }));
  expect(await screen.findByRole('button', { name: 'Bỏ yêu thích Rạp A' })).toBeEnabled();
});

it('giữ trạng thái yêu thích khi cập nhật thất bại', async () => {
  const token = `x.${btoa(JSON.stringify({ exp: Math.floor(Date.now() / 1000) + 3600 }))}.x`;
  localStorage.setItem('token', token);
  vi.spyOn(console, 'error').mockImplementation(() => {});
  axios.get.mockImplementation(async url => ({ data: { success: true, data: url.endsWith('/api/theaters')
    ? [{ id: 1, name: 'Rạp A' }] : [] } }));
  axios.mockRejectedValue(new Error('network'));
  render(<MemoryRouter><Theaters /></MemoryRouter>);
  const favorite = await screen.findByRole('button', { name: 'Thêm yêu thích Rạp A' });
  await waitFor(() => expect(favorite).toBeEnabled());
  fireEvent.click(favorite);
  expect(await screen.findByRole('alert')).toHaveTextContent('Không thể cập nhật rạp yêu thích');
  expect(screen.getByRole('button', { name: 'Thêm yêu thích Rạp A' })).toHaveAttribute('aria-pressed', 'false');
});

it('hiển thị quyền lợi theo cấu hình API thay vì giá trị cố định', async () => {
  axios.get.mockResolvedValue({ data: { success: true, data: [
    { name: 'MEMBER', minSpending: 0, discountPercent: 0, pointMultiplierX10: 10 },
    { name: 'GOLD', minSpending: 4000000, discountPercent: 7, pointMultiplierX10: 15 }
  ] } });
  render(<MembershipBenefits />);
  expect(await screen.findByText('ĐỒNG')).toBeInTheDocument();
  expect(screen.getByText('Giảm giá vé: 7%')).toBeInTheDocument();
  expect(screen.getByText('Chi tiêu từ: 4.000.000đ')).toBeInTheDocument();
});

it('thông báo lỗi và cho phép tải lại quyền lợi', async () => {
  vi.spyOn(console, 'error').mockImplementation(() => {});
  axios.get.mockRejectedValueOnce(new Error('network')).mockResolvedValueOnce({
    data: { success: true, data: [{ name: 'SILVER', minSpending: 1500000, discountPercent: 3, pointMultiplierX10: 12 }] }
  });
  render(<MembershipBenefits />);
  expect(await screen.findByRole('alert')).toHaveTextContent('Không thể tải quyền lợi');
  fireEvent.click(screen.getByRole('button', { name: 'Thử lại' }));
  expect(await screen.findByText('BẠC')).toBeInTheDocument();
});
