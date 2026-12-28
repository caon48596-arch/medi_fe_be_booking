import React, { useState, useEffect, useMemo } from 'react';
import { Activity, Baby, CalendarClock, CalendarPlus, Edit3, Plus, Printer, RefreshCw, Syringe, Trash2, X } from 'lucide-react';
import ChildVaccinationModal from './ChildVaccinationModal';
import MedicalDocumentPrintModal from './MedicalDocumentPrintModal';
import { childApi, healthMetricsApi, medicalRecordsApi, userApi } from '../services/api';
import {
  getTodayVN,
  formatDateVN,
  formatTimeShort,
  formatPatientAge as formatAgeValue,
  getStatusBadge as getStatusBadgeMeta,
} from '../utils/formatters';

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

const formatAppointmentAge = (app) =>
  formatAgeValue(app?.patientAge, app?.patientAgeMonths, null);

export default function ParentChildrenSection({ currentUser, showToast, onBookForChild }) {
  const [children, setChildren] = useState([]);
  const [loadingChildren, setLoadingChildren] = useState(false);

  const [appointments, setAppointments] = useState([]);
  const [medicalRecords, setMedicalRecords] = useState([]);
  const [loadingAppointments, setLoadingAppointments] = useState(false);
  const [printContext, setPrintContext] = useState(null);
  const [vaccinationChild, setVaccinationChild] = useState(null);

  // Part 3C: Chỉ số sức khỏe người lớn (Huyết áp & Đường huyết) + Lịch tái khám
  const [healthMetrics, setHealthMetrics] = useState([]);
  const [loadingMetrics, setLoadingMetrics] = useState(false);
  const [savingMetric, setSavingMetric] = useState(false);
  const [metricForm, setMetricForm] = useState({
    systolicBp: '',
    diastolicBp: '',
    bloodSugar: '',
    bloodSugarUnit: 'mg/dL',
    measurementContext: 'Buổi sáng lúc đói',
    measuredAt: '',
    note: '',
  });
  const [followUps, setFollowUps] = useState([]);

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
    let cancelled = false;
    loadAll(() => cancelled);
    return () => {
      cancelled = true;
    };
  }, [currentUser]);

  const loadAll = async (isCancelled = () => false) => {
    const checkCancelled = () => typeof isCancelled === 'function' && isCancelled();
    await Promise.all([
      loadChildren(checkCancelled),
      loadAppointments(checkCancelled),
      loadHealthMetrics(checkCancelled),
      loadFollowUps(checkCancelled),
    ]);
  };

  const loadHealthMetrics = async (isCancelled = () => false) => {
    setLoadingMetrics(true);
    try {
      const res = await healthMetricsApi.listMy();
      if (isCancelled()) return;
      setHealthMetrics(Array.isArray(res.data) ? res.data : []);
    } catch (err) {
      if (isCancelled()) return;
      setHealthMetrics([]);
      showToast?.(err.message || 'Không tải được chỉ số sức khỏe.', 'error');
    } finally {
      if (!isCancelled()) {
        setLoadingMetrics(false);
      }
    }
  };

  const loadFollowUps = async (isCancelled = () => false) => {
    try {
      const res = await healthMetricsApi.listFollowUps();
      if (isCancelled()) return;
      setFollowUps(Array.isArray(res.data) ? res.data : []);
    } catch (err) {
      if (isCancelled()) return;
      setFollowUps([]);
      showToast?.(err.message || 'Không tải được lịch tái khám.', 'error');
    }
  };

  const handleCreateMetric = async (e) => {
    e.preventDefault();
    if (!metricForm.systolicBp && !metricForm.diastolicBp && !metricForm.bloodSugar) {
      showToast?.('Vui lòng nhập ít nhất huyết áp hoặc đường huyết.', 'error');
      return;
    }
    setSavingMetric(true);
    try {
      await healthMetricsApi.create({
        systolicBp: metricForm.systolicBp !== '' ? Number(metricForm.systolicBp) : null,
        diastolicBp: metricForm.diastolicBp !== '' ? Number(metricForm.diastolicBp) : null,
        bloodSugar: metricForm.bloodSugar !== '' ? Number(metricForm.bloodSugar) : null,
        bloodSugarUnit: metricForm.bloodSugarUnit,
        measurementContext: metricForm.measurementContext,
        measuredAt: metricForm.measuredAt || null,
        note: metricForm.note.trim(),
      });
      setMetricForm({
        systolicBp: '',
        diastolicBp: '',
        bloodSugar: '',
        bloodSugarUnit: 'mg/dL',
        measurementContext: 'Buổi sáng lúc đói',
        measuredAt: '',
        note: '',
      });
      await loadHealthMetrics();
      showToast?.('Đã lưu chỉ số huyết áp / đường huyết.');
    } catch (err) {
      showToast?.(err.message || 'Không thể lưu chỉ số sức khỏe.', 'error');
    } finally {
      setSavingMetric(false);
    }
  };

  const handleDeleteMetric = async (id) => {
    if (!window.confirm('Xác nhận xóa bản ghi chỉ số sức khỏe này?')) return;
    try {
      await healthMetricsApi.delete(id);
      await loadHealthMetrics();
      showToast?.('Đã xóa bản ghi chỉ số sức khỏe.');
    } catch (err) {
      showToast?.(err.message || 'Không thể xóa bản ghi.', 'error');
    }
  };

  const loadChildren = async (isCancelled = () => false) => {
    setLoadingChildren(true);
    try {
      const res = await childApi.list();
      if (isCancelled()) return;
      setChildren(Array.isArray(res.data) ? res.data : []);
    } catch (err) {
      if (isCancelled()) return;
      showToast?.(err.message || 'Không tải được danh sách hồ sơ bé.', 'error');
    } finally {
      if (!isCancelled()) {
        setLoadingChildren(false);
      }
    }
  };

  const loadAppointments = async (isCancelled = () => false) => {
    setLoadingAppointments(true);
    try {
      const [appsRes, recsRes] = await Promise.all([
        userApi.getAppointments(currentUser),
        medicalRecordsApi.read().catch(() => ({ data: [] })),
      ]);
      if (isCancelled()) return;
      const list = Array.isArray(appsRes.data) ? appsRes.data : [];
      list.sort((a, b) => (b.appoinments_id || 0) - (a.appoinments_id || 0));
      setAppointments(list);
      setMedicalRecords(Array.isArray(recsRes.data) ? recsRes.data : []);
    } catch (err) {
      if (isCancelled()) return;
      setAppointments([]);
      setMedicalRecords([]);
      showToast?.(err.message || 'Không tải được danh sách lịch hẹn.', 'error');
    } finally {
      if (!isCancelled()) {
        setLoadingAppointments(false);
      }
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
    const meta = getStatusBadgeMeta(status);
    return <span className={meta.className}>{meta.label}</span>;
  };

  return (
    <div className="page-stack">
      <div className="page-header">
        <div>
          <h1 className="page-title">Hồ sơ bé &amp; Lịch sử khám</h1>
          <p className="page-subtitle">
            Xin chào bệnh nhân <strong>{currentUser}</strong> — Quản lý hồ sơ bé (tuổi tự tính theo ngày sinh) và đặt lịch nhanh
          </p>
        </div>
        <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap' }}>
          <button
            type="button"
            className="btn btn-secondary btn-sm"
            onClick={() => loadAll()}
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
            <Baby size={18} color="#244d54" />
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

                <div style={{ marginTop: '12px', display: 'flex', justifyContent: 'flex-end', gap: '8px', flexWrap: 'wrap' }}>
                  <button
                    type="button"
                    className="btn btn-outline-primary btn-sm"
                    onClick={() => setVaccinationChild(child)}
                  >
                    <Syringe size={14} />
                    <span>Lịch tiêm chủng</span>
                  </button>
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

      {/* ==================== LỊCH TÁI KHÁM & NHẮC EMAIL (PART 3C) ==================== */}
      <div className="card">
        <div className="card-header">
          <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
            <CalendarClock size={18} color="#244d54" />
            <h2 className="card-title">Lịch tái khám ({followUps.length})</h2>
          </div>
        </div>
        {followUps.length === 0 ? (
          <div className="empty-box">Chưa có lịch hẹn tái khám nào từ bác sĩ.</div>
        ) : (
          <div className="table-wrap">
            <table className="clean-table">
              <thead>
                <tr>
                  <th>Phiếu khám</th>
                  <th>Bệnh nhân &amp; Bác sĩ</th>
                  <th>Chẩn đoán</th>
                  <th>Ngày tái khám</th>
                  <th>Nhắc email</th>
                </tr>
              </thead>
              <tbody>
                {followUps.map((item) => (
                  <tr key={item.medicalId}>
                    <td data-label="Phiếu khám" className="code-cell">#MED-{item.medicalId}</td>
                    <td data-label="Bệnh nhân & Bác sĩ">
                      <div><strong>{item.patientName || '--'}</strong></div>
                      <div className="td-muted">{item.doctorName ? `BS. ${item.doctorName}` : '--'}</div>
                    </td>
                    <td data-label="Chẩn đoán">{item.diagnosis || '--'}</td>
                    <td data-label="Ngày tái khám"><strong>{formatDateVN(item.followUpDate)}</strong></td>
                    <td data-label="Nhắc email">
                      {item.followUpReminderSent ? (
                        <span className="badge badge-completed">Đã gửi nhắc</span>
                      ) : (
                        <span className="badge badge-empty">Chờ nhắc tự động</span>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {/* ==================== THEO DÕI HUYẾT ÁP & ĐƯỜNG HUYẾT (PART 3C) ==================== */}
      <div className="card">
        <div className="card-header">
          <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
            <Activity size={18} color="#244d54" />
            <h2 className="card-title">Theo dõi sức khỏe: Huyết áp &amp; Đường huyết</h2>
          </div>
        </div>

        <form onSubmit={handleCreateMetric} className="form-stack" style={{ marginBottom: '20px' }}>
          <div className="form-grid-3">
            <div className="form-field">
              <label className="form-label" htmlFor="bpSystolicInput">Huyết áp tâm thu (mmHg)</label>
              <input
                id="bpSystolicInput"
                type="number"
                min="50"
                max="300"
                className="form-control"
                value={metricForm.systolicBp}
                onChange={(e) => setMetricForm({ ...metricForm, systolicBp: e.target.value })}
                placeholder="Ví dụ: 120"
              />
            </div>

            <div className="form-field">
              <label className="form-label" htmlFor="bpDiastolicInput">Huyết áp tâm trương (mmHg)</label>
              <input
                id="bpDiastolicInput"
                type="number"
                min="30"
                max="200"
                className="form-control"
                value={metricForm.diastolicBp}
                onChange={(e) => setMetricForm({ ...metricForm, diastolicBp: e.target.value })}
                placeholder="Ví dụ: 80"
              />
            </div>

            <div className="form-field">
              <label className="form-label" htmlFor="bloodSugarInput">Đường huyết</label>
              <div className="age-input-row">
                <input
                  id="bloodSugarInput"
                  type="number"
                  step="0.1"
                  min="1"
                  max="1000"
                  className="form-control"
                  value={metricForm.bloodSugar}
                  onChange={(e) => setMetricForm({ ...metricForm, bloodSugar: e.target.value })}
                  placeholder="Ví dụ: 98 hoặc 5.4"
                />
                <select
                  className="form-control age-months-control"
                  value={metricForm.bloodSugarUnit}
                  onChange={(e) => setMetricForm({ ...metricForm, bloodSugarUnit: e.target.value })}
                  aria-label="Đơn vị đường huyết"
                >
                  <option value="mg/dL">mg/dL</option>
                  <option value="mmol/L">mmol/L</option>
                </select>
              </div>
            </div>
          </div>

          <div className="form-grid-3">
            <div className="form-field">
              <label className="form-label" htmlFor="metricContextInput">Thời điểm đo</label>
              <select
                id="metricContextInput"
                className="form-control"
                value={metricForm.measurementContext}
                onChange={(e) => setMetricForm({ ...metricForm, measurementContext: e.target.value })}
              >
                <option value="Buổi sáng lúc đói">Buổi sáng lúc đói</option>
                <option value="Sau ăn 2 giờ">Sau ăn 2 giờ</option>
                <option value="Buổi tối trước ngủ">Buổi tối trước ngủ</option>
                <option value="Khác">Khác</option>
              </select>
            </div>

            <div className="form-field">
              <label className="form-label" htmlFor="metricMeasuredAtInput">Ngày giờ đo (để trống = hiện tại)</label>
              <input
                id="metricMeasuredAtInput"
                type="datetime-local"
                className="form-control"
                value={metricForm.measuredAt}
                onChange={(e) => setMetricForm({ ...metricForm, measuredAt: e.target.value })}
              />
            </div>

            <div className="form-field">
              <label className="form-label" htmlFor="metricNoteInput">Ghi chú</label>
              <input
                id="metricNoteInput"
                type="text"
                className="form-control"
                value={metricForm.note}
                onChange={(e) => setMetricForm({ ...metricForm, note: e.target.value })}
                placeholder="Triệu chứng kèm theo nếu có..."
              />
            </div>
          </div>

          <div style={{ display: 'flex', justifyContent: 'flex-end' }}>
            <button type="submit" className="btn btn-primary btn-sm" disabled={savingMetric}>
              <Plus size={14} />
              <span>{savingMetric ? 'Đang lưu...' : 'Ghi chỉ số'}</span>
            </button>
          </div>
        </form>

        {loadingMetrics ? (
          <div className="empty-box">Đang tải lịch sử chỉ số...</div>
        ) : healthMetrics.length === 0 ? (
          <div className="empty-box">Chưa có chỉ số huyết áp hoặc đường huyết nào được ghi nhận.</div>
        ) : (
          <div className="table-wrap">
            <table className="clean-table">
              <thead>
                <tr>
                  <th>Thời gian đo</th>
                  <th>Huyết áp</th>
                  <th>Đường huyết</th>
                  <th>Bối cảnh &amp; Ghi chú</th>
                  <th style={{ textAlign: 'right' }}>Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {healthMetrics.map((m) => (
                  <tr key={m.id}>
                    <td data-label="Thời gian đo">
                      {m.measuredAt ? String(m.measuredAt).replace('T', ' ').slice(0, 16) : '--'}
                    </td>
                    <td data-label="Huyết áp">
                      {m.systolicBp != null && m.diastolicBp != null
                        ? <strong>{m.systolicBp}/{m.diastolicBp} mmHg</strong>
                        : '--'}
                    </td>
                    <td data-label="Đường huyết">
                      {m.bloodSugar != null
                        ? <strong>{m.bloodSugar} {m.bloodSugarUnit || 'mg/dL'}</strong>
                        : '--'}
                    </td>
                    <td data-label="Ghi chú">
                      <div>{m.measurementContext || '--'}</div>
                      {m.note && <div className="td-muted">{m.note}</div>}
                    </td>
                    <td className="actions-cell">
                      <button
                        type="button"
                        className="btn btn-danger btn-sm"
                        onClick={() => handleDeleteMetric(m.id)}
                        title="Xóa bản ghi"
                      >
                        <Trash2 size={13} />
                      </button>
                    </td>
                  </tr>
                ))}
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

      {vaccinationChild && (
        <ChildVaccinationModal
          childId={vaccinationChild.id}
          childName={vaccinationChild.fullName}
          onClose={() => setVaccinationChild(null)}
          showToast={showToast}
        />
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