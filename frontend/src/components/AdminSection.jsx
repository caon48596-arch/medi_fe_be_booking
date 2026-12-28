import React, { useState, useEffect, useMemo } from 'react';
import {
  RefreshCw,
  Plus,
  Lock,
  Unlock,
  Trash2,
  Edit3,
  X,
  FolderTree,
  Users,
  CalendarCheck,
  UserCheck,
} from 'lucide-react';
import { adminApi, userApi } from '../services/api';
import {
  formatDateVN,
  formatTimeShort,
  formatPatientAge,
  getStatusBadge as getStatusBadgeMeta,
} from '../utils/formatters';

const SPECIALTY_OPTIONS = ['Nội tổng quát', 'Nhi'];

const STATUS_FILTERS = [
  { value: 'ALL', label: 'Tất cả trạng thái' },
  { value: 'PENDING', label: 'Chờ xác nhận' },
  { value: 'REASSIGNED_PENDING', label: 'Chờ BS thay thế' },
  { value: 'CONFIRMED', label: 'Đã xác nhận' },
  { value: 'COMPLETED', label: 'Đã khám' },
  { value: 'NO_SHOW_PENDING_CALL', label: 'Chờ CSKH gọi lại' },
  { value: 'NO_SHOW_CANCELLED', label: 'Hủy do vắng mặt' },
  { value: 'CANCELLED', label: 'Đã hủy' },
];

export default function AdminSection({ currentUser, showToast, activeTab: controlledTab, onTabChange }) {
  const [internalTab, setInternalTab] = useState('overview'); // 'overview' | 'doctors' | 'appointments' | 'patients' | 'catalog'
  const activeTab = controlledTab || internalTab;
  const setActiveTab = (nextTab) => {
    setInternalTab(nextTab);
    onTabChange?.(nextTab);
  };
  const [density, setDensity] = useState(() => {
    const saved = localStorage.getItem('EMEDICAL_UI_DENSITY');
    return saved === 'compact' ? 'compact' : 'comfortable';
  });
  const handleToggleDensity = (next) => {
    setDensity(next);
    localStorage.setItem('EMEDICAL_UI_DENSITY', next);
  };

  // Patients state
  const [users, setUsers] = useState([]);
  const [loadingUsers, setLoadingUsers] = useState(false);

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

  // Staff accounts state (ROLE_STAFF)
  const [staffList, setStaffList] = useState([]);
  const [newStaffForm, setNewStaffForm] = useState({
    username: '',
    fullName: '',
    email: '',
    phone: '',
    password: '',
  });
  const [creatingStaff, setCreatingStaff] = useState(false);

  // Appointments state
  const [appointments, setAppointments] = useState([]);
  const [loadingAppointments, setLoadingAppointments] = useState(false);
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [updatingAppId, setUpdatingAppId] = useState(null);

  // Catalog state (Khoa -> Bệnh -> Triệu chứng)
  const [catalogDepartments, setCatalogDepartments] = useState([]);
  const [loadingCatalog, setLoadingCatalog] = useState(false);
  const [selectedDeptId, setSelectedDeptId] = useState(null);
  const [savingCatalog, setSavingCatalog] = useState(false);

  const [deptModalOpen, setDeptModalOpen] = useState(false);
  const [editingDept, setEditingDept] = useState(null);
  const [deptForm, setDeptForm] = useState({ code: '', name: '', description: '' });

  const [diseaseModalOpen, setDiseaseModalOpen] = useState(false);
  const [editingDisease, setEditingDisease] = useState(null);
  const [diseaseForm, setDiseaseForm] = useState({ departmentId: '', name: '', note: '', active: true });

  const [symptomModalOpen, setSymptomModalOpen] = useState(false);
  const [editingSymptom, setEditingSymptom] = useState(null);
  const [symptomForm, setSymptomForm] = useState({ diseaseId: '', name: '', active: true });

  useEffect(() => {
    let cancelled = false;
    const isCancelled = () => cancelled;
    loadDoctors(isCancelled);
    loadAppointments(isCancelled);
    loadUsers(isCancelled);
    loadCatalog(isCancelled);
    loadStaff(isCancelled);
    return () => {
      cancelled = true;
    };
  }, []);

  const loadStaff = async (isCancelled = () => false) => {
    const checkCancelled = () => typeof isCancelled === 'function' && isCancelled();
    try {
      const res = await adminApi.getStaff();
      if (checkCancelled()) return;
      setStaffList(Array.isArray(res.data) ? res.data : []);
    } catch {
      if (checkCancelled()) return;
      setStaffList([]);
    }
  };

  const handleCreateStaff = async (e) => {
    e.preventDefault();
    setCreatingStaff(true);
    try {
      await adminApi.createStaff(newStaffForm);
      setNewStaffForm({ username: '', fullName: '', email: '', phone: '', password: '' });
      await loadStaff();
      showToast?.('Đã tạo tài khoản nhân viên quầy thành công.');
    } catch (err) {
      showToast?.(err.message || 'Không tạo được tài khoản nhân viên.', 'error');
    } finally {
      setCreatingStaff(false);
    }
  };

  const handleToggleStaff = async (staffId) => {
    try {
      const res = await adminApi.toggleStaffActive(staffId);
      await loadStaff();
      showToast?.(res.message || 'Đã cập nhật trạng thái nhân viên.');
    } catch (err) {
      showToast?.(err.message || 'Không cập nhật được trạng thái nhân viên.', 'error');
    }
  };

  const loadUsers = async (isCancelled = () => false) => {
    const checkCancelled = () => typeof isCancelled === 'function' && isCancelled();
    setLoadingUsers(true);
    try {
      const res = await userApi.getAllUsers();
      if (checkCancelled()) return;
      setUsers(Array.isArray(res.data) ? res.data : []);
    } catch (err) {
      if (checkCancelled()) return;
      setUsers([]);
      showToast?.(err.message || 'Không tải được danh sách bệnh nhân.', 'error');
    } finally {
      if (!checkCancelled()) {
        setLoadingUsers(false);
      }
    }
  };

  const loadCatalog = async (isCancelled = () => false) => {
    const checkCancelled = () => typeof isCancelled === 'function' && isCancelled();
    setLoadingCatalog(true);
    try {
      const res = await adminApi.getCatalogTree();
      if (checkCancelled()) return;
      const depts = Array.isArray(res.data?.departments) ? res.data.departments : [];
      setCatalogDepartments(depts);
      setSelectedDeptId((prev) => {
        if (prev && depts.some((d) => d.id === prev)) return prev;
        return depts[0]?.id || null;
      });
    } catch (err) {
      if (checkCancelled()) return;
      showToast?.(err.message || 'Không tải được danh mục bệnh & triệu chứng.', 'error');
    } finally {
      if (!checkCancelled()) {
        setLoadingCatalog(false);
      }
    }
  };

  const loadDoctors = async (isCancelled = () => false) => {
    const checkCancelled = () => typeof isCancelled === 'function' && isCancelled();
    setLoadingDoctors(true);
    try {
      const res = await adminApi.getDoctors();
      if (checkCancelled()) return;
      setDoctors(Array.isArray(res.data) ? res.data : []);
    } catch (err) {
      if (checkCancelled()) return;
      showToast?.(err.message || 'Không tải được danh sách bác sĩ.', 'error');
    } finally {
      if (!checkCancelled()) {
        setLoadingDoctors(false);
      }
    }
  };

  const loadAppointments = async (isCancelled = () => false) => {
    const checkCancelled = () => typeof isCancelled === 'function' && isCancelled();
    setLoadingAppointments(true);
    try {
      const res = await adminApi.getAppointments();
      if (checkCancelled()) return;
      const list = Array.isArray(res.data) ? res.data : [];
      list.sort((a, b) => (b.appoinments_id || 0) - (a.appoinments_id || 0));
      setAppointments(list);
    } catch (err) {
      if (checkCancelled()) return;
      showToast?.(err.message || 'Không tải được danh sách lịch hẹn.', 'error');
    } finally {
      if (!checkCancelled()) {
        setLoadingAppointments(false);
      }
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

  const selectedDepartment = useMemo(
    () => catalogDepartments.find((d) => d.id === selectedDeptId) || catalogDepartments[0] || null,
    [catalogDepartments, selectedDeptId]
  );

  const openEditDeptModal = (dept) => {
    setEditingDept(dept);
    setDeptForm({
      code: dept.code || '',
      name: dept.name || '',
      description: dept.description || '',
    });
    setDeptModalOpen(true);
  };

  const handleSaveDept = async (e) => {
    e.preventDefault();
    if (!editingDept) {
      showToast?.('Phòng khám chỉ có cố định 2 khoa: Nội tổng quát và Nhi.', 'error');
      return;
    }
    setSavingCatalog(true);
    try {
      await adminApi.updateDepartment(editingDept.id, {
        description: deptForm.description.trim(),
      });
      showToast?.('Đã cập nhật mô tả khoa.');
      setDeptModalOpen(false);
      await loadCatalog();
    } catch (err) {
      showToast?.(err.message || 'Không thể lưu thông tin khoa.', 'error');
    } finally {
      setSavingCatalog(false);
    }
  };

  const openAddDiseaseModal = (deptId) => {
    setEditingDisease(null);
    setDiseaseForm({
      departmentId: String(deptId || selectedDepartment?.id || ''),
      name: '',
      note: '',
      active: true,
    });
    setDiseaseModalOpen(true);
  };

  const openEditDiseaseModal = (disease, deptId) => {
    setEditingDisease(disease);
    setDiseaseForm({
      departmentId: String(disease.departmentId || deptId || selectedDepartment?.id || ''),
      name: disease.name || '',
      note: disease.note || '',
      active: disease.active !== false,
    });
    setDiseaseModalOpen(true);
  };

  const handleSaveDisease = async (e) => {
    e.preventDefault();
    if (!diseaseForm.name.trim() || !diseaseForm.departmentId) {
      showToast?.('Vui lòng chọn khoa và nhập tên bệnh.', 'error');
      return;
    }
    setSavingCatalog(true);
    try {
      const payload = {
        departmentId: Number(diseaseForm.departmentId),
        name: diseaseForm.name.trim(),
        note: diseaseForm.note.trim(),
        active: diseaseForm.active,
      };
      if (editingDisease) {
        await adminApi.updateDisease(editingDisease.id, payload);
        showToast?.('Đã cập nhật bệnh lý.');
      } else {
        await adminApi.createDisease(payload);
        showToast?.('Đã thêm bệnh lý mới.');
      }
      setDiseaseModalOpen(false);
      await loadCatalog();
    } catch (err) {
      showToast?.(err.message || 'Không thể lưu bệnh lý.', 'error');
    } finally {
      setSavingCatalog(false);
    }
  };

  const handleDeleteDisease = async (disease) => {
    const symptomList = Array.isArray(disease.symptoms) ? disease.symptoms : [];
    if (symptomList.length > 0) {
      const symptomNames = symptomList.map((s) => s.name).join(', ');
      if (
        !window.confirm(
          `Bệnh "${disease.name}" vẫn còn ${symptomList.length} triệu chứng (${symptomNames}). Xóa bệnh này sẽ xóa các triệu chứng đi kèm nhưng không ảnh hưởng đến lịch hẹn cũ. Bạn có chắc chắn muốn xóa?`
        )
      ) {
        return;
      }
    } else if (!window.confirm(`Xác nhận xóa bệnh "${disease.name}"?`)) {
      return;
    }
    try {
      await adminApi.deleteDisease(disease.id, symptomList.length > 0);
      showToast?.('Đã xóa bệnh lý.');
      await loadCatalog();
    } catch (err) {
      showToast?.(err.message || 'Không thể xóa bệnh lý.', 'error');
    }
  };

  const openAddSymptomModal = (diseaseId) => {
    setEditingSymptom(null);
    setSymptomForm({
      diseaseId: String(diseaseId),
      name: '',
      active: true,
    });
    setSymptomModalOpen(true);
  };

  const openEditSymptomModal = (symptom, diseaseId) => {
    setEditingSymptom(symptom);
    setSymptomForm({
      diseaseId: String(symptom.diseaseId || diseaseId),
      name: symptom.name || '',
      active: symptom.active !== false,
    });
    setSymptomModalOpen(true);
  };

  const handleSaveSymptom = async (e) => {
    e.preventDefault();
    if (!symptomForm.name.trim() || !symptomForm.diseaseId) {
      showToast?.('Vui lòng nhập tên triệu chứng.', 'error');
      return;
    }
    setSavingCatalog(true);
    try {
      const payload = {
        diseaseId: Number(symptomForm.diseaseId),
        name: symptomForm.name.trim(),
        active: symptomForm.active,
      };
      if (editingSymptom) {
        await adminApi.updateSymptom(editingSymptom.id, payload);
        showToast?.('Đã cập nhật triệu chứng.');
      } else {
        await adminApi.createSymptom(payload);
        showToast?.('Đã thêm triệu chứng mới.');
      }
      setSymptomModalOpen(false);
      await loadCatalog();
    } catch (err) {
      showToast?.(err.message || 'Không thể lưu triệu chứng.', 'error');
    } finally {
      setSavingCatalog(false);
    }
  };

  const handleDeleteSymptom = async (symptom) => {
    if (!window.confirm(`Xác nhận xóa triệu chứng "${symptom.name}"?`)) return;
    try {
      await adminApi.deleteSymptom(symptom.id);
      showToast?.('Đã xóa triệu chứng.');
      await loadCatalog();
    } catch (err) {
      showToast?.(err.message || 'Không thể xóa triệu chứng.', 'error');
    }
  };

  const getStatusBadge = (status) => {
    const meta = getStatusBadgeMeta(status);
    return <span className={meta.className}>{meta.label}</span>;
  };

  return (
    <div className={`page-stack ${density === 'compact' ? 'his-density-compact' : ''}`}>
      <div className="page-header">
        <div>
          <h1 className="page-title">Quản trị phòng khám</h1>
          <p className="page-subtitle">
            Xin chào <strong>{currentUser}</strong> — Quản lý bác sĩ, bệnh nhân, lịch hẹn &amp; danh mục
          </p>
        </div>

        <div style={{ display: 'flex', gap: '8px', alignItems: 'center', flexWrap: 'wrap' }}>
          <div className="his-density-switch desktop-only-control" role="group" aria-label="Chế độ hiển thị">
            <span className="td-muted" style={{ fontSize: '12px', marginRight: '4px' }}>Chế độ hiển thị:</span>
            <button
              type="button"
              className={`his-density-btn ${density === 'compact' ? 'active' : ''}`}
              onClick={() => handleToggleDensity('compact')}
            >
              Gọn (HIS)
            </button>
            <button
              type="button"
              className={`his-density-btn ${density === 'comfortable' ? 'active' : ''}`}
              onClick={() => handleToggleDensity('comfortable')}
            >
              Thoáng
            </button>
          </div>

          <div className="segmented-tabs admin-tabs-scroll" role="tablist">
            <button
              type="button"
              role="tab"
              aria-selected={activeTab === 'overview'}
              className={`segmented-tab ${activeTab === 'overview' ? 'active' : ''}`}
              onClick={() => setActiveTab('overview')}
            >
              Tổng quan
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={activeTab === 'appointments'}
              className={`segmented-tab ${activeTab === 'appointments' ? 'active' : ''}`}
              onClick={() => setActiveTab('appointments')}
            >
              Lịch hẹn ({appointments.length})
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={activeTab === 'doctors'}
              className={`segmented-tab ${activeTab === 'doctors' ? 'active' : ''}`}
              onClick={() => setActiveTab('doctors')}
            >
              Bác sĩ ({doctors.length})
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={activeTab === 'staff'}
              className={`segmented-tab ${activeTab === 'staff' ? 'active' : ''}`}
              onClick={() => setActiveTab('staff')}
            >
              Nhân viên ({staffList.length})
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={activeTab === 'patients'}
              className={`segmented-tab ${activeTab === 'patients' ? 'active' : ''}`}
              onClick={() => setActiveTab('patients')}
            >
              Bệnh nhân ({users.length})
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={activeTab === 'catalog'}
              className={`segmented-tab ${activeTab === 'catalog' ? 'active' : ''}`}
              onClick={() => setActiveTab('catalog')}
            >
              Danh mục ({catalogDepartments.length})
            </button>
          </div>
        </div>
      </div>

      {/* ==================== TAB 0: TỔNG QUAN ==================== */}
      {activeTab === 'overview' && (
        <div className="page-stack" style={{ gap: '16px' }}>
          <div className="admin-stats-grid">
            <button type="button" className="card admin-stat-card" onClick={() => setActiveTab('appointments')}>
              <div className="admin-stat-icon"><CalendarCheck size={20} color="#244d54" /></div>
              <div className="admin-stat-value">{appointments.length}</div>
              <div className="admin-stat-label">Tổng lịch hẹn</div>
            </button>
            <button type="button" className="card admin-stat-card" onClick={() => setActiveTab('doctors')}>
              <div className="admin-stat-icon"><UserCheck size={20} color="#244d54" /></div>
              <div className="admin-stat-value">{doctors.length}</div>
              <div className="admin-stat-label">Bác sĩ hệ thống</div>
            </button>
            <button type="button" className="card admin-stat-card" onClick={() => setActiveTab('patients')}>
              <div className="admin-stat-icon"><Users size={20} color="#244d54" /></div>
              <div className="admin-stat-value">{users.length}</div>
              <div className="admin-stat-label">Tài khoản bệnh nhân</div>
            </button>
            <button type="button" className="card admin-stat-card" onClick={() => setActiveTab('catalog')}>
              <div className="admin-stat-icon"><FolderTree size={20} color="#244d54" /></div>
              <div className="admin-stat-value">{catalogDepartments.length}</div>
              <div className="admin-stat-label">Chuyên khoa &amp; Danh mục</div>
            </button>
          </div>

          <div className="card">
            <div className="card-header">
              <h2 className="card-title">Lối tắt quản trị nhanh</h2>
            </div>
            <div style={{ display: 'flex', gap: '10px', flexWrap: 'wrap' }}>
              <button type="button" className="btn btn-primary btn-sm" onClick={openAddDoctorModal}>
                <Plus size={14} />
                <span>Thêm bác sĩ mới</span>
              </button>
              <button type="button" className="btn btn-outline-primary btn-sm" onClick={() => setActiveTab('catalog')}>
                <FolderTree size={14} />
                <span>Quản lý Danh mục Bệnh &amp; Triệu chứng</span>
              </button>
              <button type="button" className="btn btn-secondary btn-sm" onClick={() => { loadDoctors(); loadAppointments(); loadUsers(); loadCatalog(); }}>
                <RefreshCw size={14} />
                <span>Đồng bộ tất cả dữ liệu</span>
              </button>
            </div>
          </div>
        </div>
      )}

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
                      <td data-label="ID">#{doc.doctor_id}</td>
                      <td data-label="Tài khoản & Email">
                        <div><strong>BS. {doc.username}</strong></div>
                        <div className="td-muted">{doc.email || '--'}</div>
                      </td>
                      <td data-label="Chuyên khoa">
                        {doc.specialty ? (
                          <span>{doc.specialty}</span>
                        ) : (
                          <span className="badge badge-empty">Chưa phân khoa</span>
                        )}
                        {doc.specialty && !SPECIALTY_OPTIONS.includes(doc.specialty) && (
                          <span className="badge badge-empty" style={{ marginLeft: '6px' }}>
                            Khoa cũ (đang ẩn)
                          </span>
                        )}
                      </td>
                      <td data-label="Phòng / Giá">
                        <div>Phòng: {doc.room_number || '--'}</div>
                        <div className="td-muted">
                          {doc.price != null ? `${Number(doc.price).toLocaleString('vi-VN')} đ` : 'Liên hệ'}
                        </div>
                      </td>
                      <td data-label="Trạng thái">
                        {doc.active ? (
                          <span className="badge badge-confirmed">Đang hoạt động</span>
                        ) : (
                          <span className="badge badge-cancelled">Đã khóa</span>
                        )}
                      </td>
                      <td className="actions-cell">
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
                        <td data-label="Mã"><strong>#{app.appoinments_id}</strong></td>
                        <td data-label="Bệnh nhân">
                          <div>
                            {app.patientName || '--'}
                            {app.patientAge != null && (
                              <span className="td-muted">
                                {' '}
                                ({formatPatientAge(app.patientAge, app.patientAgeMonths)})
                              </span>
                            )}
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

      {/* ==================== TAB 4: DANH SÁCH BỆNH NHÂN ==================== */}
      {activeTab === 'patients' && (
        <div className="card">
          <div className="card-header">
            <h2 className="card-title">Danh sách tài khoản Bệnh nhân / Phụ huynh ({users.length})</h2>
            <button
              type="button"
              className="btn btn-secondary btn-sm"
              onClick={loadUsers}
              disabled={loadingUsers}
            >
              <RefreshCw size={14} />
              <span>Làm mới</span>
            </button>
          </div>
          {loadingUsers ? (
            <div className="empty-box">Đang tải danh sách tài khoản...</div>
          ) : users.length === 0 ? (
            <div className="empty-box">Chưa có tài khoản bệnh nhân / phụ huynh nào.</div>
          ) : (
            <div className="table-wrap">
              <table className="clean-table">
                <thead>
                  <tr>
                    <th>ID</th>
                    <th>Tài khoản &amp; Họ tên</th>
                    <th>Email / SĐT</th>
                    <th>Vai trò</th>
                    <th>Trạng thái</th>
                  </tr>
                </thead>
                <tbody>
                  {users.map((u) => (
                    <tr key={u.user_id}>
                      <td data-label="ID">#{u.user_id}</td>
                      <td data-label="Tài khoản">
                        <div><strong>{u.full_name || u.username}</strong></div>
                        <div className="td-muted">@{u.username}</div>
                      </td>
                      <td data-label="Liên hệ">
                        <div>{u.email || '--'}</div>
                        <div className="td-muted">{u.phone || '--'}</div>
                      </td>
                      <td data-label="Vai trò">
                        <span className="badge badge-neutral">{u.role || 'ROLE_USER'}</span>
                      </td>
                      <td data-label="Trạng thái">
                        {u.active ? (
                          <span className="badge badge-confirmed">Hoạt động</span>
                        ) : (
                          <span className="badge badge-cancelled">Đã khóa</span>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}

      {/* ==================== TAB NHÂN VIÊN QUẦY (ROLE_STAFF) ==================== */}
      {activeTab === 'staff' && (
        <div className="card">
          <div className="card-header">
            <h2 className="card-title">Quản lý tài khoản Nhân viên quầy / CSKH / Kho thuốc ({staffList.length})</h2>
          </div>

          <form onSubmit={handleCreateStaff} className="inventory-add-form" style={{ marginBottom: '18px' }}>
            <input
              type="text"
              className="form-control"
              placeholder="Tên đăng nhập *"
              value={newStaffForm.username}
              onChange={(e) => setNewStaffForm((p) => ({ ...p, username: e.target.value }))}
              required
            />
            <input
              type="text"
              className="form-control"
              placeholder="Họ tên *"
              value={newStaffForm.fullName}
              onChange={(e) => setNewStaffForm((p) => ({ ...p, fullName: e.target.value }))}
              required
            />
            <input
              type="email"
              className="form-control"
              placeholder="Email (tùy chọn)"
              value={newStaffForm.email}
              onChange={(e) => setNewStaffForm((p) => ({ ...p, email: e.target.value }))}
            />
            <input
              type="password"
              className="form-control"
              placeholder="Mật khẩu (>= 6 ký tự) *"
              minLength={6}
              value={newStaffForm.password}
              onChange={(e) => setNewStaffForm((p) => ({ ...p, password: e.target.value }))}
              required
            />
            <button type="submit" className="btn btn-primary btn-sm" disabled={creatingStaff}>
              {creatingStaff ? 'Đang tạo...' : 'Thêm nhân viên'}
            </button>
          </form>

          {staffList.length === 0 ? (
            <div className="empty-box">Chưa có tài khoản nhân viên quầy nào.</div>
          ) : (
            <div className="table-wrap">
              <table className="clean-table">
                <thead>
                  <tr>
                    <th>Tài khoản</th>
                    <th>Họ tên</th>
                    <th>Email / SĐT</th>
                    <th>Trạng thái</th>
                    <th style={{ textAlign: 'right' }}>Thao tác</th>
                  </tr>
                </thead>
                <tbody>
                  {staffList.map((st) => (
                    <tr key={st.user_id}>
                      <td data-label="Tài khoản"><strong>{st.username}</strong></td>
                      <td data-label="Họ tên">{st.full_name || '--'}</td>
                      <td data-label="Email / SĐT">
                        <div>{st.email || '--'}</div>
                        <div className="td-muted">{st.phone || '--'}</div>
                      </td>
                      <td data-label="Trạng thái">
                        <span className={`badge ${st.active ? 'badge-completed' : 'badge-cancelled'}`}>
                          {st.active ? 'Đang hoạt động' : 'Đã khóa'}
                        </span>
                      </td>
                      <td data-label="Thao tác" className="actions-cell">
                        <button
                          type="button"
                          className="btn btn-secondary btn-sm"
                          onClick={() => handleToggleStaff(st.user_id)}
                        >
                          {st.active ? 'Khóa tài khoản' : 'Mở khóa'}
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}

      {/* ==================== TAB 3: DANH MỤC KHOA -> BỆNH -> TRIỆU CHỨNG ==================== */}
      {activeTab === 'catalog' && (
        <div className="page-stack" style={{ gap: '16px' }}>
          <div className="card">
            <div className="card-header">
              <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                <FolderTree size={18} color="#244d54" />
                <h2 className="card-title">Danh mục Khoa → Bệnh → Triệu chứng</h2>
              </div>
              <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap', alignItems: 'center' }}>
                <span className="badge badge-neutral">Cố định 2 khoa: Nội tổng quát &amp; Nhi</span>
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  onClick={loadCatalog}
                  disabled={loadingCatalog}
                >
                  <RefreshCw size={14} />
                  <span>Làm mới</span>
                </button>
              </div>
            </div>

            {loadingCatalog ? (
              <div className="empty-box">Đang tải danh mục...</div>
            ) : catalogDepartments.length === 0 ? (
              <div className="empty-box">Chưa có khoa nào trong danh mục.</div>
            ) : (
              <div className="catalog-admin-layout">
                <div className="catalog-dept-list" role="list" aria-label="Danh sách khoa">
                  {catalogDepartments.map((dept) => {
                    const isSelected = selectedDepartment?.id === dept.id;
                    const diseaseCount = Array.isArray(dept.diseases) ? dept.diseases.length : 0;
                    return (
                      <div
                        key={dept.id}
                        role="listitem"
                        className={`catalog-dept-item ${isSelected ? 'active' : ''}`}
                      >
                        <button
                          type="button"
                          className="catalog-dept-select"
                          onClick={() => setSelectedDeptId(dept.id)}
                        >
                          <div style={{ display: 'flex', alignItems: 'center', gap: '6px', flexWrap: 'wrap' }}>
                            <strong>{dept.name}</strong>
                            {!dept.active && <span className="badge badge-neutral">Ẩn</span>}
                          </div>
                          <span className="td-muted">
                            Mã: {dept.code} · {diseaseCount} bệnh
                          </span>
                        </button>
                        <div className="catalog-item-actions">
                          <button
                            type="button"
                            className="btn btn-secondary btn-sm"
                            onClick={() => openEditDeptModal(dept)}
                            title="Sửa mô tả khoa"
                          >
                            <Edit3 size={13} />
                          </button>
                        </div>
                      </div>
                    );
                  })}
                </div>

                <div className="catalog-disease-panel">
                  {selectedDepartment ? (
                    <>
                      <div className="catalog-panel-head">
                        <div>
                          <h3 style={{ fontSize: '16px', fontWeight: 700 }}>{selectedDepartment.name}</h3>
                          {selectedDepartment.description && (
                            <p className="td-muted">{selectedDepartment.description}</p>
                          )}
                        </div>
                        <button
                          type="button"
                          className="btn btn-primary btn-sm"
                          onClick={() => openAddDiseaseModal(selectedDepartment.id)}
                        >
                          <Plus size={14} />
                          <span>Thêm bệnh</span>
                        </button>
                      </div>

                      {!selectedDepartment.diseases || selectedDepartment.diseases.length === 0 ? (
                        <div className="empty-box">Chưa có bệnh lý nào trong khoa này.</div>
                      ) : (
                        <div className="catalog-disease-list">
                          {selectedDepartment.diseases.map((disease) => (
                            <div key={disease.id} className="catalog-disease-card">
                              <div className="catalog-disease-head">
                                <div>
                                  <div style={{ display: 'flex', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
                                    <strong>{disease.name}</strong>
                                    {disease.note && (
                                      <span className="badge badge-neutral">{disease.note}</span>
                                    )}
                                    {!disease.active && (
                                      <span className="badge badge-empty">Đang ẩn</span>
                                    )}
                                  </div>
                                </div>

                                <div style={{ display: 'flex', gap: '6px', flexWrap: 'wrap' }}>
                                  <button
                                    type="button"
                                    className="btn btn-outline-primary btn-sm"
                                    onClick={() => openAddSymptomModal(disease.id)}
                                  >
                                    <Plus size={13} />
                                    <span>Triệu chứng</span>
                                  </button>
                                  <button
                                    type="button"
                                    className="btn btn-secondary btn-sm"
                                    onClick={() => openEditDiseaseModal(disease, selectedDepartment.id)}
                                    title="Sửa bệnh"
                                  >
                                    <Edit3 size={13} />
                                  </button>
                                  <button
                                    type="button"
                                    className="btn btn-danger btn-sm"
                                    onClick={() => handleDeleteDisease(disease)}
                                    title="Xóa bệnh"
                                  >
                                    <Trash2 size={13} />
                                  </button>
                                </div>
                              </div>

                              <div className="catalog-symptom-tags">
                                {(!disease.symptoms || disease.symptoms.length === 0) ? (
                                  <span className="td-muted">Chưa có triệu chứng</span>
                                ) : (
                                  disease.symptoms.map((sym) => (
                                    <div
                                      key={sym.id}
                                      className={`catalog-symptom-tag ${
                                        !sym.active ? 'is-inactive' : ''
                                      }`}
                                    >
                                      <span>{sym.name}</span>
                                      <button
                                        type="button"
                                        className="catalog-tag-btn"
                                        onClick={() => openEditSymptomModal(sym, disease.id)}
                                        title="Sửa triệu chứng"
                                        aria-label={`Sửa ${sym.name}`}
                                      >
                                        <Edit3 size={12} />
                                      </button>
                                      <button
                                        type="button"
                                        className="catalog-tag-btn is-del"
                                        onClick={() => handleDeleteSymptom(sym)}
                                        title="Xóa triệu chứng"
                                        aria-label={`Xóa ${sym.name}`}
                                      >
                                        <X size={12} />
                                      </button>
                                    </div>
                                  ))
                                )}
                              </div>
                            </div>
                          ))}
                        </div>
                      )}
                    </>
                  ) : (
                    <div className="empty-box">Chọn một khoa bên trái để xem danh sách bệnh.</div>
                  )}
                </div>
              </div>
            )}
          </div>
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

      {/* ==================== MODAL SỬA MÔ TẢ KHOA ==================== */}
      {deptModalOpen && (
        <div className="modal-backdrop" role="dialog" aria-modal="true">
          <div className="modal-card">
            <div className="modal-header">
              <h3 className="modal-title">Sửa mô tả khoa</h3>
              <button type="button" className="modal-close" onClick={() => setDeptModalOpen(false)} aria-label="Đóng">
                <X size={18} />
              </button>
            </div>
            <form onSubmit={handleSaveDept} className="page-stack" style={{ gap: '12px' }}>
              <div className="inline-alert inline-alert-info">
                <span>Tên và mã của 2 khoa Nội tổng quát và Nhi được cố định.</span>
              </div>
              <div className="form-field">
                <label className="form-label" htmlFor="deptName">Tên khoa (cố định)</label>
                <input
                  id="deptName"
                  type="text"
                  className="form-control"
                  value={deptForm.name}
                  disabled
                />
              </div>
              <div className="form-field">
                <label className="form-label" htmlFor="deptCode">Mã khoa (cố định)</label>
                <input
                  id="deptCode"
                  type="text"
                  className="form-control"
                  value={deptForm.code}
                  disabled
                />
              </div>
              <div className="form-field">
                <label className="form-label" htmlFor="deptDesc">Mô tả</label>
                <textarea
                  id="deptDesc"
                  className="form-control"
                  value={deptForm.description}
                  onChange={(e) => setDeptForm({ ...deptForm, description: e.target.value })}
                />
              </div>
              <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '8px' }}>
                <button type="button" className="btn btn-secondary" onClick={() => setDeptModalOpen(false)}>
                  Hủy
                </button>
                <button type="submit" className="btn btn-primary" disabled={savingCatalog}>
                  {savingCatalog ? 'Đang lưu...' : 'Lưu mô tả'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* ==================== MODAL THÊM / SỬA BỆNH ==================== */}
      {diseaseModalOpen && (
        <div className="modal-backdrop" role="dialog" aria-modal="true">
          <div className="modal-card">
            <div className="modal-header">
              <h3 className="modal-title">{editingDisease ? 'Sửa bệnh lý' : 'Thêm bệnh lý mới'}</h3>
              <button type="button" className="modal-close" onClick={() => setDiseaseModalOpen(false)} aria-label="Đóng">
                <X size={18} />
              </button>
            </div>
            <form onSubmit={handleSaveDisease} className="page-stack" style={{ gap: '12px' }}>
              <div className="form-field">
                <label className="form-label" htmlFor="diseaseDept">Khoa *</label>
                <select
                  id="diseaseDept"
                  className="form-control"
                  value={diseaseForm.departmentId}
                  onChange={(e) => setDiseaseForm({ ...diseaseForm, departmentId: e.target.value })}
                  required
                >
                  {catalogDepartments.map((d) => (
                    <option key={d.id} value={d.id}>{d.name}</option>
                  ))}
                </select>
              </div>
              <div className="form-field">
                <label className="form-label" htmlFor="diseaseName">Tên bệnh *</label>
                <input
                  id="diseaseName"
                  type="text"
                  className="form-control"
                  value={diseaseForm.name}
                  onChange={(e) => setDiseaseForm({ ...diseaseForm, name: e.target.value })}
                  required
                />
              </div>
              <div className="form-field">
                <label className="form-label" htmlFor="diseaseNote">Ghi chú (nếu có)</label>
                <input
                  id="diseaseNote"
                  type="text"
                  className="form-control"
                  value={diseaseForm.note}
                  onChange={(e) => setDiseaseForm({ ...diseaseForm, note: e.target.value })}
                  placeholder="Ví dụ: thường không có triệu chứng"
                />
              </div>
              <label style={{ display: 'flex', alignItems: 'center', gap: '8px', fontSize: '14px' }}>
                <input
                  type="checkbox"
                  checked={diseaseForm.active}
                  onChange={(e) => setDiseaseForm({ ...diseaseForm, active: e.target.checked })}
                />
                <span>Đang hiển thị</span>
              </label>
              <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '8px' }}>
                <button type="button" className="btn btn-secondary" onClick={() => setDiseaseModalOpen(false)}>
                  Hủy
                </button>
                <button type="submit" className="btn btn-primary" disabled={savingCatalog}>
                  {savingCatalog ? 'Đang lưu...' : 'Lưu bệnh lý'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* ==================== MODAL THÊM / SỬA TRIỆU CHỨNG ==================== */}
      {symptomModalOpen && (
        <div className="modal-backdrop" role="dialog" aria-modal="true">
          <div className="modal-card">
            <div className="modal-header">
              <h3 className="modal-title">{editingSymptom ? 'Sửa triệu chứng' : 'Thêm triệu chứng mới'}</h3>
              <button type="button" className="modal-close" onClick={() => setSymptomModalOpen(false)} aria-label="Đóng">
                <X size={18} />
              </button>
            </div>
            <form onSubmit={handleSaveSymptom} className="page-stack" style={{ gap: '12px' }}>
              <div className="form-field">
                <label className="form-label" htmlFor="symptomName">Tên triệu chứng *</label>
                <input
                  id="symptomName"
                  type="text"
                  className="form-control"
                  value={symptomForm.name}
                  onChange={(e) => setSymptomForm({ ...symptomForm, name: e.target.value })}
                  required
                />
              </div>
              <label style={{ display: 'flex', alignItems: 'center', gap: '8px', fontSize: '14px' }}>
                <input
                  type="checkbox"
                  checked={symptomForm.active}
                  onChange={(e) => setSymptomForm({ ...symptomForm, active: e.target.checked })}
                />
                <span>Đang hiển thị</span>
              </label>
              <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '8px' }}>
                <button type="button" className="btn btn-secondary" onClick={() => setSymptomModalOpen(false)}>
                  Hủy
                </button>
                <button type="submit" className="btn btn-primary" disabled={savingCatalog}>
                  {savingCatalog ? 'Đang lưu...' : 'Lưu triệu chứng'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}
