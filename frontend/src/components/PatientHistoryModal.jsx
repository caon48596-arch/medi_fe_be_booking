import React, { useEffect, useMemo, useState } from 'react';
import { Calendar, CopyCheck, FileText, Filter, RefreshCw, X } from 'lucide-react';
import { medicalRecordsApi } from '../services/api';

const formatDateVN = (isoDate) => {
  if (!isoDate) return '--';
  const parts = String(isoDate).split('-');
  if (parts.length !== 3) return isoDate;
  return `${parts[2]}/${parts[1]}/${parts[0]}`;
};

export const parsePrescriptionItems = (itemsJson) => {
  if (!itemsJson) return [];
  try {
    const parsed = typeof itemsJson === 'string' ? JSON.parse(itemsJson) : itemsJson;
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
};

export default function PatientHistoryModal({
  appointment,
  onClose,
  onLoadPrescription,
  showToast,
}) {
  const [fromDate, setFromDate] = useState('');
  const [toDate, setToDate] = useState('');
  const [departmentFilter, setDepartmentFilter] = useState('');
  const [records, setRecords] = useState([]);
  const [loading, setLoading] = useState(false);
  const [selectedId, setSelectedId] = useState(null);
  const [includeDiagnosisAndNote, setIncludeDiagnosisAndNote] = useState(false);

  const loadHistory = async () => {
    if (!appointment?.appoinments_id) return;
    setLoading(true);
    try {
      const params = { appointmentId: appointment.appoinments_id };
      if (fromDate) params.from = fromDate;
      if (toDate) params.to = toDate;
      if (departmentFilter) params.department = departmentFilter;
      const res = await medicalRecordsApi.getPatientHistory(params);
      const list = Array.isArray(res.data) ? res.data : [];
      setRecords(list);
      if (list.length > 0) {
        setSelectedId((prev) =>
          prev && list.some((r) => r.medical_id === prev) ? prev : list[0].medical_id
        );
      } else {
        setSelectedId(null);
      }
    } catch (err) {
      showToast?.(err.message || 'Không tải được lịch sử khám bệnh nhân.', 'error');
      setRecords([]);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadHistory();
  }, [appointment?.appoinments_id, fromDate, toDate, departmentFilter]);

  const selectedRecord = useMemo(
    () => records.find((r) => r.medical_id === selectedId) || records[0] || null,
    [records, selectedId]
  );

  const selectedItems = useMemo(
    () => parsePrescriptionItems(selectedRecord?.prescriptionItemsJson),
    [selectedRecord]
  );

  const handleApplyOldPrescription = () => {
    if (!selectedRecord) return;
    onLoadPrescription?.(selectedRecord, { includeDiagnosisAndNote });
    onClose?.();
  };

  return (
    <div className="modal-backdrop" role="dialog" aria-modal="true">
      <div className="modal-card his-history-modal">
        <div className="modal-header">
          <div>
            <h3 className="modal-title" style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
              <FileText size={18} color="#0284C7" />
              <span>Lịch sử khám từng lần &amp; Dùng toa cũ</span>
            </h3>
            <div className="td-muted" style={{ marginTop: '2px' }}>
              Bệnh nhân: <strong>{appointment?.patientName || 'Bệnh nhân'}</strong>
              {appointment?.patient_id ? ` • Mã BN: #${appointment.patient_id}` : ''}
              {appointment?.phone ? ` • SĐT: ${appointment.phone}` : ''}
            </div>
          </div>
          <button type="button" className="modal-close" onClick={onClose} aria-label="Đóng">
            <X size={18} />
          </button>
        </div>

        {/* Bộ lọc ngày & khoa */}
        <div className="his-history-filters">
          <div className="his-filter-group">
            <Filter size={14} color="#64748B" />
            <label htmlFor="histFromDate" className="td-muted">Từ ngày</label>
            <input
              id="histFromDate"
              type="date"
              className="form-control his-compact-input"
              value={fromDate}
              onChange={(e) => setFromDate(e.target.value)}
            />
            <label htmlFor="histToDate" className="td-muted">Đến ngày</label>
            <input
              id="histToDate"
              type="date"
              className="form-control his-compact-input"
              value={toDate}
              onChange={(e) => setToDate(e.target.value)}
            />
          </div>

          <div className="his-filter-group">
            <select
              className="form-control his-compact-input"
              value={departmentFilter}
              onChange={(e) => setDepartmentFilter(e.target.value)}
              aria-label="Lọc theo khoa"
            >
              <option value="">Tất cả khoa</option>
              <option value="Nội tổng quát">Nội tổng quát</option>
              <option value="Nhi">Nhi</option>
            </select>
            {(fromDate || toDate || departmentFilter) && (
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                onClick={() => {
                  setFromDate('');
                  setToDate('');
                  setDepartmentFilter('');
                }}
              >
                Xóa lọc
              </button>
            )}
            <button
              type="button"
              className="btn btn-secondary btn-sm"
              onClick={loadHistory}
              disabled={loading}
            >
              <RefreshCw size={13} />
              <span>Làm mới</span>
            </button>
          </div>
        </div>

        {/* Chia 2 cột: Trái danh sách ngày khám / Phải chi tiết lần khám */}
        <div className="his-history-body">
          <div className="his-history-list">
            <div className="his-history-col-title">
              Danh sách ngày khám ({records.length})
            </div>
            {loading ? (
              <div className="empty-box">Đang tải lịch sử khám...</div>
            ) : records.length === 0 ? (
              <div className="empty-box">Chưa có lịch sử phiếu khám nào phù hợp bộ lọc.</div>
            ) : (
              <div className="his-visit-items">
                {records.map((rec) => {
                  const active = selectedRecord?.medical_id === rec.medical_id;
                  return (
                    <button
                      key={rec.medical_id}
                      type="button"
                      className={`his-visit-item ${active ? 'active' : ''}`}
                      onClick={() => setSelectedId(rec.medical_id)}
                    >
                      <div className="his-visit-top">
                        <span className="his-visit-date">
                          <Calendar size={13} />
                          <span>{formatDateVN(rec.examDate || rec.created_at)}</span>
                        </span>
                        <span className="badge badge-neutral">
                          {rec.effectiveDepartment || rec.departmentName || 'Khám bệnh'}
                        </span>
                      </div>
                      <div className="his-visit-doc">
                        {rec.doctorName ? `BS. ${rec.doctorName}` : 'Bác sĩ điều trị'}
                        {rec.recordStatus === 'DRAFT' && (
                          <span className="badge badge-empty" style={{ marginLeft: '6px' }}>
                            Nháp
                          </span>
                        )}
                      </div>
                      <div className="his-visit-diag">
                        {rec.diagnosis || rec.reason || 'Chưa ghi chẩn đoán'}
                      </div>
                    </button>
                  );
                })}
              </div>
            )}
          </div>

          <div className="his-history-detail">
            {!selectedRecord ? (
              <div className="empty-box">Chọn một lần khám ở cột bên trái để xem chi tiết.</div>
            ) : (
              <div className="his-detail-stack">
                <div className="his-detail-card">
                  <div className="his-detail-head">
                    <div>
                      <strong>Phiếu #MED-{selectedRecord.medical_id}</strong> •{' '}
                      Ngày khám: <strong>{formatDateVN(selectedRecord.examDate || selectedRecord.created_at)}</strong>
                    </div>
                    <div className="td-muted">
                      {selectedRecord.doctorName ? `BS. ${selectedRecord.doctorName}` : ''} •{' '}
                      {selectedRecord.effectiveDepartment || selectedRecord.departmentName || '--'}
                    </div>
                  </div>

                  {(selectedRecord.vitalBpSystolic != null ||
                    selectedRecord.vitalHeartRate != null ||
                    selectedRecord.vitalTemperature != null ||
                    selectedRecord.vitalBloodSugar != null ||
                    selectedRecord.patientWeightKg != null ||
                    selectedRecord.vitalHeightCm != null) && (
                    <div className="his-vitals-pills">
                      {selectedRecord.vitalBpSystolic != null && selectedRecord.vitalBpDiastolic != null && (
                        <span className="his-vital-pill">
                          HA: {selectedRecord.vitalBpSystolic}/{selectedRecord.vitalBpDiastolic} mmHg
                        </span>
                      )}
                      {selectedRecord.vitalHeartRate != null && (
                        <span className="his-vital-pill">Mạch: {selectedRecord.vitalHeartRate} l/p</span>
                      )}
                      {selectedRecord.vitalTemperature != null && (
                        <span className="his-vital-pill">Nhiệt: {selectedRecord.vitalTemperature} °C</span>
                      )}
                      {selectedRecord.vitalBloodSugar != null && (
                        <span className="his-vital-pill">
                          ĐH: {selectedRecord.vitalBloodSugar} {selectedRecord.vitalBloodSugarUnit || 'mg/dL'}
                        </span>
                      )}
                      {selectedRecord.patientWeightKg != null && (
                        <span className="his-vital-pill">Cân nặng: {selectedRecord.patientWeightKg} kg</span>
                      )}
                      {selectedRecord.vitalHeightCm != null && (
                        <span className="his-vital-pill">Cao: {selectedRecord.vitalHeightCm} cm</span>
                      )}
                    </div>
                  )}

                  <div className="his-detail-grid">
                    <div>
                      <span className="td-muted">Triệu chứng:</span>{' '}
                      <span>{selectedRecord.reason || '--'}</span>
                    </div>
                    <div>
                      <span className="td-muted">Chẩn đoán chính:</span>{' '}
                      <strong>
                        {selectedRecord.diagnosis || '--'}
                        {selectedRecord.icdCode ? ` (${selectedRecord.icdCode})` : ''}
                      </strong>
                    </div>
                    {selectedRecord.secondaryDiagnosis && (
                      <div>
                        <span className="td-muted">Bệnh phụ:</span>{' '}
                        <span>{selectedRecord.secondaryDiagnosis}</span>
                      </div>
                    )}
                    {selectedRecord.paraclinicalOrders && (
                      <div>
                        <span className="td-muted">Chỉ định CLS:</span>{' '}
                        <span>{selectedRecord.paraclinicalOrders}</span>
                      </div>
                    )}
                  </div>
                </div>

                <div className="his-detail-card">
                  <div className="his-detail-section-title">
                    Toa thuốc đã kê
                    {selectedRecord.prescriptionSource && (
                      <span className="badge badge-neutral" style={{ marginLeft: '8px' }}>
                        {selectedRecord.prescriptionSource}
                      </span>
                    )}
                  </div>
                  {selectedItems.length > 0 ? (
                    <div className="table-wrap">
                      <table className="clean-table">
                        <thead>
                          <tr>
                            <th>Tên thuốc</th>
                            <th>ĐVT</th>
                            <th>S / Tr / Ch / T</th>
                            <th>Ngày</th>
                            <th>Tổng SL</th>
                            <th>Cách dùng</th>
                          </tr>
                        </thead>
                        <tbody>
                          {selectedItems.map((it, idx) => (
                            <tr key={idx}>
                              <td data-label="Thuốc"><strong>{it.drugName}</strong></td>
                              <td data-label="ĐVT">{it.unit || 'Viên'}</td>
                              <td data-label="S/Tr/Ch/T">
                                {it.morning || 0} / {it.noon || 0} / {it.afternoon || 0} / {it.evening || 0}
                              </td>
                              <td data-label="Số ngày">{it.days || '--'}</td>
                              <td data-label="Tổng SL"><strong>{it.totalQty || '--'}</strong></td>
                              <td data-label="Cách dùng">{it.usage || '--'}</td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </div>
                  ) : (
                    <div style={{ whiteSpace: 'pre-wrap', fontSize: '13.5px' }}>
                      {selectedRecord.prescription || 'Không có đơn thuốc.'}
                    </div>
                  )}
                </div>

                {(selectedRecord.treatment || selectedRecord.note || selectedRecord.followUpDate) && (
                  <div className="his-detail-card">
                    {selectedRecord.treatment && (
                      <div style={{ marginBottom: '6px' }}>
                        <span className="td-muted">Điều trị:</span> {selectedRecord.treatment}
                      </div>
                    )}
                    {selectedRecord.note && (
                      <div style={{ marginBottom: '6px' }}>
                        <span className="td-muted">Lời dặn:</span> {selectedRecord.note}
                      </div>
                    )}
                    {selectedRecord.followUpDate && (
                      <div>
                        <span className="td-muted">Hẹn tái khám:</span>{' '}
                        <strong>{formatDateVN(selectedRecord.followUpDate)}</strong>
                        {selectedRecord.followUpNote ? ` (${selectedRecord.followUpNote})` : ''}
                      </div>
                    )}
                  </div>
                )}
              </div>
            )}
          </div>
        </div>

        <div className="his-history-footer">
          <label className="his-check-label">
            <input
              type="checkbox"
              checked={includeDiagnosisAndNote}
              onChange={(e) => setIncludeDiagnosisAndNote(e.target.checked)}
            />
            <span>Chép luôn chẩn đoán &amp; lời dặn</span>
          </label>
          <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap' }}>
            <button type="button" className="btn btn-secondary btn-sm" onClick={onClose}>
              Đóng
            </button>
            {selectedRecord && onLoadPrescription && (
              <button
                type="button"
                className="btn btn-primary btn-sm"
                onClick={handleApplyOldPrescription}
              >
                <CopyCheck size={15} />
                <span>Load toa cũ vào phiếu hiện tại</span>
              </button>
            )}
          </div>
        </div>
      </div>
    </div>
  );
}
