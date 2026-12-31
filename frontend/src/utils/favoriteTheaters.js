import axios from 'axios';
import { API_BASE_URL } from '../config';

export async function fetchFavoriteTheaters(token) {
  const response = await axios.get(`${API_BASE_URL}/api/users/favorite-theaters`, {
    headers: { Authorization: `Bearer ${token}` }
  });
  if (!response.data.success || !Array.isArray(response.data.data)) {
    throw new Error('Dữ liệu rạp yêu thích không hợp lệ.');
  }
  return response.data.data;
}

export async function updateFavoriteTheater(token, theaterId, isFavorite) {
  const response = await axios({
    method: isFavorite ? 'delete' : 'put',
    url: `${API_BASE_URL}/api/users/favorite-theaters/${theaterId}`,
    headers: { Authorization: `Bearer ${token}` }
  });
  if (!response.data.success) throw new Error(response.data.message || 'Không thể cập nhật rạp yêu thích.');
}
