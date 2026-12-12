import React, { useEffect, useState } from 'react';
import QRCode from 'qrcode';
import { Calendar, CalendarPlus, Download, FileText, QrCode, Stethoscope, User } from 'lucide-react';
import { HOSPITAL_NAME } from './Navbar';

const CLINIC_LOCATION = 'Phòng khám Đa khoa MediSession, 215 Hồng Bàng, Phường 11, Quận 5, TP.HCM';

function parseCalendarRange(rawDate, rawStartTime) {
  if (!rawDate) return null;
  const datePart = String(rawDate).trim().slice(0, 10);
  const timeMatch = String(rawStartTime || '08:00').match(/(\d{1,2}):(\d{2})/);
  const hh = timeMatch ? Number(timeMatch[1]) : 8;
  const mm = timeMatch ? Number(timeMatch[2]) : 0;

  const startDt = new Date(`${datePart}T${String(hh).padStart(2, '0')}:${String(mm).padStart(2, '0')}:00`);
  if (Number.isNaN(startDt.getTime())) return null;
  const endDt = new Date(startDt.getTime() + 60 * 60 * 1000);

  const fmt = (d) =>
    `${d.getFullYear()}${String(d.getMonth() + 1).padStart(2, '0')}${String(d.getDate()).padStart(2, '0')}T${String(d.getHours()).padStart(2, '0')}${String(d.getMinutes()).padStart(2, '0')}00`;

  return { start: fmt(startDt), end: fmt(endDt) };
}

function buildGoogleCalendarUrl({ appointmentId, doctorName, specialty, rawDate, rawStartTime }) {
  const range = parseCalendarRange(rawDate, rawStartTime);
  const title = `Khám bệnh - ${HOSPITAL_NAME} (#${appointmentId})`;
  const details = [
    `Mã lịch hẹn: #${appointmentId}`,
    `Bác sĩ: ${doctorName || 'Hệ thống sắp xếp'}`,
    `Chuyên khoa: ${specialty || 'Đa khoa'}`,
    'Lưu ý: Vui lòng mang theo CCCD/BHYT và đến trước giờ hẹn 15 phút.',
  ].join('\n');

  const params = new URLSearchParams({
    action: 'TEMPLATE',
    text: title,
    details,
    location: CLINIC_LOCATION,
    ctz: 'Asia/Ho_Chi_Minh',
  });
  if (range) {
    params.set('dates', `${range.start}/${range.end}`);
  }
  return `https://calendar.google.com/calendar/render?${params.toString()}`;
}

function getPrepNotes(specialty) {
  const spec = (specialty || '').toLowerCase();
  const isInternalOrLab =
    spec.includes('nội') ||
    spec.includes('xét nghiệm') ||
    spec.includes('tiểu đường') ||
    spec.includes('tổng quát');

  return [
    'Mang theo CCCD/CMND và thẻ BHYT (nếu có) để đối chiếu thông tin.',
    'Có mặt tại quầy tiếp đón Phòng khám Đa khoa trước giờ hẹn 15 phút.',
    isInternalOrLab
      ? `Lưu ý chuyên khoa (${specialty}): vui lòng nhịn ăn sáng (chỉ uống nước lọc) để thuận tiện xét nghiệm.`
      : 'Nếu khám chuyên khoa Nội hoặc có chỉ định Xét nghiệm, vui lòng nhịn ăn sáng trước khi đến.',
  ];
}

export default function AppointmentTicketCard({
  appointmentId,
  patientName,
  phone,
  doctorName,
  specialty,
  dateLabel,
  timeLabel,
  rawDate,
  rawStartTime,
}) {
  const [qrDataUrl, setQrDataUrl] = useState('');
  const [downloading, setDownloading] = useState(false);

  useEffect(() => {
    let active = true;
    if (!appointmentId) {
      setQrDataUrl('');
      return undefined;
    }

    QRCode.toDataURL(String(appointmentId), {
      width: 180,
      margin: 1,
      color: {
        dark: '#0F172A',
        light: '#FFFFFF',
      },
    })
      .then((url) => {
        if (active) setQrDataUrl(url);
      })
      .catch(() => {
        if (active) setQrDataUrl('');
      });

    return () => {
      active = false;
    };
  }, [appointmentId]);

  const prepNotes = getPrepNotes(specialty);
  const googleCalUrl = buildGoogleCalendarUrl({
    appointmentId,
    doctorName,
    specialty,
    rawDate,
    rawStartTime,
  });

  const handleDownloadIcs = () => {
    const range = parseCalendarRange(rawDate, rawStartTime);
    if (!range) return;
    const nowStamp = new Date().toISOString().replace(/[-:]/g, '').split('.')[0] + 'Z';
    const icsContent = [
      'BEGIN:VCALENDAR',
      'VERSION:2.0',
      'PRODID:-//MediSession//Clinic Booking//VI',
      'BEGIN:VEVENT',
      `UID:appointment-${appointmentId}@medisession.local`,
      `DTSTAMP:${nowStamp}`,
      `DTSTART;TZID=Asia/Ho_Chi_Minh:${range.start}`,
      `DTEND;TZID=Asia/Ho_Chi_Minh:${range.end}`,
      `SUMMARY:Khám bệnh - ${HOSPITAL_NAME} (#${appointmentId})`,
      `DESCRIPTION:Mã lịch hẹn: #${appointmentId}\\nBác sĩ: ${doctorName || 'Hệ thống sắp xếp'}\\nChuyên khoa: ${specialty || 'Đa khoa'}\\nLưu ý: Vui lòng đến trước 15 phút.`,
      `LOCATION:${CLINIC_LOCATION}`,
      'END:VEVENT',
      'END:VCALENDAR',
    ].join('\r\n');

    const blob = new Blob([icsContent], { type: 'text/calendar;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `lich-kham-${appointmentId}.ics`;
    link.click();
    URL.revokeObjectURL(url);
  };

  const handleDownloadTicket = async () => {
    if (!appointmentId || downloading) return;
    setDownloading(true);
    try {
      const canvas = document.createElement('canvas');
      canvas.width = 820;
      canvas.height = 480;
      const ctx = canvas.getContext('2d');
      if (!ctx) return;

      // Background
      ctx.fillStyle = '#FFFFFF';
      ctx.fillRect(0, 0, canvas.width, canvas.height);

      // Top header bar
      ctx.fillStyle = '#0284C7';
      ctx.fillRect(0, 0, canvas.width, 84);

      ctx.fillStyle = '#FFFFFF';
      ctx.font = 'bold 22px sans-serif';
      ctx.fillText(HOSPITAL_NAME.toUpperCase(), 32, 38);
      ctx.font = '16px sans-serif';
      ctx.fillStyle = '#E0F2FE';
      ctx.fillText('PHIẾU HẸN KHÁM BỆNH', 32, 66);

      // Appointment ID badge on top right
      ctx.fillStyle = '#FFFFFF';
      ctx.font = 'bold 26px sans-serif';
      const codeText = `MÃ: #${appointmentId}`;
      const codeWidth = ctx.measureText(codeText).width;
      ctx.fillText(codeText, canvas.width - codeWidth - 32, 54);

      // Left info rows
      const rows = [
        ['Bệnh nhân:', `${patientName || '--'} (${phone || '--'})`],
        ['Bác sĩ phụ trách:', doctorName || 'Hệ thống sắp xếp'],
        ['Chuyên khoa:', specialty || 'Đa khoa'],
        ['Ngày & Giờ khám:', `${dateLabel || '--'} · ${timeLabel || '--'}`],
      ];

      let y = 132;
      rows.forEach(([label, value]) => {
        ctx.fillStyle = '#64748B';
        ctx.font = 'bold 16px sans-serif';
        ctx.fillText(label, 32, y);
        ctx.fillStyle = '#0F172A';
        ctx.font = 'bold 19px sans-serif';
        ctx.fillText(String(value), 205, y);
        y += 44;
      });

      // Prep notes box
      ctx.fillStyle = '#F8FAFC';
      ctx.fillRect(32, 310, 520, 140);
      ctx.strokeStyle = '#CBD5E1';
      ctx.lineWidth = 1.5;
      ctx.strokeRect(32, 310, 520, 140);

      ctx.fillStyle = '#0369A1';
      ctx.font = 'bold 15px sans-serif';
      ctx.fillText('Lưu ý chuẩn bị trước khi khám:', 48, 336);

      ctx.fillStyle = '#334155';
      ctx.font = '13.5px sans-serif';
      prepNotes.forEach((note, idx) => {
        const truncated = note.length > 68 ? `${note.slice(0, 65)}...` : note;
        ctx.fillText(`• ${truncated}`, 48, 364 + idx * 26);
      });

      // QR Code on right
      if (qrDataUrl) {
        const img = new Image();
        await new Promise((resolve, reject) => {
          img.onload = resolve;
          img.onerror = reject;
          img.src = qrDataUrl;
        });
        ctx.fillStyle = '#F8FAFC';
        ctx.fillRect(584, 114, 204, 240);
        ctx.strokeStyle = '#CBD5E1';
        ctx.strokeRect(584, 114, 204, 240);
        ctx.drawImage(img, 606, 130, 160, 160);
        ctx.fillStyle = '#475569';
        ctx.font = 'bold 14px sans-serif';
        ctx.fillText(`Mã QR: #${appointmentId}`, 636, 322);
      }

      const link = document.createElement('a');
      link.download = `phieu-hen-${appointmentId}.png`;
      link.href = canvas.toDataURL('image/png');
      link.click();
    } catch {
      // Fallback to browser print if canvas export fails
      window.print();
    } finally {
      setDownloading(false);
    }
  };

  return (
    <div className="ticket-card" role="region" aria-label="Phiếu hẹn khám">
      <div className="ticket-header">
        <div>
          <span className="ticket-eyebrow">{HOSPITAL_NAME}</span>
          <h3 className="ticket-title">Phiếu hẹn khám bệnh · #{appointmentId}</h3>
        </div>
        <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap' }}>
          <a
            href={googleCalUrl}
            target="_blank"
            rel="noopener noreferrer"
            className="btn btn-outline-primary btn-sm"
            style={{ textDecoration: 'none' }}
          >
            <CalendarPlus size={15} aria-hidden="true" />
            <span>Thêm vào Google Calendar</span>
          </a>
          <button
            type="button"
            className="btn btn-secondary btn-sm"
            onClick={handleDownloadIcs}
          >
            <Calendar size={15} aria-hidden="true" />
            <span>Tải lịch (.ics)</span>
          </button>
          <button
            type="button"
            className="btn btn-primary btn-sm"
            onClick={handleDownloadTicket}
            disabled={downloading}
          >
            <Download size={15} aria-hidden="true" />
            <span>{downloading ? 'Đang tạo ảnh...' : 'Tải ảnh phiếu hẹn'}</span>
          </button>
        </div>
      </div>

      <div className="ticket-body">
        <div className="ticket-details">
          <div className="ticket-row">
            <span className="ticket-label">
              <User size={15} aria-hidden="true" />
              <span>Bệnh nhân</span>
            </span>
            <strong className="ticket-value">
              {patientName || '--'} ({phone || '--'})
            </strong>
          </div>

          <div className="ticket-row">
            <span className="ticket-label">
              <Stethoscope size={15} aria-hidden="true" />
              <span>Bác sĩ</span>
            </span>
            <strong className="ticket-value">{doctorName || 'Hệ thống sắp xếp'}</strong>
          </div>

          <div className="ticket-row">
            <span className="ticket-label">
              <FileText size={15} aria-hidden="true" />
              <span>Chuyên khoa</span>
            </span>
            <strong className="ticket-value">{specialty || 'Đa khoa'}</strong>
          </div>

          <div className="ticket-row">
            <span className="ticket-label">
              <Calendar size={15} aria-hidden="true" />
              <span>Giờ khám</span>
            </span>
            <strong className="ticket-value">
              {dateLabel || '--'} · {timeLabel || '--'}
            </strong>
          </div>

          <div className="ticket-notes">
            <div className="ticket-notes-title">Lưu ý chuẩn bị trước khi khám:</div>
            <ul className="ticket-notes-list">
              {prepNotes.map((note, idx) => (
                <li key={idx}>{note}</li>
              ))}
            </ul>
          </div>
        </div>

        <div className="ticket-qr-box">
          {qrDataUrl ? (
            <img
              src={qrDataUrl}
              alt={`Mã QR lịch hẹn #${appointmentId}`}
              className="ticket-qr-img"
            />
          ) : (
            <div className="ticket-qr-placeholder">
              <QrCode size={42} color="#64748B" />
            </div>
          )}
          <span className="ticket-qr-caption">Mã QR: #{appointmentId}</span>
        </div>
      </div>
    </div>
  );
}
