import React, { useState } from 'react';
import {
  CheckCircle2,
  Clock,
  MessageCircle,
  Send,
} from 'lucide-react';
import InteractiveBodyMap from './InteractiveBodyMap';
import { HOSPITAL_NAME } from './Navbar';
import { BOOKING_STEPS, PHARMACY_ITEMS } from '../constants/clinicHomeContent';
import { consultationApi } from '../services/api';

export default function ClinicHomePage({ onBookNow, onBookSpecialty }) {
  const [consultPhone, setConsultPhone] = useState('');
  const [consultNote, setConsultNote] = useState('');
  const [consultError, setConsultError] = useState('');
  const [consultSubmitting, setConsultSubmitting] = useState(false);
  const [consultSubmitted, setConsultSubmitted] = useState(false);

  const handleSelectSpecialty = (selection) => {
    if (typeof onBookSpecialty === 'function') {
      onBookSpecialty(selection);
      return;
    }
    onBookNow?.();
  };

  const handleConsultSubmit = async (e) => {
    e.preventDefault();
    const digits = consultPhone.replace(/[^0-9]/g, '');
    if (digits.length < 8) {
      setConsultError('Vui lòng nhập số điện thoại hợp lệ (tối thiểu 8 chữ số).');
      return;
    }
    setConsultError('');
    setConsultSubmitting(true);
    try {
      await consultationApi.submitPublic({
        phone: consultPhone.trim(),
        symptomNote: consultNote.trim(),
      });
      setConsultSubmitted(true);
      setConsultNote('');
    } catch (err) {
      setConsultError(err.message || 'Không gửi được yêu cầu tư vấn. Vui lòng thử lại.');
    } finally {
      setConsultSubmitting(false);
    }
  };

  return (
    <div className="clinic-home clinic-home--compact">
      {/* 1. Hero gọn thoáng — không lặp lại nút Đặt lịch / Lịch sử với Navbar */}
      <section className="clinic-hero-compact" aria-labelledby="clinic-hero-title">
        <div className="clinic-hero-compact-copy">
          <span className="clinic-hero-hours">
            <Clock size={14} aria-hidden="true" />
            <span>Mở cửa 07:30 – 20:00 mỗi ngày</span>
          </span>
          <h1 id="clinic-hero-title" className="clinic-hero-compact-title">
            {HOSPITAL_NAME}
          </h1>
          <p className="clinic-hero-compact-sub">
            Chạm chọn vùng khó chịu bên dưới để đặt lịch khám nhanh bằng số điện thoại.
          </p>
        </div>
      </section>

      {/* 2. Trọng tâm ưu tiên: Interactive Body Map (Người lớn / Trẻ em + Nhánh cây) */}
      <InteractiveBodyMap onBookSpecialty={handleSelectSpecialty} />

      {/* 3. Thanh các bước thu gọn (01 → 02 → 03) */}
      <section className="clinic-steps-strip clinic-steps-strip--slim" aria-label="Các bước đặt lịch khám">
        {BOOKING_STEPS.map((item) => (
          <div key={item.num} className="clinic-steps-strip-item">
            <span className="clinic-steps-strip-num">{item.num}</span>
            <span className="clinic-steps-strip-label">{item.label}</span>
          </div>
        ))}
      </section>

      {/* 4. Nhà thuốc & Tư vấn online */}
      <section className="clinic-section clinic-pharmacy-band" aria-labelledby="pharmacy-title">
        <div className="clinic-section-header">
          <h2 id="pharmacy-title" className="clinic-section-title">
            Nhà thuốc Phòng khám &amp; Chăm sóc sức khỏe
          </h2>
          <p className="clinic-section-subtitle">
            Các nhóm sản phẩm hỗ trợ sức khỏe và gói kiểm tra cơ bản tại phòng khám.
          </p>
        </div>

        <div className="clinic-pharmacy-grid">
          {PHARMACY_ITEMS.map((item) => {
            const Icon = item.icon;
            return (
              <article key={item.name} className="clinic-pharmacy-card">
                <div className="clinic-pharmacy-top">
                  <div className="clinic-pharmacy-icon" aria-hidden="true">
                    <Icon size={20} />
                  </div>
                  <span
                    className={`clinic-pill-badge ${
                      item.badgeTone === 'mint'
                        ? 'clinic-pill-badge--mint'
                        : 'clinic-pill-badge--teal'
                    }`}
                  >
                    {item.badge}
                  </span>
                </div>
                <h3 className="clinic-pharmacy-name">{item.name}</h3>
                <p className="clinic-pharmacy-desc">{item.desc}</p>
              </article>
            );
          })}
        </div>

        {/* Mục Tư vấn online (khác với Đặt lịch khám trực tiếp) */}
        <div className="online-consult-box" id="tu-van-online">
          <div className="online-consult-head">
            <div className="online-consult-icon" aria-hidden="true">
              <MessageCircle size={20} />
            </div>
            <div>
              <h3 className="online-consult-title">Tư vấn online</h3>
              <p className="online-consult-sub">
                Đăng ký tư vấn trực tuyến với chuyên viên — <strong>không phải</strong> đặt lịch khám trực tiếp tại phòng khám.
              </p>
            </div>
          </div>

          {consultSubmitted ? (
            <div className="online-consult-success" role="status" aria-live="polite">
              <CheckCircle2 size={20} aria-hidden="true" />
              <div>
                <strong>Đã ghi nhận yêu cầu tư vấn online!</strong>
                <p>
                  Chuyên viên sẽ liên hệ qua số <strong>{consultPhone}</strong> trong thời gian sớm nhất.
                </p>
              </div>
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                onClick={() => {
                  setConsultSubmitted(false);
                  setConsultPhone('');
                }}
              >
                Gửi yêu cầu khác
              </button>
            </div>
          ) : (
            <form onSubmit={handleConsultSubmit} className="online-consult-form">
              <div className="form-field">
                <label className="form-label" htmlFor="consultPhoneInput">
                  Số điện thoại *
                </label>
                <input
                  id="consultPhoneInput"
                  type="tel"
                  inputMode="tel"
                  className="form-control"
                  value={consultPhone}
                  onChange={(e) => {
                    setConsultPhone(e.target.value);
                    if (consultError) setConsultError('');
                  }}
                  placeholder="Nhập SĐT để chuyên viên gọi lại"
                  required
                />
              </div>

              <div className="form-field">
                <label className="form-label" htmlFor="consultNoteInput">
                  Triệu chứng / nội dung cần tư vấn (không bắt buộc)
                </label>
                <input
                  id="consultNoteInput"
                  type="text"
                  className="form-control"
                  value={consultNote}
                  onChange={(e) => setConsultNote(e.target.value)}
                  placeholder="Ví dụ: Tư vấn thuốc huyết áp, ho kéo dài..."
                  maxLength={250}
                />
              </div>

              <button type="submit" className="btn btn-primary online-consult-btn" disabled={consultSubmitting}>
                <Send size={16} aria-hidden="true" />
                <span>{consultSubmitting ? 'Đang gửi...' : 'Gửi yêu cầu tư vấn'}</span>
              </button>

              {consultError && (
                <p className="online-consult-error" role="alert">
                  {consultError}
                </p>
              )}
            </form>
          )}
        </div>
      </section>
    </div>
  );
}
