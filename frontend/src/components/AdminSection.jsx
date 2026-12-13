import React, { useState, useEffect, useMemo } from 'react';
import { RefreshCw, Plus, Lock, Unlock, Trash2, Edit3, X } from 'lucide-react';
import { adminApi } from '../services/api';

const SPECIALTY_OPTIONS = ['Nội tổng quát', 'Nhi'];

const STATUS_FILTERS = [
  { value: 'ALL', label: 'Tất cả trạng thái' },
  { value: 'PENDING', label: 'Chờ xác nhận' },
  { value: 'REASSIGNED_PENDING', label: 'Chờ BS thay thế' },
  { value: 'CONFIRMED', label: 'Đã xác nhận' },
  { value: 'COMPLETED', label: 'Đã khám' },
  { value: 'CANCELLED', label: 'Đã hủy' },
];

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

export default function AdminSection({ currentUser, showToast }) {
  const [activeTab, setActiveTab] = useState('doctors'); // 'doctors' | 'appointments'

  // Doctors state
  const [doctors, setDoctors] = useState([]);
  const [loadingDoctors, setLoadingDoctors] = useState(false);
  const [doctorModalOpen, setDoctorModalOpen] = useState(false);
  const [editingDoctor, setEditingDoctor] = useState(null);
  const [savingDoctor, setSavingDoctor] = useState(false);
  const [doctorForm, setDoctorForm] = useState({
    username: '',
    email: '',
    password: '',
    specialty: 'Nội tổng quát',
    room_number: '',
    price: '',
  });

  // Appointments state
  const [appointments, setAppointments] = useState([]);
  const [loadingAppointments, setLoadingAppointments] = useState(false);
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [updatingAppId, setUpdatingAppId] = useState(null);

  useEffect(() => {
    loadDoctors();
    loadAppointments();
  }, []);

  const loadDoctors = async () => {
    setLoadingDoctors(true);
    try {
      const res = await adminApi.getDoctors();
      setDoctors(Array.isArray(res.data) ? res.data : []);
    } catch (err) {
      showToast?.(err.message || 'Không tải được danh sách bác sĩ.', 'error');
    } finally {
      setLoadingDoctors(false);
    }
  };

  const loadAppointments = async () => {
    setLoadingAppointments(true);
    try {
      const res = await adminApi.getAppointments();
      const list = Array.isArray(res.data) ? res.data : [];
      list.sort((a, b) => (b.appoinments_id || 0) - (a.appoinments_id || 0));
      setAppointments(list);
    } catch (err) {
      showToast?.(err.message || 'Không tải được danh sách lịch hẹn.', 'error');
    } finally {
      setLoadingAppointments(false);
    }
  };

  const openAddDoctorModal = () => {
    setEditingDoctor(null);
    setDoctorForm({
      username: '',
      email: '',
      password: '',
      specialty: 'Nội tổng quát',
      room_number: '',
      price: '',
    });
    setDoctorModalOpen(true);
  };

  const openEditDoctorModal = (doc) => {
    setEditingDoctor(doc);
    setDoctorForm({
      username: doc.username || '',
      email: doc.email || '',
      password: '',
      specialty: SPECIALTY_OPTIONS.includes(doc.specialty) ? doc.specialty : 'Nội tổng quát',
      room_number: doc.room_number || '',
      price: doc.price != null ? String(doc.price) : '',
    });
    setDoctorModalOpen(true);
  };

  const handleSaveDoctor = async (e) => {
    e.preventDefault();
    setSavingDoctor(true);
    try {
      if (editingDoctor) {
        await adminApi.updateDoctor(editingDoctor.doctor_id, {
          email: doctorForm.email.trim(),
          specialty: doctorForm.specialty,
          room_number: doctorForm.room_number.trim(),
          price: doctorForm.price ? Number(doctorForm.price) : null,
          ...(doctorForm.password.trim() ? { password: doctorForm.password } : {}),
        });
        showToast?.('Cập nhật thông tin bác sĩ thành công.');
      } else {
        if (!doctorForm.username.trim() || !doctorForm.email.trim() || !doctorForm.password) {
          showToast?.('Vui lòng nhập đầy đủ tên đăng nhập, email và mật khẩu.', 'error');
          setSavingDoctor(false);
          return;
        }
        await adminApi.createDoctor({
          username: doctorForm.username.trim(),
          email: doctorForm.email.trim(),
          password: doctorForm.password,
          confirmPassword: doctorForm.password,
          specialty: doctorForm.specialty,
          room_number: doctorForm.room_number.trim() || null,
          price: doctorForm.price ? Number(doctorForm.price) : null,
        });
        showToast?.('Thêm bác sĩ mới thành công.');
      }
      setDoctorModalOpen(false);
      await loadDoctors();
    } catch (err) {
      showToast?.(err.message || 'Không thể lưu thông tin bác sĩ.', 'error');
    } finally {
      setSavingDoctor(false);
    }
  };

  const handleToggleDoctorActive = async (doc) => {
    try {
      const res = await adminApi.toggleDoctorActive(doc.doctor_id);
      showToast?.(res.message || 'Đã cập nhật trạng thái bác sĩ.');
      await loadDoctors();
    } catch (err) {
      showToast?.(err.message || 'Không thể thay đổi trạng thái bác sĩ.', 'error');
    }
  };

  const handleDeleteDoctor = async (doc) => {
    if (!window.confirm(`Xác nhận xóa bác sĩ ${doc.username}?`)) return;
    try {
      await adminApi.deleteDoctor(doc.doctor_id);
      showToast?.('Đã xóa bác sĩ.');
      await loadDoctors();
    } catch (err) {
      showToast?.(err.message || 'Không thể xóa bác sĩ.', 'error');
    }
  };

  const filteredAppointments = useMemo(() => {
    if (statusFilter === 'ALL') return appointments;
    return appointments.filter((app) => app.status === statusFilter);
  }, [appointments, statusFilter]);

  const handleUpdateStatus = async (appId, nextStatus) => {
    setUpdatingAppId(appId);
    try {
      await adminApi.updateAppointmentStatus(appId, nextStatus);
      showToast?.(`Đã cập nhật lịch hẹn #${appId} sang ${nextStatus}.`);
      await loadAppointments();
    } catch (err) {
      showToast?.(err.message || 'Không thể cập nhật trạng thái.', 'error');
    } finally {
      setUpdatingAppId(null);
    }
  };

  const handleCancelAppointment = async (appId) => {
    setUpdatingAppId(appId);
    try {
      await adminApi.cancelAppointment(appId);
      showToast?.(`Đã hủy lịch hẹn #${appId}.`);
      await loadAppointments();
    } catch (err) {
      showToast?.(err.message || 'Không thể hủy lịch hẹn.', 'error');
    } finally {
      setUpdatingAppId(null);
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
          <h1 className="page-title">Quản trị phòng khám</h1>
          <p className="page-subtitle">
            Xin chào <strong>{currentUser}</strong> — Quản lý đội ngũ bác sĩ và toàn bộ lịch hẹn
          </p>
        </div>

        <div className="segmented-tabs" role="tablist">
          <button
            type="button"
            role="tab"
            aria-selected={activeTab === 'doctors'}
            className={`segmented-tab ${activeTab === 'doctors' ? 'active' : ''}`}
            onClick={() => setActiveTab('doctors')}
          >
            Quản lý Bác sĩ ({doctors.length})
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={activeTab === 'appointments'}
            className={`segmented-tab ${activeTab === 'appointments' ? 'active' : ''}`}
            onClick={() => setActiveTab('appointments')}
          >
            Quản lý Lịch hẹn ({appointments.length})
          </button>
        </div>
      </div>

      {/* ==================== TAB 1: QUẢN LÝ BÁC SĨ ==================== */}
      {activeTab === 'doctors' && (
        <div className="card">
          <div className="card-header">
            <h2 className="card-title">Danh sách Bác sĩ</h2>
            <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap' }}>
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                onClick={loadDoctors}
                disabled={loadingDoctors}
              >
                <RefreshCw size={14} />
                <span>Làm mới</span>
              </button>
              <button type="button" className="btn btn-primary btn-sm" onClick={openAddDoctorModal}>
                <Plus size={14} />
                <span>Thêm bác sĩ</span>
              </button>
            </div>
          </div>

          {loadingDoctors ? (
            <div className="empty-box">Đang tải danh sách bác sĩ...</div>
          ) : doctors.length === 0 ? (
            <div className="empty-box">Chưa có bác sĩ nào trong hệ thống.</div>
          ) : (
            <div className="table-wrap">
              <table className="clean-table">
                <thead>
                  <tr>
                    <th>ID</th>
                    <th>Tài khoản &amp; Email</th>
                    <th>Chuyên khoa</th>
                    <th>Phòng / Giá</th>
                    <th>Trạng thái</th>
                    <th style={{ textAlign: 'right' }}>Thao tác</th>
                  </tr>
                </thead>
                <tbody>
                  {doctors.map((doc) => (
                    <tr key={doc.doctor_id}>
                      <td>#{doc.doctor_id}</td>
                      <td>
                        <div><strong>BS. {doc.username}</strong></div>
                        <div className="td-muted">{doc.email || '--'}</div>
                      </td>
                      <td>
                        <span>{doc.specialty || '--'}</span>
                        {doc.specialty && !SPECIALTY_OPTIONS.includes(doc.specialty) && (
                          <span className="badge badge-empty" style={{ marginLeft: '6px' }}>
                            Khoa cũ (đang ẩn)
                          </span>
                        )}
                      </td>
                      <td>
                        <div>Phòng: {doc.room_number || '--'}</div>
                        <div className="td-muted">
                          {doc.price != null ? `${Number(doc.price).toLocaleString('vi-VN')} đ` : 'Liên hệ'}
                        </div>
                      </td>
                      <td>
                        {doc.active ? (
                          <span className="badge badge-confirmed">Đang hoạt động</span>
                        ) : (
                          <span className="badge badge-cancelled">Đã khóa</span>
                        )}
                      </td>
                      <td style={{ textAlign: 'right' }}>
                        <div style={{ display: 'inline-flex', gap: '6px' }}>
                          <button
                            type="button"
                            className="btn btn-secondary btn-sm"
                            onClick={() => openEditDoctorModal(doc)}
                            title="Sửa thông tin"
                          >
                            <Edit3 size={14} />
                          </button>
                          <button
                            type="button"
                            className="btn btn-secondary btn-sm"
                            onClick={() => handleToggleDoctorActive(doc)}
                            title={doc.active ? 'Khóa tài khoản' : 'Mở khóa tài khoản'}
                          >
                            {doc.active ? <Lock size={14} /> : <Unlock size={14} />}
                          </button>
                          <button
                            type="button"
                            className="btn btn-danger btn-sm"
                            onClick={() => handleDeleteDoctor(doc)}
                            title="Xóa bác sĩ"
                          >
                            <Trash2 size={14} />
                          </button>
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}

      {/* ==================== TAB 2: QUẢN LÝ LỊCH HẸN ==================== */}
      {activeTab === 'appointments' && (
        <div className="card">
          <div className="card-header">
            <h2 className="card-title">Toàn bộ Lịch hẹn</h2>
            <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap', alignItems: 'center' }}>
              <select
                className="form-control"
                style={{ width: 'auto', minWidth: '180px', padding: '6px 10px' }}
                value={statusFilter}
                onChange={(e) => setStatusFilter(e.target.value)}
                aria-label="Lọc theo trạng thái"
              >
                {STATUS_FILTERS.map((opt) => (
                  <option key={opt.value} value={opt.value}>
                    {opt.label}
                  </option>
                ))}
              </select>
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                onClick={loadAppointments}
                disabled={loadingAppointments}
              >
                <RefreshCw size={14} />
                <span>Làm mới</span>
              </button>
            </div>
          </div>

          {loadingAppointments ? (
            <div className="empty-box">Đang tải danh sách lịch hẹn...</div>
          ) : filteredAppointments.length === 0 ? (
            <div className="empty-box">Không có lịch hẹn nào phù hợp bộ lọc.</div>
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
                    <th style={{ textAlign: 'right' }}>Thao tác</th>
                  </tr>
                </thead>
                <tbody>
                  {filteredAppointments.map((app) => {
                    const isPending =
                      app.status === 'PENDING' || app.status === 'REASSIGNED_PENDING';
                    const isConfirmed = app.status === 'CONFIRMED';
                    const isBusy = updatingAppId === app.appoinments_id;

                    return (
                      <tr key={app.appoinments_id}>
                        <td><strong>#{app.appoinments_id}</strong></td>
                        <td>
                          <div>{app.patientName || '--'}</div>
                          <div className="td-muted">{app.phone || '--'}</div>
                        </td>
                        <td>{app.doctorUsername ? `BS. ${app.doctorUsername}` : '--'}</td>
                        <td>
                          <div>{formatDateVN(app.date)}</div>
                          <div className="td-muted">{formatTimeShort(app.startTime)}</div>
                        </td>
                        <td>{app.reason || '--'}</td>
                        <td>{getStatusBadge(app.status)}</td>
                        <td style={{ textAlign: 'right' }}>
                          <div style={{ display: 'inline-flex', gap: '6px', flexWrap: 'wrap', justifyContent: 'flex-end' }}>
                            {isPending && (
                              <button
                                type="button"
                                className="btn btn-primary btn-sm"
                                disabled={isBusy}
                                onClick={() => handleUpdateStatus(app.appoinments_id, 'CONFIRMED')}
                              >
                                Xác nhận
                              </button>
                            )}
                            {isConfirmed && (
                              <button
                                type="button"
                                className="btn btn-primary btn-sm"
                                disabled={isBusy}
                                onClick={() => handleUpdateStatus(app.appoinments_id, 'COMPLETED')}
                              >
                                Hoàn tất
                              </button>
                            )}
                            {(isPending || isConfirmed) && (
                              <button
                                type="button"
                                className="btn btn-danger btn-sm"
                                disabled={isBusy}
                                onClick={() => handleCancelAppointment(app.appoinments_id)}
                              >
                                Hủy
                              </button>
                            )}
                            {!isPending && !isConfirmed && (
                              <span className="td-muted">--</span>
                            )}
                          </div>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}

      {/* ==================== MODAL THÊM / SỬA BÁC SĨ ==================== */}
      {doctorModalOpen && (
        <div className="modal-backdrop" role="dialog" aria-modal="true">
          <div className="modal-card">
            <div className="modal-header">
              <h3 className="modal-title">
                {editingDoctor ? `Sửa bác sĩ: ${editingDoctor.username}` : 'Thêm bác sĩ mới'}
              </h3>
              <button
                type="button"
                className="modal-close"
                onClick={() => setDoctorModalOpen(false)}
                aria-label="Đóng"
              >
                <X size={18} />
              </button>
            </div>

            <form onSubmit={handleSaveDoctor} className="page-stack" style={{ gap: '12px' }}>
              {!editingDoctor && (
                <div className="form-field">
                  <label className="form-label" htmlFor="docUsername">Tên đăng nhập *</label>
                  <input
                    id="docUsername"
                    type="text"
                    className="form-control"
                    value={doctorForm.username}
                    onChange={(e) => setDoctorForm({ ...doctorForm, username: e.target.value })}
                    required
                  />
                </div>
              )}

              <div className="form-field">
                <label className="form-label" htmlFor="docEmail">Email *</label>
                <input
                  id="docEmail"
                  type="email"
                  className="form-control"
                  value={doctorForm.email}
                  onChange={(e) => setDoctorForm({ ...doctorForm, email: e.target.value })}
                  required
                />
              </div>

              <div className="form-field">
                <label className="form-label" htmlFor="docPassword">
                  {editingDoctor ? 'Mật khẩu mới (để trống nếu giữ nguyên)' : 'Mật khẩu *'}
                </label>
                <input
                  id="docPassword"
                  type="password"
                  className="form-control"
                  value={doctorForm.password}
                  onChange={(e) => setDoctorForm({ ...doctorForm, password: e.target.value })}
                  required={!editingDoctor}
                />
              </div>

              <div className="form-field">
                <label className="form-label" htmlFor="docSpecialty">Chuyên khoa</label>
                <select
                  id="docSpecialty"
                  className="form-control"
                  value={doctorForm.specialty}
                  onChange={(e) => setDoctorForm({ ...doctorForm, specialty: e.target.value })}
                >
                  {SPECIALTY_OPTIONS.map((spec) => (
                    <option key={spec} value={spec}>{spec}</option>
                  ))}
                </select>
                {editingDoctor && !SPECIALTY_OPTIONS.includes(editingDoctor.specialty) && (
                  <div className="td-muted">
                    Khoa hiện tại trong CSDL: <strong>{editingDoctor.specialty || 'Chưa gán'}</strong>. Chọn 1 trong 2 khoa (Nội tổng quát / Nhi) để hiển thị lại bác sĩ khi đặt lịch.
                  </div>
                )}
              </div>

              <div className="form-grid-2">
                <div className="form-field">
                  <label className="form-label" htmlFor="docRoom">Phòng khám</label>
                  <input
                    id="docRoom"
                    type="text"
                    className="form-control"
                    value={doctorForm.room_number}
                    onChange={(e) => setDoctorForm({ ...doctorForm, room_number: e.target.value })}
                    placeholder="P.201"
                  />
                </div>
                <div className="form-field">
                  <label className="form-label" htmlFor="docPrice">Phí khám (VNĐ)</label>
                  <input
                    id="docPrice"
                    type="number"
                    className="form-control"
                    value={doctorForm.price}
                    onChange={(e) => setDoctorForm({ ...doctorForm, price: e.target.value })}
                    placeholder="Để trống nếu liên hệ"
                  />
                </div>
              </div>

              <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '8px', marginTop: '8px' }}>
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={() => setDoctorModalOpen(false)}
                >
                  Hủy
                </button>
                <button type="submit" className="btn btn-primary" disabled={savingDoctor}>
                  {savingDoctor ? 'Đang lưu...' : 'Lưu thông tin'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}
