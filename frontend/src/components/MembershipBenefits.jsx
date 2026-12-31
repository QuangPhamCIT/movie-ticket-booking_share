import React, { useEffect, useState } from 'react';
import axios from 'axios';
import { API_BASE_URL } from '../config';
import { getMembershipLabel } from '../utils/membershipUtils';
import Header from './Header';
import './PublicInfo.css';

const MembershipBenefits = () => {
  const [tiers, setTiers] = useState([]);
  const [status, setStatus] = useState('loading');
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let active = true;
    const load = async () => {
      setStatus('loading');
      try {
        const response = await axios.get(`${API_BASE_URL}/api/membership-tiers`);
        if (!response.data.success || !Array.isArray(response.data.data) ||
            response.data.data.some(tier => typeof tier.name !== 'string' ||
              !Number.isFinite(tier.minSpending) || !Number.isFinite(tier.discountPercent) ||
              !Number.isFinite(tier.pointMultiplierX10))) {
          throw new Error('Dữ liệu quyền lợi không hợp lệ');
        }
        if (active) {
          setTiers(response.data.data);
          setStatus('ready');
        }
      } catch (error) {
        console.error('Không thể tải quyền lợi thành viên:', error);
        if (active) setStatus('error');
      }
    };
    load();
    return () => { active = false; };
  }, [attempt]);

  return (
    <>
      <Header />
      <main className="public-info">
        <h1>Quyền Lợi Thành Viên</h1>
        <p>Hạng thành viên được xét theo tổng chi tiêu và không bị hạ khi đổi điểm.</p>
        {status === 'loading' && <p>Đang tải quyền lợi...</p>}
        {status === 'error' && <div role="alert">Không thể tải quyền lợi thành viên. <button onClick={() => setAttempt(value => value + 1)}>Thử lại</button></div>}
        {status === 'ready' && (tiers.length ? (
          <div className="public-info-grid">
            {tiers.map(tier => (
              <article className="public-info-card" key={tier.name}>
                <h2>{getMembershipLabel(tier.name)}</h2>
                <p>Chi tiêu từ: {tier.minSpending.toLocaleString('vi-VN')}đ</p>
                <p>Giảm giá vé: {tier.discountPercent}%</p>
                <p>Hệ số tích điểm: ×{(tier.pointMultiplierX10 / 10).toLocaleString('vi-VN')}</p>
              </article>
            ))}
          </div>
        ) : <p>Chưa có thông tin quyền lợi thành viên.</p>)}
        <p>1 điểm đổi được 500đ; mức đổi tối đa bằng 50% giá sau giảm theo hạng.</p>
      </main>
    </>
  );
};

export default MembershipBenefits;
