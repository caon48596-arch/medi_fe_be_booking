import React, { useState, useEffect, useMemo } from 'react';
import { Activity, AlertTriangle, Check, Lock, Plus, Printer, RefreshCw, Syringe, X } from 'lucide-react';
import ChildVaccinationModal from './ChildVaccinationModal';
import MedicalDocumentPrintModal from './MedicalDocumentPrintModal';
import {
  doctorApi,
  slotApi,
  appointmentApi,
  medicalRecordsApi,
  healthMetricsApi,
} from '../services/api';

const getTodayISO = () => {
  const now = new Date();
  const y = now.getFullYear();
  const m = String(now.getMonth() + 1).padStart(2, '0');
  const d = String(now.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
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

const isTerminalOrInactiveStatus = (status) =>
  status === 'COMPLETED' ||
  status === 'CANCELLED' ||
  (status && status.startsWith('REJECT'));

const isPendingStatus = (status) =>
  status === 'PENDING' || status === 'REASSIGNED_PENDING';

const ALLERGY_DISCLAIMER =
  'Cảnh báo dị ứng thuốc chỉ mang tính hỗ trợ, KHÔNG thay thế việc bác sĩ kiểm tra lâm sàng và tiền sử dị ứng thực tế của bệnh nhân.';

const NON_ALLERGY_TOKENS = new Set([
  'khong',
  'khong co',
  'khong ghi nhan',
  'khong co tien su di ung',
  'khong di ung',
  'khong co di ung',
  'chua ro di ung',
  'khong biet',
  'chua ro',
  'none',
  'no',
  'na',
  '-',
]);

const stripAccentsAndLower = (input) => {
  if (!input) return '';
  return String(input)
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/[đĐ]/g, 'd')
    .toLowerCase()
    .replace(/\s+/g, ' ')
    .trim();
};

const isAlphaNumChar = (ch) => /[\p{L}\p{N}]/u.test(ch);

const containsWholePhrase = (text, phrase) => {
  if (!text || !phrase) return false;
  let idx = 0;
  while ((idx = text.indexOf(phrase, idx)) >= 0) {
    const startOk = idx === 0 || !isAlphaNumChar(text[idx - 1]);
    const endIdx = idx + phrase.length;
    const endOk = endIdx === text.length || !isAlphaNumChar(text[endIdx]);
    if (startOk && endOk) return true;
    idx += 1;
  }
  return false;
};

const detectAllergyConflicts = (allergies, prescription) => {
  if (!allergies || !prescription) return [];
  const normPrescription = String(prescription)
    .split(/\r?\n/)
    .map((line) => stripAccentsAndLower(line.split(/\s+-\s+|\s+\|\s+|\t|\s*[–—]\s+|:\s+/)[0]))
    .filter(Boolean)
    .join('\n');
  if (!normPrescription) return [];
  const matched = [];
  const seen = new Set();
  String(allergies)
    .split(/[,;/\n|]+/)
    .forEach((raw) => {
      const clean = stripAccentsAndLower(raw)
        .replace(/^(di ung thuoc|di ung khang sinh|di ung voi|di ung)\s+/, '')
        .replace(/^[^\p{L}\p{N}]+|[^\p{L}\p{N}]+$/gu, '')
        .trim();
      if (clean.length < 2 || NON_ALLERGY_TOKENS.has(clean)) return;
      if (containsWholePhrase(normPrescription, clean) && !seen.has(clean)) {
        seen.add(clean);
        matched.push(clean);
      }
    });
  return matched;
};

const formatPatientAge = (app) => {
  if (app?.patientAge === 0 && app?.patientAgeMonths != null) {
    return `${app.patientAgeMonths} tháng tuổi`;
  }
  if (app?.patientAge != null) {
    return `${app.patientAge} tuổi`;
  }
  return '--';
};

export default function DoctorSection({ currentUser, showToast }) {
  const [doctorInfo, setDoctorInfo] = useState(null);
  const [doctorId, setDoctorId] = useState('');
  const [selectedDate, setSelectedDate] = useState(getTodayISO);
  const [patientScope, setPatientScope] = useState('day'); // 'day' | 'all'

  const [slots, setSlots] = useState([]);
  const [appointments, setAppointments] = useState([]);
  const [medicalRecords, setMedicalRecords] = useState([]);
  const [loading, setLoading] = useState(false);
  const [busyAppointmentId, setBusyAppointmentId] = useState(null);

  // Modal thêm nhanh khung giờ (mặc định mỗi slot cách 1 tiếng = 60 phút)
  const [showAddSlotModal, setShowAddSlotModal] = useState(false);
  const [addSlotForm, setAddSlotForm] = useState({
    workdate: getTodayISO(),
    startShift: '08:00',
    endShift: '17:00',
    durationMinutes: 60,
  });
  const [savingSlot, setSavingSlot] = useState(false);

  // Modal lập phiếu khám
  const [examTarget, setExamTarget] = useState(null);
  const [examForm, setExamForm] = useState({
    medical_recordId: null,
    diagnosis: '',
    prescription: '',
    note: '',
    followUpDate: '',
    examFee: '',
    medicineFee: '',
    confirmAllergyOverride: false,
  });
  const [savingExam, setSavingExam] = useState(false);
  const [printContext, setPrintContext] = useState(null);
  const [vaccinationChild, setVaccinationChild] = useState(null);
  const [patientMetricsModal, setPatientMetricsModal] = useState(null);

  const liveAllergyConflicts = useMemo(
    () => detectAllergyConflicts(examTarget?.patientAllergies, examForm.prescription),
    [examTarget, examForm.prescription]
  );

  useEffect(() => {
    if (currentUser) {
      resolveDoctor();
    }
  }, [currentUser]);

  useEffect(() => {
    if (doctorId) {
      loadAllDoctorData(doctorId);
    }
  }, [doctorId]);

  const resolveDoctor = async () => {
    try {
      const meRes = await doctorApi.getMe();
      if (meRes?.data?.doctor_id) {
        setDoctorInfo(meRes.data);
        setDoctorId(String(meRes.data.doctor_id));
        return;
      }
    } catch {
      // Fallback sang danh sách bác sĩ công khai nếu cần
    }
    try {
      const res = await doctorApi.getAll();
      const list = Array.isArray(res.data) ? res.data : [];
      const matched = list.find(
        (d) => d.username?.toLowerCase() === currentUser?.toLowerCase()
      );
      if (matched) {
        setDoctorInfo(matched);
        setDoctorId(String(matched.doctor_id));
      } else {
        setDoctorInfo(null);
        setDoctorId('');
      }
    } catch (err) {
      showToast?.(err.message || 'Không thể tải thông tin bác sĩ.', 'error');
    }
  };

  const loadAllDoctorData = async (targetDocId) => {
    setLoading(true);
    try {
      const [slotsRes, appsRes, recsRes] = await Promise.all([
        slotApi.read(Number(targetDocId)),
        doctorApi.getAppointments(Number(targetDocId)),
        medicalRecordsApi.read(),
      ]);
      setSlots(Array.isArray(slotsRes.data) ? slotsRes.data : []);
      setAppointments(Array.isArray(appsRes.data) ? appsRes.data : []);
      setMedicalRecords(Array.isArray(recsRes.data) ? recsRes.data : []);
    } catch (err) {
      showToast?.(err.message || 'Không thể tải dữ liệu ca khám.', 'error');
    } finally {
      setLoading(false);
    }
  };

  const daySlots = useMemo(() => {
    return slots
      .filter((s) => (s.workDate || s.date) === selectedDate)
      .sort((a, b) => String(a.startTime || '').localeCompare(String(b.startTime || '')));
  }, [slots, selectedDate]);

  const activeAppointments = useMemo(() => {
    return appointments
      .filter(
        (app) =>
          app.status !== 'CANCELLED' &&
          !(app.status && app.status.startsWith('REJECT'))
      )
      .filter((app) => (patientScope === 'day' ? app.date === selectedDate : true))
      .sort((a, b) => {
        const dateCmp = String(a.date || '').localeCompare(String(b.date || ''));
        if (dateCmp !== 0) return dateCmp;
        return String(a.startTime || '').localeCompare(String(b.startTime || ''));
      });
  }, [appointments, patientScope, selectedDate]);

  const findActiveAppointmentForSlot = (slot) => {
    const slotId = slot.DoctorSlot_Id || slot.doctorSlot_Id || slot.id;
    const slotDate = slot.workDate || slot.date;
    const slotStart = formatTimeShort(slot.startTime);

    const activeList = appointments.filter((app) => !isTerminalOrInactiveStatus(app.status));
    const exactById = activeList.find(
      (app) => app.doctorSlot_id && Number(app.doctorSlot_id) === Number(slotId)
    );
    if (exactById) return exactById;

    return activeList.find(
      (app) => app.date === slotDate && formatTimeShort(app.startTime) === slotStart
    );
  };

  const countCompletedForSlot = (slot) => {
    const slotId = slot.DoctorSlot_Id || slot.doctorSlot_Id || slot.id;
    const slotDate = slot.workDate || slot.date;
    const slotStart = formatTimeShort(slot.startTime);

    return appointments.filter((app) => {
      if (app.status !== 'COMPLETED') return false;
      if (app.doctorSlot_id && Number(app.doctorSlot_id) === Number(slotId)) {
        return true;
      }
      return app.date === slotDate && formatTimeShort(app.startTime) === slotStart;
    }).length;
  };

  const findExistingRecord = (app) => {
    if (!medicalRecords.length || app?.appoinments_id == null) return null;
    const exactByAppId = medicalRecords.find(
      (rec) =>
        (rec.appointmentId != null && Number(rec.appointmentId) === Number(app.appoinments_id)) ||
        (rec.appoinmentId != null && Number(rec.appoinmentId) === Number(app.appoinments_id))
    );
    if (exactByAppId) return exactByAppId;

    // Fallback chỉ cho dữ liệu cũ chưa gắn appointmentId
    const appPatientId = app.patient_id || app.user?.user_id;
    const appPatientName = (app.patientName || app.user?.username || '').toLowerCase();
    const appReason = (app.reason || '').trim().toLowerCase();

    const legacyMatches = medicalRecords.filter((rec) => {
      if (rec.appointmentId != null || rec.appoinmentId != null) return false;
      const pidMatch =
        appPatientId && rec.patient_id && Number(rec.patient_id) === Number(appPatientId);
      const pnameMatch =
        appPatientName &&
        rec.patientName &&
        rec.patientName.toLowerCase() === appPatientName;
      const docMatch =
        !doctorId ||
        !rec.doctor_id ||
        Number(rec.doctor_id) === Number(doctorId);
      return (pidMatch || pnameMatch) && docMatch;
    });

    if (legacyMatches.length === 0) return null;
    const exactReason = legacyMatches.find(
      (rec) => appReason && (rec.reason || '').trim().toLowerCase() === appReason
    );
    return exactReason || legacyMatches[legacyMatches.length - 1];
  };

  const handleOpenAddSlotModal = () => {
    setAddSlotForm({
      workdate: selectedDate,
      startShift: '08:00',
      endShift: '17:00',
      durationMinutes: 60,
    });
    setShowAddSlotModal(true);
  };

  const handleCreateSlots = async (e) => {
    e.preventDefault();
    if (!doctorId) {
      showToast?.('Không xác định được mã bác sĩ.', 'error');
      return;
    }
    const ensureSeconds = (t) => (t.length === 5 ? `${t}:00` : t);
    setSavingSlot(true);
    try {
      await slotApi.create({
        doctorId: Number(doctorId),
        workdate: addSlotForm.workdate,
        startShift: ensureSeconds(addSlotForm.startShift),
        endShift: ensureSeconds(addSlotForm.endShift),
        durationMinutes: Number(addSlotForm.durationMinutes),
      });
      setSelectedDate(addSlotForm.workdate);
      setShowAddSlotModal(false);
      await loadAllDoctorData(doctorId);
      showToast?.('Đã thêm các khung giờ khám mới.');
    } catch (err) {
      showToast?.(err.message || 'Không thể thêm khung giờ.', 'error');
    } finally {
      setSavingSlot(false);
    }
  };

  const handleLockSlot = async (slotId) => {
    try {
      await slotApi.delete(slotId);
      await loadAllDoctorData(doctorId);
      showToast?.('Đã khóa khung giờ bận.');
    } catch (err) {
      showToast?.(err.message || 'Không thể khóa khung giờ.', 'error');
    }
  };

  const handleConfirmAppointment = async (appointmentId) => {
    if (!doctorId || !appointmentId) return;
    setBusyAppointmentId(appointmentId);
    try {
      await doctorApi.confirmAppointment(Number(doctorId), appointmentId);
      await loadAllDoctorData(doctorId);
      showToast?.('Đã xác nhận lịch khám với bệnh nhân.');
    } catch (err) {
      showToast?.(err.message || 'Không thể xác nhận lịch khám.', 'error');
    } finally {
      setBusyAppointmentId(null);
    }
  };

  const handleCompleteAppointment = async (appointmentId) => {
    if (!doctorId || !appointmentId) return;
    setBusyAppointmentId(appointmentId);
    try {
      await doctorApi.completeAppointment(Number(doctorId), appointmentId);
      await loadAllDoctorData(doctorId);
      showToast?.('Đã hoàn thành khám! Slot đã được mở lại để nhận lịch mới.');
    } catch (err) {
      showToast?.(err.message || 'Không thể hoàn thành lịch khám.', 'error');
    } finally {
      setBusyAppointmentId(null);
    }
  };

  const handleRejectAppointment = async (appointmentId) => {
    if (!doctorId || !appointmentId) return;
    setBusyAppointmentId(appointmentId);
    try {
      await doctorApi.rejectAppointment(Number(doctorId), appointmentId);
      await loadAllDoctorData(doctorId);
      showToast?.('Đã từ chối / chuyển lịch khám và giải phóng slot.');
    } catch (err) {
      showToast?.(err.message || 'Không thể từ chối lịch khám.', 'error');
    } finally {
      setBusyAppointmentId(null);
    }
  };

  const handleOpenExamModal = (app) => {
    const existing = findExistingRecord(app);
    setExamTarget(app);
    setExamForm({
      medical_recordId: existing ? existing.medical_id || existing.medical_recordId : null,
      diagnosis: existing?.diagnosis || '',
      prescription: existing?.prescription || '',
      note: existing?.note || '',
      followUpDate: existing?.followUpDate || '',
      examFee: existing?.examFee != null ? String(existing.examFee) : '',
      medicineFee: existing?.medicineFee != null ? String(existing.medicineFee) : '',
      confirmAllergyOverride: Boolean(existing?.allergyWarningConfirmed),
    });
  };

  const handleOpenPatientMetrics = async (patientUserId, patientName) => {
    if (!patientUserId) return;
    setPatientMetricsModal({ patientName, loading: true, items: [] });
    try {
      const res = await healthMetricsApi.getByPatient(patientUserId);
      setPatientMetricsModal({
        patientName,
        loading: false,
        items: Array.isArray(res.data) ? res.data : [],
      });
    } catch (err) {
      setPatientMetricsModal(null);
      showToast?.(err.message || 'Không thể tải chỉ số sức khỏe của bệnh nhân.', 'error');
    }
  };

  const handleSaveExamRecord = async (e) => {
    e.preventDefault();
    if (!examTarget) return;
    if (!examForm.diagnosis.trim() || !examForm.prescription.trim()) {
      showToast?.('Vui lòng nhập đầy đủ chẩn đoán và đơn thuốc.', 'error');
      return;
    }
    if (liveAllergyConflicts.length > 0 && !examForm.confirmAllergyOverride) {
      showToast?.(
        `Đơn thuốc khớp tiền sử dị ứng (${liveAllergyConflicts.join(', ')}). Vui lòng xác nhận trước khi lưu.`,
        'error'
      );
      return;
    }

    setSavingExam(true);
    try {
      const patientId = examTarget.patient_id || examTarget.user?.user_id || null;
      const patientUsername =
        examTarget.patientName || examTarget.user?.username || 'Bệnh nhân';

      const payload = {
        appointmentId: examTarget.appoinments_id,
        appoinmentId: examTarget.appoinments_id,
        patient_id: patientId ? Number(patientId) : null,
        username: patientUsername,
        doctorId: doctorId ? Number(doctorId) : null,
        doctorUsername: doctorInfo?.username || currentUser,
        reason: examTarget.reason || '',
        diagnosis: examForm.diagnosis.trim(),
        treatment: '',
        prescription: examForm.prescription.trim(),
        note: examForm.note.trim(),
        followUpDate: examForm.followUpDate || null,
        examFee: examForm.examFee !== '' ? Number(examForm.examFee) : null,
        medicineFee: examForm.medicineFee !== '' ? Number(examForm.medicineFee) : null,
        confirmAllergyOverride: examForm.confirmAllergyOverride,
      };

      if (examForm.medical_recordId) {
        await medicalRecordsApi.update({
          ...payload,
          medical_recordId: examForm.medical_recordId,
        });
      } else {
        await medicalRecordsApi.create(payload);
      }

      if (examTarget.status !== 'COMPLETED') {
        await appointmentApi.update({
          appoinmentId: examTarget.appoinments_id,
          status: 'COMPLETED',
        });
      }

      setExamTarget(null);
      await loadAllDoctorData(doctorId);
      showToast?.('Đã lưu phiếu khám và mở lại slot để nhận lịch tiếp theo.');
    } catch (err) {
      showToast?.(err.message || 'Không thể lưu phiếu khám.', 'error');
    } finally {
      setSavingExam(false);
    }
  };

  const renderAppointmentStatusBadge = (status) => {
    if (status === 'COMPLETED') {
      return <span className="badge badge-completed">Đã khám</span>;
    }
    if (isPendingStatus(status)) {
      return <span className="badge badge-empty">Chờ xác nhận</span>;
    }
    return <span className="badge badge-confirmed">Đã xác nhận</span>;
  };

  return (
    <div className="page-stack">
      {/* Header */}
      <div className="page-header">
        <div>
          <h1 className="page-title">Trang Slot Bác Sĩ</h1>
          <p className="page-subtitle">
            BS. {doctorInfo?.username || currentUser} •{' '}
            {doctorInfo?.specialty || 'Chuyên khoa'}
          </p>
        </div>

        <button
          type="button"
          className="btn btn-secondary btn-sm"
          onClick={() => doctorId && loadAllDoctorData(doctorId)}
          disabled={loading}
        >
          <RefreshCw size={14} />
          <span>Làm mới</span>
        </button>
      </div>

      {/* ==================== KHUNG GIỜ LÀM VIỆC NỐI VỚI LỊCH KHÁM ==================== */}
      <section className="card">
        <div className="card-header">
          <div>
            <h2 className="card-title">
              Khung giờ làm việc ({formatDateVN(selectedDate)})
            </h2>
          </div>

          <div style={{ display: 'flex', alignItems: 'center', gap: '10px', flexWrap: 'wrap' }}>
            <input
              type="date"
              className="form-control"
              style={{ width: '165px', height: '36px' }}
              value={selectedDate}
              onChange={(e) => setSelectedDate(e.target.value)}
              aria-label="Chọn ngày làm việc"
            />
            <button
              type="button"
              className="btn btn-primary btn-sm"
              onClick={handleOpenAddSlotModal}
              disabled={!doctorId}
            >
              <Plus size={15} />
              <span>Thêm nhanh khung giờ</span>
            </button>
          </div>
        </div>

        {loading && daySlots.length === 0 ? (
          <div className="empty-box">Đang tải danh sách khung giờ...</div>
        ) : daySlots.length === 0 ? (
          <div className="empty-box">
            Chưa có khung giờ nào trong ngày {formatDateVN(selectedDate)}. Bấm{' '}
            <strong>Thêm nhanh khung giờ</strong> để mở lịch tiếp nhận bệnh nhân (mỗi ca 1 tiếng).
          </div>
        ) : (
          <div className="doctor-slots-grid">
            {daySlots.map((slot) => {
              const id = slot.DoctorSlot_Id || slot.doctorSlot_Id || slot.id;
              const isBooked = slot.book === true;
              const isLocked = slot.active === false;
              const matchedApp = findActiveAppointmentForSlot(slot);
              const completedCount = countCompletedForSlot(slot);
              const isPendingApp = matchedApp && isPendingStatus(matchedApp.status);
              const isBusy = matchedApp && busyAppointmentId === matchedApp.appoinments_id;

              return (
                <div
                  key={id}
                  className={`doctor-slot-card ${
                    isBooked ? 'is-booked' : isLocked ? 'is-locked' : ''
                  }`}
                >
                  <div className="doctor-slot-top">
                    <span className="slot-time">
                      {formatTimeShort(slot.startTime)} - {formatTimeShort(slot.endTime)}
                    </span>
                    {isLocked ? (
                      <span className="badge badge-neutral">Đã khóa</span>
                    ) : isPendingApp ? (
                      <span className="badge badge-empty">Chờ xác nhận</span>
                    ) : isBooked ? (
                      <span className="badge badge-confirmed">Đã xác nhận</span>
                    ) : (
                      <span className="badge badge-completed">Có thể nhận lịch</span>
                    )}
                  </div>

                  <div className="doctor-slot-bottom" style={{ flexWrap: 'wrap' }}>
                    <span style={{ fontSize: '13px', color: 'var(--text-secondary)' }}>
                      {isBooked
                        ? matchedApp
                          ? `BN: ${matchedApp.patientName || matchedApp.user?.username || 'Đã đặt'}`
                          : 'Đã có bệnh nhân đặt'
                        : completedCount > 0
                        ? `Đã khám ${completedCount} ca • Sẵn sàng nhận lịch`
                        : 'Trống • Sẵn sàng nhận lịch'}
                    </span>

                    {!isBooked && !isLocked && (
                      <button
                        type="button"
                        className="btn btn-danger-outline btn-sm"
                        onClick={() => handleLockSlot(id)}
                        title="Khóa slot bận"
                      >
                        <Lock size={13} />
                        <span>Khóa slot</span>
                      </button>
                    )}

                    {isBooked && matchedApp && isPendingApp && (
                      <div style={{ display: 'flex', gap: '6px', flexWrap: 'wrap' }}>
                        <button
                          type="button"
                          className="btn btn-primary btn-sm"
                          disabled={isBusy}
                          onClick={() => handleConfirmAppointment(matchedApp.appoinments_id)}
                        >
                          <Check size={13} />
                          <span>Xác nhận lịch khám</span>
                        </button>
                        <button
                          type="button"
                          className="btn btn-danger-outline btn-sm"
                          disabled={isBusy}
                          onClick={() => handleRejectAppointment(matchedApp.appoinments_id)}
                        >
                          <span>Từ chối</span>
                        </button>
                      </div>
                    )}

                    {isBooked && matchedApp && !isPendingApp && (
                      <div style={{ display: 'flex', gap: '6px', flexWrap: 'wrap' }}>
                        <button
                          type="button"
                          className="btn btn-outline-primary btn-sm"
                          disabled={isBusy}
                          onClick={() => handleCompleteAppointment(matchedApp.appoinments_id)}
                        >
                          <span>Khám xong</span>
                        </button>
                      </div>
                    )}
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </section>

      {/* ==================== DANH SÁCH BỆNH NHÂN THEO CHUYÊN NGÀNH ==================== */}
      <section className="card">
        <div className="card-header">
          <h2 className="card-title">
            Danh sách bệnh nhân • {doctorInfo?.specialty || 'Chuyên khoa'}
          </h2>

          <div className="segmented-tabs">
            <button
              type="button"
              className={`segmented-tab ${patientScope === 'day' ? 'active' : ''}`}
              onClick={() => setPatientScope('day')}
            >
              Trong ngày
            </button>
            <button
              type="button"
              className={`segmented-tab ${patientScope === 'all' ? 'active' : ''}`}
              onClick={() => setPatientScope('all')}
            >
              Tất cả
            </button>
          </div>
        </div>

        {activeAppointments.length === 0 ? (
          <div className="empty-box">
            {patientScope === 'day'
              ? `Chưa có bệnh nhân đặt lịch trong ngày ${formatDateVN(selectedDate)}.`
              : 'Chưa có bệnh nhân đặt lịch.'}
          </div>
        ) : (
          <div className="table-wrap">
            <table className="clean-table">
                <thead>
                  <tr>
                    <th>Khung giờ</th>
                    <th>Bệnh nhân (Tuổi / Cân nặng)</th>
                    <th>Triệu chứng &amp; Dị ứng</th>
                    <th>Trạng thái</th>
                    <th style={{ textAlign: 'right' }}>Thao tác</th>
                  </tr>
                </thead>
                <tbody>
                  {activeAppointments.map((app) => {
                    const isCompleted = app.status === 'COMPLETED';
                    const isPending = isPendingStatus(app.status);
                    const isBusy = busyAppointmentId === app.appoinments_id;
                    const existingRecord = findExistingRecord(app);
                    const patientDisplay =
                      app.patientName ||
                      app.user?.full_name ||
                      app.user?.username ||
                      'Bệnh nhân';

                    return (
                      <tr key={app.appoinments_id}>
                        <td data-label="Khung giờ" className="code-cell">
                          {formatTimeShort(app.startTime)} • {formatDateVN(app.date)}
                        </td>
                        <td data-label="Bệnh nhân">
                          <div><strong>{patientDisplay}</strong></div>
                          <div className="td-muted">
                            Tuổi: {formatPatientAge(app)}
                            {app.patientWeightKg != null ? ` · Nặng: ${app.patientWeightKg} kg` : ''}
                          </div>
                        </td>
                        <td data-label="Triệu chứng & Dị ứng" className="symptom-cell">
                          <div>{app.reason || 'Không có mô tả'}</div>
                          {app.emergencyWarning && (
                            <div style={{ marginTop: '4px' }}>
                              <span className="emergency-badge">
                                <AlertTriangle size={12} />
                                <span>
                                  Cảnh báo nguy hiểm
                                  {app.emergencySymptoms ? `: ${app.emergencySymptoms}` : ''}
                                </span>
                              </span>
                            </div>
                          )}
                          {app.patientAllergies && (
                            <div style={{ marginTop: '4px' }}>
                              <span className="allergy-badge">
                                Dị ứng: {app.patientAllergies}
                              </span>
                            </div>
                          )}
                        </td>
                        <td data-label="Trạng thái">
                          <div>{renderAppointmentStatusBadge(app.status)}</div>
                          {existingRecord?.followUpDate && (
                            <div className="td-muted" style={{ marginTop: '4px' }}>
                              Tái khám: <strong>{formatDateVN(existingRecord.followUpDate)}</strong>
                            </div>
                          )}
                        </td>
                        <td className="actions-cell">
                          {app.childProfileId != null && (
                            <button
                              type="button"
                              className="btn btn-secondary btn-sm"
                              onClick={() =>
                                setVaccinationChild({
                                  id: app.childProfileId,
                                  name: patientDisplay,
                                })
                              }
                            >
                              <Syringe size={13} />
                              <span>Lịch tiêm</span>
                            </button>
                          )}
                          {(app.user?.user_id || app.patient_id) && (
                            <button
                              type="button"
                              className="btn btn-secondary btn-sm"
                              onClick={() =>
                                handleOpenPatientMetrics(
                                  app.user?.user_id || app.patient_id,
                                  patientDisplay
                                )
                              }
                            >
                              <Activity size={13} />
                              <span>Chỉ số HA/ĐH</span>
                            </button>
                          )}
                          {isPending ? (
                            <>
                              <button
                                type="button"
                                className="btn btn-primary btn-sm"
                                disabled={isBusy}
                                onClick={() => handleConfirmAppointment(app.appoinments_id)}
                              >
                                Xác nhận lịch khám
                              </button>
                              <button
                                type="button"
                                className="btn btn-danger-outline btn-sm"
                                disabled={isBusy}
                                onClick={() => handleRejectAppointment(app.appoinments_id)}
                              >
                                Từ chối
                              </button>
                            </>
                          ) : isCompleted ? (
                            <>
                              <button
                                type="button"
                                className="btn btn-outline-primary btn-sm"
                                onClick={() => handleOpenExamModal(app)}
                              >
                                Xem / Sửa phiếu khám
                              </button>
                              {existingRecord && (
                                <button
                                  type="button"
                                  className="btn btn-secondary btn-sm"
                                  onClick={() =>
                                    setPrintContext({ record: existingRecord, appointment: app })
                                  }
                                >
                                  <Printer size={13} />
                                  <span>In Đơn / Phiếu thu</span>
                                </button>
                              )}
                            </>
                          ) : (
                            <>
                              <button
                                type="button"
                                className="btn btn-primary btn-sm"
                                disabled={isBusy}
                                onClick={() => handleOpenExamModal(app)}
                              >
                                Lập phiếu khám
                              </button>
                              {existingRecord && (
                                <button
                                  type="button"
                                  className="btn btn-secondary btn-sm"
                                  onClick={() =>
                                    setPrintContext({ record: existingRecord, appointment: app })
                                  }
                                >
                                  <Printer size={13} />
                                  <span>In</span>
                                </button>
                              )}
                              <button
                                type="button"
                                className="btn btn-outline-primary btn-sm"
                                disabled={isBusy}
                                onClick={() => handleCompleteAppointment(app.appoinments_id)}
                              >
                                Khám xong
                              </button>
                            </>
                          )}
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
            </table>
          </div>
        )}
      </section>

      {/* ==================== MODAL THÊM NHANH KHUNG GIỜ ==================== */}
      {showAddSlotModal && (
        <div className="modal-backdrop" role="dialog" aria-modal="true">
          <div className="modal-box" style={{ maxWidth: '460px' }}>
            <div className="modal-header">
              <h3 className="modal-title">Thêm khung giờ khám</h3>
              <button
                type="button"
                className="input-icon-btn"
                style={{ position: 'static' }}
                onClick={() => setShowAddSlotModal(false)}
                aria-label="Đóng"
              >
                <X size={18} />
              </button>
            </div>

            <form onSubmit={handleCreateSlots} className="form-stack">
              <div className="form-grid-2">
                <div className="form-field">
                  <label className="form-label" htmlFor="slotWorkDate">
                    Ngày làm việc
                  </label>
                  <input
                    id="slotWorkDate"
                    type="date"
                    className="form-control"
                    value={addSlotForm.workdate}
                    onChange={(e) =>
                      setAddSlotForm({ ...addSlotForm, workdate: e.target.value })
                    }
                    required
                  />
                </div>

                <div className="form-field">
                  <label className="form-label" htmlFor="slotDuration">
                    Khoảng cách mỗi khung giờ
                  </label>
                  <select
                    id="slotDuration"
                    className="form-control"
                    value={addSlotForm.durationMinutes}
                    onChange={(e) =>
                      setAddSlotForm({
                        ...addSlotForm,
                        durationMinutes: Number(e.target.value),
                      })
                    }
                  >
                    <option value={60}>60 phút (1 tiếng)</option>
                    <option value={45}>45 phút</option>
                    <option value={30}>30 phút</option>
                    <option value={90}>90 phút (1.5 tiếng)</option>
                    <option value={120}>120 phút (2 tiếng)</option>
                  </select>
                </div>
              </div>

              <div className="form-grid-2">
                <div className="form-field">
                  <label className="form-label" htmlFor="slotStartShift">
                    Giờ bắt đầu
                  </label>
                  <input
                    id="slotStartShift"
                    type="time"
                    className="form-control"
                    value={addSlotForm.startShift}
                    onChange={(e) =>
                      setAddSlotForm({ ...addSlotForm, startShift: e.target.value })
                    }
                    required
                  />
                </div>

                <div className="form-field">
                  <label className="form-label" htmlFor="slotEndShift">
                    Giờ kết thúc
                  </label>
                  <input
                    id="slotEndShift"
                    type="time"
                    className="form-control"
                    value={addSlotForm.endShift}
                    onChange={(e) =>
                      setAddSlotForm({ ...addSlotForm, endShift: e.target.value })
                    }
                    required
                  />
                </div>
              </div>

              <div className="modal-footer">
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  onClick={() => setShowAddSlotModal(false)}
                  disabled={savingSlot}
                >
                  Hủy
                </button>
                <button
                  type="submit"
                  className="btn btn-primary btn-sm"
                  disabled={savingSlot}
                >
                  {savingSlot ? 'Đang lưu...' : 'Tạo khung giờ'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* ==================== MODAL LẬP PHIẾU KHÁM ==================== */}
      {examTarget && (
        <div className="modal-backdrop" role="dialog" aria-modal="true">
          <div className="modal-box">
            <div className="modal-header">
              <h3 className="modal-title">
                Lập phiếu khám • #MED-{examTarget.appoinments_id}
              </h3>
              <button
                type="button"
                className="input-icon-btn"
                style={{ position: 'static' }}
                onClick={() => setExamTarget(null)}
                aria-label="Đóng"
              >
                <X size={18} />
              </button>
            </div>

            <div
              className="record-detail-item"
              style={{ marginBottom: '14px' }}
            >
              <div className="record-detail-label">Thông tin tiếp nhận lâm sàng</div>
              <div className="record-detail-value">
                <strong>
                  {examTarget.patientName ||
                    examTarget.user?.full_name ||
                    examTarget.user?.username ||
                    'Bệnh nhân'}
                </strong>{' '}
                • Tuổi: <strong>{formatPatientAge(examTarget)}</strong>
                {examTarget.patientWeightKg != null && (
                  <> • Cân nặng: <strong>{examTarget.patientWeightKg} kg</strong></>
                )}
                <br />
                Lịch hẹn #{examTarget.appoinments_id} • {formatTimeShort(examTarget.startTime)} ({formatDateVN(examTarget.date)})
                <br />
                Triệu chứng đã khai: {examTarget.reason || 'Không ghi chú'}
                <br />
                Tiền sử dị ứng:{' '}
                {examTarget.patientAllergies ? (
                  <strong style={{ color: '#B91C1C' }}>{examTarget.patientAllergies}</strong>
                ) : (
                  'Không ghi nhận'
                )}
              </div>
            </div>

            {examTarget.emergencyWarning && (
              <div className="inline-alert inline-alert-danger" style={{ marginBottom: '14px' }}>
                <AlertTriangle size={17} style={{ flexShrink: 0, marginTop: '2px' }} />
                <div>
                  <strong>Cảnh báo dấu hiệu nguy hiểm:</strong>{' '}
                  {examTarget.emergencySymptoms || 'Có triệu chứng cảnh báo cấp cứu'}
                </div>
              </div>
            )}

            <form onSubmit={handleSaveExamRecord} className="form-stack">
              <div className="form-field">
                <label className="form-label" htmlFor="examDiagnosis">
                  Chẩn đoán *
                </label>
                <input
                  id="examDiagnosis"
                  type="text"
                  className="form-control"
                  value={examForm.diagnosis}
                  onChange={(e) =>
                    setExamForm({ ...examForm, diagnosis: e.target.value })
                  }
                  placeholder="Nhập kết luận chẩn đoán..."
                  required
                />
              </div>

              <div className="form-field">
                <label className="form-label" htmlFor="examPrescription">
                  Đơn thuốc *
                </label>
                <textarea
                  id="examPrescription"
                  className="form-control"
                  value={examForm.prescription}
                  onChange={(e) =>
                    setExamForm({
                      ...examForm,
                      prescription: e.target.value,
                      confirmAllergyOverride: false,
                    })
                  }
                  placeholder="Tên thuốc, liều lượng và cách dùng..."
                  required
                />
              </div>

              {liveAllergyConflicts.length > 0 && (
                <div className="inline-alert inline-alert-danger" role="alert">
                  <AlertTriangle size={18} style={{ flexShrink: 0, marginTop: '2px' }} />
                  <div style={{ display: 'flex', flexDirection: 'column', gap: '8px' }}>
                    <div>
                      <strong>CẢNH BÁO DỊ ỨNG THUỐC:</strong> Đơn thuốc có chứa thành phần khớp với
                      tiền sử dị ứng (<strong>{liveAllergyConflicts.join(', ')}</strong>).
                    </div>
                    <div style={{ fontSize: '12.5px' }}>{ALLERGY_DISCLAIMER}</div>
                    <label style={{ display: 'flex', alignItems: 'center', gap: '8px', fontWeight: 700, cursor: 'pointer' }}>
                      <input
                        type="checkbox"
                        checked={examForm.confirmAllergyOverride}
                        onChange={(e) =>
                          setExamForm({
                            ...examForm,
                            confirmAllergyOverride: e.target.checked,
                          })
                        }
                      />
                      <span>Tôi (bác sĩ) đã kiểm tra và xác nhận vẫn lưu đơn thuốc này</span>
                    </label>
                  </div>
                </div>
              )}

              <div className="form-grid-2">
                <div className="form-field">
                  <label className="form-label" htmlFor="examFollowUpDate">
                    Ngày tái khám (không bắt buộc)
                  </label>
                  <input
                    id="examFollowUpDate"
                    type="date"
                    className="form-control"
                    min={examTarget.date || getTodayISO()}
                    value={examForm.followUpDate}
                    onChange={(e) =>
                      setExamForm({ ...examForm, followUpDate: e.target.value })
                    }
                  />
                </div>

                <div className="form-field">
                  <label className="form-label" htmlFor="examFeeInput">
                    Phí khám (VNĐ - để trống nếu chưa thu)
                  </label>
                  <input
                    id="examFeeInput"
                    type="number"
                    min="0"
                    step="1000"
                    className="form-control"
                    value={examForm.examFee}
                    onChange={(e) =>
                      setExamForm({ ...examForm, examFee: e.target.value })
                    }
                    placeholder="Nhập phí khám nếu có"
                  />
                </div>
              </div>

              <div className="form-field">
                <label className="form-label" htmlFor="medicineFeeInput">
                  Tiền thuốc (VNĐ - để trống nếu chưa tính)
                </label>
                <input
                  id="medicineFeeInput"
                  type="number"
                  min="0"
                  step="1000"
                  className="form-control"
                  value={examForm.medicineFee}
                  onChange={(e) =>
                    setExamForm({ ...examForm, medicineFee: e.target.value })
                  }
                  placeholder="Nhập tiền thuốc nếu có"
                />
              </div>

              <div className="form-field">
                <label className="form-label" htmlFor="examNote">
                  Lời dặn
                </label>
                <textarea
                  id="examNote"
                  className="form-control"
                  value={examForm.note}
                  onChange={(e) =>
                    setExamForm({ ...examForm, note: e.target.value })
                  }
                  placeholder="Hướng dẫn sinh hoạt, theo dõi tại nhà..."
                />
              </div>

              <div className="modal-footer">
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  onClick={() => setExamTarget(null)}
                  disabled={savingExam}
                >
                  Đóng
                </button>
                <button
                  type="submit"
                  className="btn btn-primary btn-sm"
                  disabled={savingExam}
                >
                  {savingExam ? 'Đang lưu...' : 'Lưu phiếu khám'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {vaccinationChild && (
        <ChildVaccinationModal
          childId={vaccinationChild.id}
          childName={vaccinationChild.name}
          onClose={() => setVaccinationChild(null)}
          showToast={showToast}
        />
      )}

      {patientMetricsModal && (
        <div className="modal-backdrop" role="dialog" aria-modal="true">
          <div className="modal-card" style={{ maxWidth: '640px' }}>
            <div className="modal-header">
              <h3 className="modal-title" style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                <Activity size={18} color="#0284C7" />
                <span>Chỉ số sức khỏe • {patientMetricsModal.patientName}</span>
              </h3>
              <button
                type="button"
                className="modal-close"
                onClick={() => setPatientMetricsModal(null)}
                aria-label="Đóng"
              >
                <X size={18} />
              </button>
            </div>

            {patientMetricsModal.loading ? (
              <div className="empty-box">Đang tải lịch sử huyết áp &amp; đường huyết...</div>
            ) : patientMetricsModal.items.length === 0 ? (
              <div className="empty-box">Bệnh nhân chưa ghi nhận chỉ số huyết áp hoặc đường huyết nào.</div>
            ) : (
              <div className="table-wrap">
                <table className="clean-table">
                  <thead>
                    <tr>
                      <th>Thời gian đo</th>
                      <th>Huyết áp</th>
                      <th>Đường huyết</th>
                      <th>Ghi chú</th>
                    </tr>
                  </thead>
                  <tbody>
                    {patientMetricsModal.items.map((m) => (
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
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}

            <div className="modal-footer">
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                onClick={() => setPatientMetricsModal(null)}
              >
                Đóng
              </button>
            </div>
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
