import React from 'react';
import {
  CalendarCheck,
  Clock,
  HeartPulse,
  MapPin,
  Phone,
  Search,
  ShieldCheck,
  Stethoscope,
} from 'lucide-react';
import clinicHero from '../assets/hospital-hero.jpg';
import { HOSPITAL_NAME } from './Navbar';

const SPECIALTIES = [
  {
    name: 'Nội tổng quát',
    desc: 'Khám sức khỏe định kỳ, tầm soát bệnh lý nội khoa và tư vấn điều trị.',
  },
  {
    name: 'Tim mạch',
    desc: 'Theo dõi huyết áp, rối loạn nhịp tim và chăm sóc sức khỏe tim mạch.',
  },
  {
    name: 'Nhi khoa',
    desc: 'Khám và tư vấn dinh dưỡng, hô hấp, tiêu hóa cho trẻ em.',
  },
  {
    name: 'Tai Mũi Họng',
    desc: 'Điều trị viêm xoang, viêm họng, ù tai và các bệnh lý hô hấp trên.',
  },
  {
    name: 'Da liễu',
    desc: 'Khám các vấn đề về da, dị ứng, viêm da cơ địa an toàn, nhẹ nhàng.',
  },
  {
    name: 'Cơ xương khớp',
    desc: 'Thăm khám đau nhức xương khớp, thoái hóa và phục hồi vận động.',
  },
];

const BOOKING_STEPS = [
  {
    step: 'Bước 1',
    title: 'Chọn chuyên khoa & giờ khám',
    desc: 'Chọn chuyên khoa phù hợp, bác sĩ và khung giờ còn trống theo ngày mong muốn.',
  },
  {
    step: 'Bước 2',
    title: 'Điền thông tin cơ bản',
    desc: 'Chỉ cần họ tên, số điện thoại và triệu chứng — hoàn toàn không cần tạo tài khoản.',
  },
  {
    step: 'Bước 3',
    title: 'Nhận mã hẹn & đến khám',
    desc: 'Lưu mã đặt lịch để tra cứu lại bất cứ lúc nào và đến phòng khám đúng giờ hẹn.',
  },
];

export default function ClinicHomePage({ onBookNow, onLookup }) {
  return (
    <div className="clinic-home">
      {/* Hero section */}
      <section className="clinic-hero card" aria-labelledby="clinic-hero-title">
        <div className="clinic-hero-content">
          <div className="clinic-hero-badge">
            <ShieldCheck size={16} aria-hidden="true" />
            <span>{HOSPITAL_NAME}</span>
          </div>

          <h1 id="clinic-hero-title" className="clinic-hero-title">
            Khám chữa bệnh tận tâm, đặt lịch nhanh gọn cho mọi gia đình
          </h1>

          <p className="clinic-hero-desc">
            <strong>Phòng khám Đa khoa MediSession</strong> cung cấp dịch vụ thăm
            khám đa chuyên khoa với quy trình rõ ràng, chữ lớn dễ đọc, thân thiện
            với người lớn tuổi và không cần tạo tài khoản khi đặt lịch.
          </p>

          <div className="clinic-hero-actions">
            <button
              type="button"
              className="btn btn-primary clinic-cta-primary"
              onClick={onBookNow}
            >
              <CalendarCheck size={20} aria-hidden="true" />
              <span>Đặt lịch khám ngay</span>
            </button>

            <button
              type="button"
              className="btn btn-outline-primary clinic-cta-secondary"
              onClick={onLookup}
            >
              <Search size={18} aria-hidden="true" />
              <span>Tra cứu lịch hẹn</span>
            </button>
          </div>
        </div>

        <div className="clinic-hero-media">
          <img
            src={clinicHero}
            alt="Không gian Phòng khám Đa khoa MediSession"
            className="clinic-hero-img"
          />
        </div>
      </section>

      {/* Khối 1: Chuyên khoa nổi bật */}
      <section className="clinic-section card" aria-labelledby="specialties-title">
        <div className="clinic-section-head">
          <div className="clinic-section-icon">
            <Stethoscope size={20} aria-hidden="true" />
          </div>
          <div>
            <h2 id="specialties-title" className="clinic-section-title">
              Chuyên khoa nổi bật tại Phòng khám Đa khoa
            </h2>
            <p className="clinic-section-subtitle">
              Đội ngũ bác sĩ giàu kinh nghiệm, thăm khám nhẹ nhàng và giải thích rõ ràng.
            </p>
          </div>
        </div>

        <div className="clinic-specialties-grid">
          {SPECIALTIES.map((item) => (
            <div key={item.name} className="clinic-info-box">
              <div className="clinic-info-box-title">
                <HeartPulse size={17} color="#0284C7" aria-hidden="true" />
                <span>{item.name}</span>
              </div>
              <p className="clinic-info-box-desc">{item.desc}</p>
            </div>
          ))}
        </div>
      </section>

      {/* Khối 2: Quy trình đặt lịch 3 bước đơn giản */}
      <section className="clinic-section card" aria-labelledby="steps-title">
        <div className="clinic-section-head">
          <div className="clinic-section-icon">
            <CalendarCheck size={20} aria-hidden="true" />
          </div>
          <div>
            <h2 id="steps-title" className="clinic-section-title">
              Quy trình đặt lịch 3 bước đơn giản
            </h2>
            <p className="clinic-section-subtitle">
              Không cần tạo tài khoản, không cần nhớ mật khẩu — thao tác xong trong 1 phút.
            </p>
          </div>
        </div>

        <div className="clinic-steps-grid">
          {BOOKING_STEPS.map((item) => (
            <div key={item.step} className="clinic-step-card">
              <span className="clinic-step-badge">{item.step}</span>
              <h3 className="clinic-step-title">{item.title}</h3>
              <p className="clinic-step-desc">{item.desc}</p>
            </div>
          ))}
        </div>
      </section>

      {/* Khối 3: Giờ làm việc & Địa chỉ / Hotline phòng khám */}
      <section className="clinic-section card" aria-labelledby="contact-title">
        <div className="clinic-section-head">
          <div className="clinic-section-icon">
            <Clock size={20} aria-hidden="true" />
          </div>
          <div>
            <h2 id="contact-title" className="clinic-section-title">
              Giờ làm việc &amp; Liên hệ Phòng khám Đa khoa
            </h2>
            <p className="clinic-section-subtitle">
              Quý khách có thể đến trực tiếp hoặc gọi hotline để được hướng dẫn tận tình.
            </p>
          </div>
        </div>

        <div className="clinic-contact-grid">
          <div className="clinic-contact-item">
            <div className="clinic-contact-label">
              <Clock size={17} color="#0284C7" aria-hidden="true" />
              <span>Giờ làm việc</span>
            </div>
            <p className="clinic-contact-value">Thứ 2 – Thứ 7: 07:00 – 17:00</p>
            <p className="clinic-contact-note">Phục vụ liên tục buổi sáng và buổi chiều</p>
          </div>

          <div className="clinic-contact-item">
            <div className="clinic-contact-label">
              <MapPin size={17} color="#0284C7" aria-hidden="true" />
              <span>Địa chỉ phòng khám</span>
            </div>
            <p className="clinic-contact-value">215 Hồng Bàng, Phường 11, Quận 5, TP.HCM</p>
            <p className="clinic-contact-note">Khu vực tiếp đón tầng trệt, có lối đi thuận tiện</p>
          </div>

          <div className="clinic-contact-item">
            <div className="clinic-contact-label">
              <Phone size={17} color="#0284C7" aria-hidden="true" />
              <span>Hotline hỗ trợ</span>
            </div>
            <p className="clinic-contact-value">(028) 3855 4137</p>
            <p className="clinic-contact-note">Hỗ trợ đặt lịch và tra cứu cho người lớn tuổi</p>
          </div>
        </div>
      </section>
    </div>
  );
}
