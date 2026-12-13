import React, { useState, useEffect, useMemo } from 'react';
import { Baby, CalendarPlus, Edit3, Plus, Printer, RefreshCw, Trash2, X } from 'lucide-react';
import MedicalDocumentPrintModal from './MedicalDocumentPrintModal';
import { childApi, medicalRecordsApi, userApi } from '../services/api';

const getTodayVN = () => {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Ho_Chi_Minh',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).formatToParts(new Date());
  const map = Object.fromEntries(parts.map((p) => [p.type, p.value]));
  return `${map.year}-${map.month}-${map.day}`;
};

const formatDateVN = (isoDate) => {
  if (!isoDate) return '--';
  const parts = String(isoDate).split('-');
  if (parts.length !== 3) return isoDate;
  return `${parts[2]}/${parts[1]}/${parts[0]}`;
};

const formatTimeShort = (timeStr) => {
  if (!timeStr) return '--:--';
  return String(timeStr).slice(0, 5);
};

const computeAgeFromDob = (dobStr) => {
  if (!dobStr) return null;
  const parts = dobStr.split('-').map(Number);
  if (parts.length !== 3 || parts.some(Number.isNaN)) return null;
  const [birthY, birthM, birthD] = parts;
  const todayParts = getTodayVN().split('-').map(Number);
  const [curY, curM, curD] = todayParts;

  if (
    birthY > curY ||
    (birthY === curY && birthM > curM) ||
    (birthY === curY && birthM === curM && birthD > curD)
  ) {
    return null;
  }

  let years = curY - birthY;
  let months = curM - birthM;
  if (curD < birthD) {
    months -= 1;
  }
  if (months < 0) {
    years -= 1;
    months += 12;
  }
  if (years <= 0) {
    return `${Math.max(0, months)} tháng tuổi`;
  }
  return `${years} tuổi`;
};

const formatAppointmentAge = (app) => {
  if (app?.patientAge === 0 && app?.patientAgeMonths != null) {
    return `${app.patientAgeMonths} tháng tuổi`;
  }
  if (app?.patientAge != null) {
    return `${app.patientAge} tuổi`;
  }
  return null;
};

export default function ParentChildrenSection({ currentUser, showToast, onBookForChild }) {
  const [children, setChildren] = useState([]);
  const [loadingChildren, setLoadingChildren] = useState(false);

  const [appointments, setAppointments] = useState([]);
  const [medicalRecords, setMedicalRecords] = useState([]);
  const [loadingAppointments, setLoadingAppointments] = useState(false);
  const [printContext, setPrintContext] = useState(null);

  const [modalOpen, setModalOpen] = useState(false);
  const [editingChild, setEditingChild] = useState(null);
  const [saving, setSaving] = useState(false);
  const [form, setForm] = useState({
    fullName: '',
    dateOfBirth: '',
    gender: 'Nam',
    weightKg: '',
    allergies: '',
    vaccinationNote: '',
    notes: '',
  });

  const liveAgePreview = useMemo(
    () => computeAgeFromDob(form.dateOfBirth),
    [form.dateOfBirth]
  );

  useEffect(() => {
    loadAll();
  }, [currentUser]);

  const loadAll = async () => {
    await Promise.all([loadChildren(), loadAppointments()]);
  };

  const loadChildren = async () => {
    setLoadingChildren(true);
    try {
      const res = await childApi.list();
      setChildren(Array.isArray(res.data) ? res.data : []);
    } catch (err) {
      showToast?.(err.message || 'Không tải được danh sách hồ sơ bé.', 'error');
    } finally {
      setLoadingChildren(false);
    }
  };

  const loadAppointments = async () => {
    setLoadingAppointments(true);
    try {
      const [appsRes, recsRes] = await Promise.all([
        userApi.getAppointments(currentUser),
        medicalRecordsApi.read().catch(() => ({ data: [] })),
      ]);
      const list = Array.isArray(appsRes.data) ? appsRes.data : [];
      list.sort((a, b) => (b.appoinments_id || 0) - (a.appoinments_id || 0));
      setAppointments(list);
      setMedicalRecords(Array.isArray(recsRes.data) ? recsRes.data : []);
    } catch {
      setAppointments([]);
      setMedicalRecords([]);
    } finally {
      setLoadingAppointments(false);
    }
  };

  const findRecordForAppointment = (appId) => {
    if (!appId || !medicalRecords.length) return null;
    return medicalRecords.find(
      (rec) =>
        (rec.appointmentId != null && Number(rec.appointmentId) === Number(appId)) ||
        (rec.appoinmentId != null && Number(rec.appoinmentId) === Number(appId))
    ) || null;
  };

  const openAddModal = () => {
    setEditingChild(null);
    setForm({
      fullName: '',
      dateOfBirth: '',
      gender: 'Nam',
      weightKg: '',
      allergies: '',
      vaccinationNote: '',
      notes: '',
    });
    setModalOpen(true);
  };

  const openEditModal = (child) => {
    setEditingChild(child);
    setForm({
      fullName: child.fullName || '',
      dateOfBirth: child.dateOfBirth || '',
      gender: child.gender || 'Nam',
      weightKg: child.weightKg != null ? String(child.weightKg) : '',
      allergies: child.allergies || '',
      vaccinationNote: child.vaccinationNote || '',
      notes: child.notes || '',
    });
    setModalOpen(true);
  };

  const handleSaveChild = async (e) => {
    e.preventDefault();
    if (!form.fullName.trim() || !form.dateOfBirth) {
      showToast?.('Vui lòng nhập họ tên và ngày sinh của bé.', 'error');
      return;
    }
    setSaving(true);
    try {
      const payload = {
        fullName: form.fullName.trim(),
        dateOfBirth: form.dateOfBirth,
        gender: form.gender,
        weightKg: form.weightKg !== '' ? Number(form.weightKg) : null,
        allergies: form.allergies.trim(),
        vaccinationNote: form.vaccinationNote.trim(),
        notes: form.notes.trim(),
      };
      if (editingChild) {
        await childApi.update(editingChild.id, payload);
        showToast?.('Cập nhật hồ sơ bé thành công.');
      } else {
        await childApi.create(payload);
        showToast?.('Thêm hồ sơ bé thành công.');
      }
      setModalOpen(false);
      await loadChildren();
    } catch (err) {
      showToast?.(err.message || 'Không thể lưu hồ sơ bé.', 'error');
    } finally {
      setSaving(false);
    }
  };

  const handleDeleteChild = async (child) => {
    if (!window.confirm(`Xác nhận xóa hồ sơ bé "${child.fullName}"? Lịch hẹn cũ vẫn được giữ nguyên.`)) {
      return;
    }
    try {
      await childApi.delete(child.id);
      showToast?.('Đã xóa hồ sơ bé.');
      await loadChildren();
    } catch (err) {
      showToast?.(err.message || 'Không thể xóa hồ sơ bé.', 'error');
    }
  };

  const getStatusBadge = (status) => {
    if (status === 'COMPLETED') return <span className="badge badge-completed">Đã khám</span>;
    if (status === 'CANCELLED' || (status && status.startsWith('REJECT'))) {
      return <span className="badge badge-cancelled">Đã hủy</span>;
    }
    if (status === 'PENDING' || status === 'REASSIGNED_PENDING') {
      return <span className="badge badge-empty">Chờ xác nhận</span>;
    }
    return <span className="badge badge-confirmed">Đã xác nhận</span>;
  };

  return (
    <div className="page-stack">
      <div className="page-header">
        <div>
          <h1 className="page-title">Hồ sơ bé &amp; Lịch sử khám</h1>
          <p className="page-subtitle">
            Xin chào phụ huynh <strong>{currentUser}</strong> — Quản lý hồ sơ bé (tuổi tự tính theo ngày sinh) và đặt lịch nhanh
          </p>
        </div>
        <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap' }}>
          <button
            type="button"
            className="btn btn-secondary btn-sm"
            onClick={loadAll}
            disabled={loadingChildren || loadingAppointments}
          >
            <RefreshCw size={14} />
            <span>Làm mới</span>
          </button>
          <button type="button" className="btn btn-primary btn-sm" onClick={openAddModal}>
            <Plus size={14} />
            <span>Thêm hồ sơ bé</span>
          </button>
        </div>
      </div>

      {/* ==================== DANH SÁCH HỒ SƠ BÉ ==================== */}
      <div className="card">
        <div className="card-header">
          <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
            <Baby size={18} color="#0284C7" />
            <h2 className="card-title">Danh sách hồ sơ bé ({children.length})</h2>
          </div>
        </div>

        {loadingChildren ? (
          <div className="empty-box">Đang tải hồ sơ bé...</div>
        ) : children.length === 0 ? (
          <div className="empty-box">
            Bạn chưa có hồ sơ bé nào. Bấm <strong>Thêm hồ sơ bé</strong> để tạo hồ sơ và tự tính tuổi khi đặt lịch.
          </div>
        ) : (
          <div className="children-grid">
            {children.map((child) => (
              <div key={child.id} className="child-card">
                <div className="child-card-head">
                  <div>
                    <div className="child-card-name">{child.fullName}</div>
                    <div className="child-card-meta">
                      Sinh: {formatDateVN(child.dateOfBirth)} ·{' '}
                      <strong>{child.ageDisplay || '--'}</strong>
                      {child.gender ? ` · ${child.gender}` : ''}
                    </div>
                  </div>
                  <div style={{ display: 'flex', gap: '6px' }}>
                    <button
                      type="button"
                      className="btn btn-secondary btn-sm"
                      onClick={() => openEditModal(child)}
                      title="Sửa hồ sơ bé"
                    >
                      <Edit3 size={13} />
                    </button>
                    <button
                      type="button"
                      className="btn btn-danger btn-sm"
                      onClick={() => handleDeleteChild(child)}
                      title="Xóa hồ sơ bé"
                    >
                      <Trash2 size={13} />
                    </button>
                  </div>
                </div>

                <div className="child-card-details">
                  <div>
                    <span className="td-muted">Cân nặng:</span>{' '}
                    <strong>{child.weightKg != null ? `${child.weightKg} kg` : 'Chưa cập nhật'}</strong>
                  </div>
                  <div>
                    <span className="td-muted">Dị ứng:</span>{' '}
                    <span>{child.allergies || 'Không ghi nhận'}</span>
                  </div>
                  {child.vaccinationNote && (
                    <div>
                      <span className="td-muted">Tiêm chủng:</span>{' '}
                      <span>{child.vaccinationNote}</span>
                    </div>
                  )}
                  {child.notes && (
                    <div>
                      <span className="td-muted">Ghi chú:</span> <span>{child.notes}</span>
                    </div>
                  )}
                </div>

                <div style={{ marginTop: '12px', display: 'flex', justifyContent: 'flex-end' }}>
                  <button
                    type="button"
                    className="btn btn-primary btn-sm"
                    onClick={() => onBookForChild?.(child)}
                  >
                    <CalendarPlus size={14} />
                    <span>Đặt lịch cho bé</span>
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>

      {/* ==================== LỊCH HẸN CỦA PHỤ HUYNH ==================== */}
      <div className="card">
        <div className="card-header">
          <h2 className="card-title">Lịch hẹn của tài khoản ({appointments.length})</h2>
        </div>
        {loadingAppointments ? (
          <div className="empty-box">Đang tải lịch hẹn...</div>
        ) : appointments.length === 0 ? (
          <div className="empty-box">Chưa có lịch hẹn nào được đặt dưới tài khoản này.</div>
        ) : (
          <div className="table-wrap">
            <table className="clean-table">
              <thead>
                <tr>
                  <th>Mã</th>
                  <th>Bệnh nhân</th>
                  <th>Bác sĩ</th>
                  <th>Ngày &amp; Giờ</th>
                  <th>Triệu chứng</th>
                  <th>Trạng thái</th>
                  <th style={{ textAlign: 'right' }}>Phiếu khám</th>
                </tr>
              </thead>
              <tbody>
                {appointments.map((app) => {
                  const ageLabel = formatAppointmentAge(app);
                  const linkedRecord = findRecordForAppointment(app.appoinments_id);
                  return (
                    <tr key={app.appoinments_id}>
                      <td data-label="Mã"><strong>#{app.appoinments_id}</strong></td>
                      <td data-label="Bệnh nhân">
                        <div>
                          {app.patientName || '--'}
                          {ageLabel && <span className="td-muted"> ({ageLabel})</span>}
                        </div>
                        <div className="td-muted">{app.phone || '--'}</div>
                      </td>
                      <td data-label="Bác sĩ">{app.doctorUsername ? `BS. ${app.doctorUsername}` : '--'}</td>
                      <td data-label="Ngày & Giờ">
                        <div>{formatDateVN(app.date)}</div>
                        <div className="td-muted">{formatTimeShort(app.startTime)}</div>
                      </td>
                      <td data-label="Triệu chứng" className="symptom-cell">{app.reason || '--'}</td>
                      <td data-label="Trạng thái">{getStatusBadge(app.status)}</td>
                      <td className="actions-cell">
                        {linkedRecord ? (
                          <button
                            type="button"
                            className="btn btn-outline-primary btn-sm"
                            onClick={() =>
                              setPrintContext({ record: linkedRecord, appointment: app })
                            }
                          >
                            <Printer size={13} />
                            <span>Xem / In Đơn &amp; Phiếu thu</span>
                          </button>
                        ) : (
                          <span className="td-muted">Chưa có</span>
                        )}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {/* ==================== MODAL THÊM / SỬA HỒ SƠ BÉ ==================== */}
      {modalOpen && (
        <div className="modal-backdrop" role="dialog" aria-modal="true">
          <div className="modal-card">
            <div className="modal-header">
              <h3 className="modal-title">
                {editingChild ? `Cập nhật hồ sơ: ${editingChild.fullName}` : 'Thêm hồ sơ bé mới'}
              </h3>
              <button
                type="button"
                className="modal-close"
                onClick={() => setModalOpen(false)}
                aria-label="Đóng"
              >
                <X size={18} />
              </button>
            </div>

            <form onSubmit={handleSaveChild} className="page-stack" style={{ gap: '12px' }}>
              <div className="form-field">
                <label className="form-label" htmlFor="childName">Họ và tên bé *</label>
                <input
                  id="childName"
                  type="text"
                  className="form-control"
                  value={form.fullName}
                  onChange={(e) => setForm({ ...form, fullName: e.target.value })}
                  placeholder="Nguyễn Gia Bảo"
                  required
                />
              </div>

              <div className="form-grid-2">
                <div className="form-field">
                  <label className="form-label" htmlFor="childDob">Ngày sinh *</label>
                  <input
                    id="childDob"
                    type="date"
                    className="form-control"
                    max={getTodayVN()}
                    value={form.dateOfBirth}
                    onChange={(e) => setForm({ ...form, dateOfBirth: e.target.value })}
                    required
                  />
                  {liveAgePreview && (
                    <div className="td-muted">
                      Tuổi tự tính: <strong>{liveAgePreview}</strong>
                    </div>
                  )}
                </div>

                <div className="form-field">
                  <label className="form-label" htmlFor="childGender">Giới tính</label>
                  <select
                    id="childGender"
                    className="form-control"
                    value={form.gender}
                    onChange={(e) => setForm({ ...form, gender: e.target.value })}
                  >
                    <option value="Nam">Nam</option>
                    <option value="Nữ">Nữ</option>
                  </select>
                </div>
              </div>

              <div className="form-grid-2">
                <div className="form-field">
                  <label className="form-label" htmlFor="childWeight">Cân nặng (kg)</label>
                  <input
                    id="childWeight"
                    type="number"
                    step="0.1"
                    min="0.5"
                    max="150"
                    className="form-control"
                    value={form.weightKg}
                    onChange={(e) => setForm({ ...form, weightKg: e.target.value })}
                    placeholder="Ví dụ: 14.5"
                  />
                </div>

                <div className="form-field">
                  <label className="form-label" htmlFor="childAllergies">Tiền sử dị ứng</label>
                  <input
                    id="childAllergies"
                    type="text"
                    className="form-control"
                    value={form.allergies}
                    onChange={(e) => setForm({ ...form, allergies: e.target.value })}
                    placeholder="Ví dụ: Không / Dị ứng hải sản"
                  />
                </div>
              </div>

              <div className="form-field">
                <label className="form-label" htmlFor="childVaccine">Ghi chú tiêm chủng</label>
                <input
                  id="childVaccine"
                  type="text"
                  className="form-control"
                  value={form.vaccinationNote}
                  onChange={(e) => setForm({ ...form, vaccinationNote: e.target.value })}
                  placeholder="Ví dụ: Đã tiêm đủ mũi 6 trong 1"
                />
              </div>

              <div className="form-field">
                <label className="form-label" htmlFor="childNotes">Ghi chú thêm</label>
                <textarea
                  id="childNotes"
                  className="form-control"
                  value={form.notes}
                  onChange={(e) => setForm({ ...form, notes: e.target.value })}
                />
              </div>

              <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '8px', marginTop: '6px' }}>
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={() => setModalOpen(false)}
                >
                  Hủy
                </button>
                <button type="submit" className="btn btn-primary" disabled={saving}>
                  {saving ? 'Đang lưu...' : 'Lưu hồ sơ'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {printContext && (
        <MedicalDocumentPrintModal
          record={printContext.record}
          appointment={printContext.appointment}
          onClose={() => setPrintContext(null)}
        />
      )}
    </div>
  );
}