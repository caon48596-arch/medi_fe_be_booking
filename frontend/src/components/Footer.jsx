import React from 'react';
import { Clock, MapPin, Phone, Stethoscope } from 'lucide-react';
import { HOSPITAL_NAME } from './Navbar';

export default function Footer({ onOpenDoctorPortal }) {
  return (
    <footer className="footer">
      <div className="footer-inner">
        <div className="footer-item">
          <span className="footer-label">Phòng khám</span>
          <span className="footer-value">{HOSPITAL_NAME}</span>
          {onOpenDoctorPortal && (
            <button
              type="button"
              className="footer-staff-link"
              onClick={onOpenDoctorPortal}
            >
              <Stethoscope size={14} aria-hidden="true" />
              <span>Cổng Bác sĩ &amp; Quản trị</span>
            </button>
          )}
        </div>

        <div className="footer-item">
          <span className="footer-label">Địa chỉ</span>
          <span className="footer-value footer-icon-value">
            <MapPin size={16} aria-hidden="true" />
            <span>215 Hồng Bàng, Phường 11, Quận 5, TP.HCM</span>
          </span>
        </div>

        <div className="footer-item">
          <span className="footer-label">Gọi nhanh</span>
          <a href="tel:02838554137" className="footer-value footer-phone-link">
            <Phone size={16} aria-hidden="true" />
            <span>(028) 3855 4137</span>
          </a>
        </div>

        <div className="footer-item">
          <span className="footer-label">Giờ mở cửa</span>
          <span className="footer-value footer-icon-value">
            <Clock size={16} aria-hidden="true" />
            <span>Thứ 2 – Chủ nhật: 07:30 – 20:00</span>
          </span>
        </div>
      </div>
    </footer>
  );
}
