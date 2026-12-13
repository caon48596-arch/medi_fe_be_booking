import React, { useState } from 'react';
import { FileText, Printer, Receipt, X } from 'lucide-react';
import { HOSPITAL_NAME } from './Navbar';

const formatDateVN = (isoDate) => {
  if (!isoDate) return '--';
  const parts = String(isoDate).split('-');
  if (parts.length !== 3) return isoDate;
  return `${parts[2]}/${parts[1]}/${parts[0]}`;
};

const formatVND = (amount) => {
  if (amount === null || amount === undefined || amount === '') return null;
  const num = Number(amount);
  if (Number.isNaN(num)) return null;
  return `${num.toLocaleString('vi-VN')} đ`;
};

const formatAgeText = (record, appointment) => {
  const age = record?.patientAge ?? appointment?.patientAge;
  const months = record?.patientAgeMonths ?? appointment?.patientAgeMonths;
  if (age === 0 && months != null) return `${months} tháng tuổi`;
  if (age != null) return `${age} tuổi`;
  return 'Không ghi nhận';
};

const escapeHtml = (value) =>
  String(value ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');

export default function MedicalDocumentPrintModal({ record, appointment = null, onClose }) {
  const [docType, setDocType] = useState('prescription'); // 'prescription' | 'receipt'
  const [paperSize, setPaperSize] = useState('A5'); // 'A5' | 'A4'

  if (!record) return null;

  const patientName = record.patientName || appointment?.patientName || 'Bệnh nhân';
  const doctorName = record.doctorName
    ? `BS. ${record.doctorName}`
    : appointment?.doctorUsername
    ? `BS. ${appointment.doctorUsername}`
    : 'Bác sĩ điều trị';
  const examDate = record.examDate || appointment?.date || record.created_at;
  const ageText = formatAgeText(record, appointment);
  const weightVal = record.patientWeightKg ?? appointment?.patientWeightKg;
  const allergiesText = record.patientAllergies || appointment?.patientAllergies || 'Không ghi nhận';

  const hasExamFee = record.examFee !== null && record.examFee !== undefined;
  const hasMedFee = record.medicineFee !== null && record.medicineFee !== undefined;
  const hasAnyFee = hasExamFee || hasMedFee;
  const totalFee =
    (hasExamFee ? Number(record.examFee) : 0) + (hasMedFee ? Number(record.medicineFee) : 0);

  const handlePrint = () => {
    const printWindow = window.open('', '_blank', 'width=850,height=900');
    if (!printWindow) {
      window.print();
      return;
    }

    const pageMargin = paperSize === 'A5' ? '10mm' : '15mm';
    const title = docType === 'prescription' ? 'ĐƠN THUỐC' : 'PHIẾU THU DỊCH VỤ Y TẾ';
    const bodyHtml =
      docType === 'prescription'
        ? `
          <div class="meta-grid">
            <div><strong>Họ tên:</strong> ${escapeHtml(patientName)}</div>
            <div><strong>Tuổi:</strong> ${escapeHtml(ageText)}</div>
            <div><strong>Cân nặng:</strong> ${weightVal != null ? `${escapeHtml(weightVal)} kg` : 'Chưa ghi nhận'}</div>
            <div><strong>Ngày khám:</strong> ${escapeHtml(formatDateVN(examDate))}</div>
            <div style="grid-column: 1 / -1;"><strong>Tiền sử dị ứng:</strong> ${escapeHtml(allergiesText)}</div>
            <div style="grid-column: 1 / -1;"><strong>Chẩn đoán:</strong> ${escapeHtml(record.diagnosis || '--')}</div>
          </div>
          <div class="section-box">
            <div class="section-title">Chỉ định thuốc &amp; cách dùng</div>
            <div class="pre-text">${escapeHtml(record.prescription || '--')}</div>
          </div>
          ${
            record.note
              ? `<div class="section-box"><div class="section-title">Lời dặn của bác sĩ</div><div class="pre-text">${escapeHtml(record.note)}</div></div>`
              : ''
          }
          ${
            record.followUpDate
              ? `<p><strong>Hẹn tái khám:</strong> ${escapeHtml(formatDateVN(record.followUpDate))}</p>`
              : ''
          }
          ${
            record.allergyWarningNote
              ? `<p class="warn-note">${escapeHtml(record.allergyWarningNote)}</p>`
              : ''
          }
        `
        : `
          <div class="meta-grid">
            <div><strong>Mã phiếu khám:</strong> #MED-${escapeHtml(record.medical_id || '--')}</div>
            <div><strong>Mã lịch hẹn:</strong> #${escapeHtml(record.appointmentId || appointment?.appoinments_id || '--')}</div>
            <div><strong>Họ tên bệnh nhân:</strong> ${escapeHtml(patientName)}</div>
            <div><strong>Ngày khám:</strong> ${escapeHtml(formatDateVN(examDate))}</div>
            <div style="grid-column: 1 / -1;"><strong>Bác sĩ phụ trách:</strong> ${escapeHtml(doctorName)}</div>
          </div>
          <table>
            <thead>
              <tr>
                <th>Khoản mục</th>
                <th style="text-align:right;">Số tiền</th>
              </tr>
            </thead>
            <tbody>
              <tr>
                <td>Phí khám bệnh</td>
                <td style="text-align:right;">${hasExamFee ? escapeHtml(formatVND(record.examFee)) : 'Chưa nhập'}</td>
              </tr>
              <tr>
                <td>Tiền thuốc</td>
                <td style="text-align:right;">${hasMedFee ? escapeHtml(formatVND(record.medicineFee)) : 'Chưa nhập'}</td>
              </tr>
              <tr class="total-row">
                <td><strong>Tổng cộng</strong></td>
                <td style="text-align:right;"><strong>${hasAnyFee ? escapeHtml(formatVND(totalFee)) : 'Chưa cập nhật'}</strong></td>
              </tr>
            </tbody>
          </table>
        `;

    const html = `<!doctype html>
<html lang="vi">
<head>
  <meta charset="utf-8" />
  <title>${escapeHtml(title)} - ${escapeHtml(HOSPITAL_NAME)}</title>
  <style>
    @page { size: ${paperSize}; margin: ${pageMargin}; }
    body {
      font-family: 'Segoe UI', Arial, sans-serif;
      color: #0F172A;
      margin: 0;
      padding: 16px;
      font-size: ${paperSize === 'A5' ? '12.5px' : '14px'};
      line-height: 1.5;
    }
    .clinic-head { text-align: center; border-bottom: 2px solid #0284C7; padding-bottom: 10px; margin-bottom: 14px; }
    .clinic-name { font-size: 16px; font-weight: 800; color: #0369A1; letter-spacing: 0.02em; }
    .doc-title { font-size: 18px; font-weight: 800; margin-top: 6px; }
    .meta-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 6px 14px; margin-bottom: 14px; }
    .section-box { border: 1px solid #CBD5E1; border-radius: 6px; padding: 10px 12px; margin-bottom: 12px; }
    .section-title { font-weight: 700; margin-bottom: 4px; color: #0F172A; }
    .pre-text { white-space: pre-wrap; }
    .warn-note { padding: 8px 10px; border: 1px solid #FCA5A5; background: #FEF2F2; color: #991B1B; border-radius: 6px; font-size: 12px; }
    table { width: 100%; border-collapse: collapse; margin-top: 8px; }
    th, td { border: 1px solid #CBD5E1; padding: 8px 10px; text-align: left; }
    th { background: #F1F5F9; }
    .total-row td { background: #F0F9FF; font-size: 15px; }
    .sign-row { margin-top: 24px; display: flex; justify-content: flex-end; }
    .sign-box { text-align: center; min-width: 190px; }
    .sign-space { height: 52px; }
  </style>
</head>
<body>
  <div class="clinic-head">
    <div class="clinic-name">${escapeHtml(HOSPITAL_NAME.toUpperCase())}</div>
    <div class="doc-title">${escapeHtml(title)}</div>
  </div>
  ${bodyHtml}
  <div class="sign-row">
    <div class="sign-box">
      <div>Ngày ${escapeHtml(formatDateVN(examDate))}</div>
      <div><strong>${escapeHtml(docType === 'prescription' ? doctorName : 'Thu ngân / Bác sĩ')}</strong></div>
      <div class="sign-space"></div>
      <div><em>(Ký và ghi rõ họ tên)</em></div>
    </div>
  </div>
</body>
</html>`;

    printWindow.document.open();
    printWindow.document.write(html);
    printWindow.document.close();
    printWindow.focus();
    setTimeout(() => {
      printWindow.print();
    }, 250);
  };

  return (
    <div className="modal-backdrop" role="dialog" aria-modal="true">
      <div className="modal-card" style={{ maxWidth: paperSize === 'A4' ? '760px' : '620px' }}>
        <div className="modal-header">
          <h3 className="modal-title">Xem &amp; In phiếu khám • #MED-{record.medical_id}</h3>
          <button type="button" className="modal-close" onClick={onClose} aria-label="Đóng">
            <X size={18} />
          </button>
        </div>

        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '10px', flexWrap: 'wrap', marginBottom: '14px' }}>
          <div className="segmented-tabs">
            <button
              type="button"
              className={`segmented-tab ${docType === 'prescription' ? 'active' : ''}`}
              onClick={() => setDocType('prescription')}
            >
              <FileText size={14} />
              <span>Đơn thuốc</span>
            </button>
            <button
              type="button"
              className={`segmented-tab ${docType === 'receipt' ? 'active' : ''}`}
              onClick={() => setDocType('receipt')}
            >
              <Receipt size={14} />
              <span>Phiếu thu</span>
            </button>
          </div>

          <div style={{ display: 'flex', gap: '6px', alignItems: 'center' }}>
            <button
              type="button"
              className={`btn btn-sm ${paperSize === 'A5' ? 'btn-primary' : 'btn-secondary'}`}
              onClick={() => setPaperSize('A5')}
            >
              Khổ A5
            </button>
            <button
              type="button"
              className={`btn btn-sm ${paperSize === 'A4' ? 'btn-primary' : 'btn-secondary'}`}
              onClick={() => setPaperSize('A4')}
            >
              Khổ A4
            </button>
          </div>
        </div>

        <div className={`doc-preview-sheet ${paperSize === 'A4' ? 'size-a4' : 'size-a5'}`}>
          <div className="doc-preview-header">
            <div className="doc-preview-clinic">{HOSPITAL_NAME.toUpperCase()}</div>
            <div className="doc-preview-title">
              {docType === 'prescription' ? 'ĐƠN THUỐC' : 'PHIẾU THU DỊCH VỤ Y TẾ'}
            </div>
            <div className="td-muted">Khổ giấy in: {paperSize}</div>
          </div>

          {docType === 'prescription' ? (
            <div className="doc-preview-body">
              <div className="doc-meta-grid">
                <div><strong>Bệnh nhân:</strong> {patientName}</div>
                <div><strong>Tuổi:</strong> {ageText}</div>
                <div><strong>Cân nặng:</strong> {weightVal != null ? `${weightVal} kg` : 'Chưa ghi nhận'}</div>
                <div><strong>Ngày khám:</strong> {formatDateVN(examDate)}</div>
                <div style={{ gridColumn: '1 / -1' }}>
                  <strong>Dị ứng:</strong> {allergiesText}
                </div>
                <div style={{ gridColumn: '1 / -1' }}>
                  <strong>Chẩn đoán:</strong> {record.diagnosis || '--'}
                </div>
              </div>

              <div className="doc-section-box">
                <div className="doc-section-label">Chỉ định thuốc &amp; cách dùng</div>
                <div style={{ whiteSpace: 'pre-wrap' }}>{record.prescription || '--'}</div>
              </div>

              {record.note && (
                <div className="doc-section-box">
                  <div className="doc-section-label">Lời dặn</div>
                  <div style={{ whiteSpace: 'pre-wrap' }}>{record.note}</div>
                </div>
              )}

              {record.followUpDate && (
                <div>
                  <strong>Ngày tái khám:</strong> {formatDateVN(record.followUpDate)}
                </div>
              )}

              {record.allergyWarningNote && (
                <div className="inline-alert inline-alert-danger">
                  <span>{record.allergyWarningNote}</span>
                </div>
              )}

              <div className="doc-sign-footer">
                <div>
                  <div>{doctorName}</div>
                  <div className="td-muted">Ngày {formatDateVN(examDate)}</div>
                </div>
              </div>
            </div>
          ) : (
            <div className="doc-preview-body">
              <div className="doc-meta-grid">
                <div><strong>Mã phiếu khám:</strong> #MED-{record.medical_id}</div>
                <div><strong>Mã lịch hẹn:</strong> #{record.appointmentId || appointment?.appoinments_id || '--'}</div>
                <div><strong>Bệnh nhân:</strong> {patientName}</div>
                <div><strong>Ngày khám:</strong> {formatDateVN(examDate)}</div>
                <div style={{ gridColumn: '1 / -1' }}><strong>Bác sĩ:</strong> {doctorName}</div>
              </div>

              <table className="clean-table">
                <thead>
                  <tr>
                    <th>Khoản mục</th>
                    <th style={{ textAlign: 'right' }}>Số tiền</th>
                  </tr>
                </thead>
                <tbody>
                  <tr>
                    <td>Phí khám bệnh</td>
                    <td style={{ textAlign: 'right' }}>
                      {hasExamFee ? formatVND(record.examFee) : <span className="td-muted">Chưa nhập</span>}
                    </td>
                  </tr>
                  <tr>
                    <td>Tiền thuốc</td>
                    <td style={{ textAlign: 'right' }}>
                      {hasMedFee ? formatVND(record.medicineFee) : <span className="td-muted">Chưa nhập</span>}
                    </td>
                  </tr>
                  <tr>
                    <td><strong>Tổng cộng</strong></td>
                    <td style={{ textAlign: 'right' }}>
                      <strong>{hasAnyFee ? formatVND(totalFee) : 'Chưa cập nhật'}</strong>
                    </td>
                  </tr>
                </tbody>
              </table>

              <div className="doc-sign-footer">
                <div>
                  <div>Thu ngân / Bác sĩ</div>
                  <div className="td-muted">Ngày {formatDateVN(examDate)}</div>
                </div>
              </div>
            </div>
          )}
        </div>

        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '8px', marginTop: '16px' }}>
          <button type="button" className="btn btn-secondary" onClick={onClose}>
            Đóng
          </button>
          <button type="button" className="btn btn-primary" onClick={handlePrint}>
            <Printer size={15} />
            <span>In phiếu ({paperSize})</span>
          </button>
        </div>
      </div>
    </div>
  );
}