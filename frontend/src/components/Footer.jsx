import React from 'react';
import { HOSPITAL_NAME } from './Navbar';

export default function Footer() {
  return (
    <footer className="footer">
      <div className="footer-inner">
        <div className="footer-item">
          <span className="footer-label">Phòng khám</span>
          <span className="footer-value">{HOSPITAL_NAME}</span>
        </div>

        <div className="footer-item">
          <span className="footer-label">Địa chỉ</span>
          <span className="footer-value">215 Hồng Bàng, Phường 11, Quận 5, TP.HCM</span>
        </div>

        <div className="footer-item">
          <span className="footer-label">Số điện thoại liên hệ</span>
          <span className="footer-value">(028) 3855 4137</span>
        </div>

        <div className="footer-item">
          <span className="footer-label">Giờ làm việc</span>
          <span className="footer-value">Thứ 2 - Thứ 7: 07:00 - 17:00</span>
        </div>
      </div>
    </footer>
  );
}
