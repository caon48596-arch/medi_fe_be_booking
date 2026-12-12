import React, { useState, useEffect, useMemo } from 'react';
import { Clock, RefreshCw } from 'lucide-react';
import AppointmentTicketCard from './AppointmentTicketCard';
import {
  appointmentApi,
  doctorApi,
  slotApi,
} from '../services/api';

const SYMPTOM_CHIPS = [
  { id: 'fever-cough', label: 'Sốt / Ho / Đau họng', keywords: ['tai mũi họng', 'hô hấp', 'nội'] },
  { id: 'headache', label: 'Đau đầu / Chóng mặt', keywords: ['thần kinh', 'nội'] },
  { id: 'chest-bp', label: 'Đau ngực / Huyết áp', keywords: ['tim mạch'] },
  { id: 'stomach', label: 'Đau bụng / Tiêu hóa', keywords: ['nội', 'tiêu hóa', 'tổng quát'] },
  { id: 'pediatric', label: 'Khám nhi', keywords: ['nhi'] },
  { id: 'ortho', label: 'Cơ xương khớp', keywords: ['ngoại', 'xương khớp', 'chấn thương'] },
  { id: 'eye', label: 'Mắt / Thị lực', keywords: ['mắt'] },
  { id: 'general', label: 'Khám tổng quát', keywords: ['tổng quát', 'nội tiết', 'nội'] },
];

const RECENT_APPOINTMENTS_KEY = 'EMEDICAL_RECENT_APPOINTMENTS';
const LAST_PATIENT_KEY = 'EMEDICAL_LAST_PATIENT';
const MAX_RECENT_APPOINTMENTS = 5;

const loadLastPatient = () => {
  try {
    const raw = localStorage.getItem(LAST_PATIENT_KEY);
    if (!raw) return { patientName: '', phone: '' };
    const parsed = JSON.parse(raw);
    return {
      patientName: typeof parsed?.patientName === 'string' ? parsed.patientName : '',
      phone: typeof parsed?.phone === 'string' ? parsed.phone : '',
    };
  } catch {
    return { patientName: '', phone: '' };
  }
};

const loadRecentAppointments = () => {
  try {
    const raw = localStorage.getItem(RECENT_APPOINTMENTS_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed.slice(0, MAX_RECENT_APPOINTMENTS) : [];
  } catch {
    return [];
  }
};

const DEFAULT_SPECIALTIES = [
  'Khoa Tim Mạch',
  'Khoa Nhi & Tiêm Chủng',
  'Khoa Nội Tiết & Tiểu Đường',
  'Khoa Thận & Tiết Niệu',
  'Khoa Ngoại Tổng Quát',
  'Khoa Thần Kinh',
  'Khoa Tai Mũi Họng',
  'Khoa Mắt',
];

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

const matchesSpecialty = (docSpecialty, selectedSpecialty) => {
  if (selectedSpecialty === 'ALL') return true;
  const spec = (docSpecialty || '').trim().toLowerCase();
  const target = selectedSpecialty.trim().toLowerCase();
  const stripped = target.replace(/^khoa\s+/, '').trim();
  return spec === target || spec.includes(stripped);
};

export default function UserSection({
  activeView,
  setActiveView,
  showToast,
}) {
  const isLookupView = activeView === 'patient-lookup';
  const isBookingView = !isLookupView;

  const initialPatient = useMemo(() => loadLastPatient(), []);

  // Thông tin bệnh nhân đặt lịch không cần đăng nhập
  const [guestName, setGuestName] = useState(initialPatient.patientName);
  const [guestPhone, setGuestPhone] = useState(initialPatient.phone);
  const [guestEmail, setGuestEmail] = useState('');
  const [lastBookedAppointment, setLastBookedAppointment] = useState(null);
  const [recentAppointments, setRecentAppointments] = useState(loadRecentAppointments);

  // Tra cứu & hủy lịch hẹn công khai
  const [lookupPhone, setLookupPhone] = useState('');
  const [lookupCode, setLookupCode] = useState('');
  const [lookupLoading, setLookupLoading] = useState(false);
  const [lookupResult, setLookupResult] = useState(null);
  const [lookupError, setLookupError] = useState('');
  const [lookupCancelling, setLookupCancelling] = useState(false);
  const [rescheduleOpen, setRescheduleOpen] = useState(false);
  const [rescheduleSlotId, setRescheduleSlotId] = useState(null);
  const [rescheduleSubmitting, setRescheduleSubmitting] = useState(false);

  // Bộ lọc đặt lịch (chỉ chọn chuyên khoa, ngày khám & khung giờ)
  const [doctors, setDoctors] = useState([]);
  const [selectedSpecialty, setSelectedSpecialty] = useState('ALL');
  const [selectedSymptomChip, setSelectedSymptomChip] = useState(null);
  const [selectedDate, setSelectedDate] = useState(getTodayISO);

  // Slots trong ngày
  const [dbSlots, setDbSlots] = useState([]);
  const [loadingSlots, setLoadingSlots] = useState(false);
  const [selectedSlotId, setSelectedSlotId] = useState(null);
  const [selectedSlotTime, setSelectedSlotTime] = useState('');
  const [symptom, setSymptom] = useState('');
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    loadBookingMetadata();
  }, []);

  const loadBookingMetadata = async () => {
    setLoadingSlots(true);
    try {
      const [docsRes, slotsRes] = await Promise.all([
        doctorApi.getAll(),
        slotApi.read(),
      ]);
      setDoctors(Array.isArray(docsRes.data) ? docsRes.data : []);
      setDbSlots(Array.isArray(slotsRes.data) ? slotsRes.data : []);
    } catch (err) {
      showToast?.(err.message || 'Không tải được khung giờ khám.', 'error');
    } finally {
      setLoadingSlots(false);
    }
  };

  const loadAllSlots = async () => {
    setLoadingSlots(true);
    try {
      const res = await slotApi.read();
      setDbSlots(Array.isArray(res.data) ? res.data : []);
    } catch {
      setDbSlots([]);
    } finally {
      setLoadingSlots(false);
    }
  };

  const doctorMap = useMemo(() => {
    const map = new Map();
    doctors.forEach((doc) => {
      if (doc.doctor_id != null) {
        map.set(Number(doc.doctor_id), doc);
      }
    });
    return map;
  }, [doctors]);

  const specialtyOptions = useMemo(() => {
    const set = new Set(DEFAULT_SPECIALTIES);
    doctors.forEach((doc) => {
      if (doc.specialty && doc.specialty.trim()) {
        set.add(doc.specialty.trim());
      }
    });
    return Array.from(set);
  }, [doctors]);

  const handleSpecialtyChange = (nextSpec) => {
    setSelectedSpecialty(nextSpec);
    setSelectedSlotId(null);
    setSelectedSlotTime('');
  };

  const handleSymptomChipClick = (chip) => {
    if (!chip) {
      setSelectedSymptomChip(null);
      handleSpecialtyChange('ALL');
      return;
    }
    setSelectedSymptomChip(chip.id);
    const matched = specialtyOptions.find((spec) => {
      const lower = spec.toLowerCase();
      return chip.keywords.some((kw) => lower.includes(kw));
    });
    handleSpecialtyChange(matched || 'ALL');
    if (!symptom.trim()) {
      setSymptom(chip.label);
    }
  };

  // Nhóm các slot hợp lệ theo khung giờ trong ngày để bệnh nhân chỉ chọn khung giờ, không chọn bác sĩ
  const groupedDaySlots = useMemo(() => {
    const filtered = dbSlots.filter((slot) => {
      const slotDate = slot.workDate || slot.date;
      if (slotDate !== selectedDate) return false;
      if (slot.active === false) return false;

      const docObj =
        slot.doctor ||
        (slot.doctor_id != null ? doctorMap.get(Number(slot.doctor_id)) : null);
      return matchesSpecialty(docObj?.specialty, selectedSpecialty);
    });

    const groups = new Map();
    filtered.forEach((slot) => {
      const start = formatTimeShort(slot.startTime);
      const end = formatTimeShort(slot.endTime);
      const timeKey = `${start} - ${end}`;
      const slotId = slot.DoctorSlot_Id || slot.doctorSlot_Id || slot.id;
      const docObj =
        slot.doctor ||
        (slot.doctor_id != null ? doctorMap.get(Number(slot.doctor_id)) : null);

      if (!groups.has(timeKey)) {
        groups.set(timeKey, {
          timeKey,
          start,
          end,
          availableSlotId: null,
          availableSpecialty: null,
          totalCount: 0,
          availableCount: 0,
        });
      }

      const entry = groups.get(timeKey);
      entry.totalCount += 1;
      if (slot.book !== true && slot.active !== false) {
        entry.availableCount += 1;
        if (!entry.availableSlotId) {
          entry.availableSlotId = slotId;
          entry.availableSpecialty = docObj?.specialty || null;
        }
      }
    });

    return Array.from(groups.values()).sort((a, b) =>
      String(a.start).localeCompare(String(b.start))
    );
  }, [dbSlots, selectedDate, selectedSpecialty, doctorMap]);

  const handleBookAppointment = async (e) => {
    e.preventDefault();
    if (!guestName.trim()) {
      showToast?.('Vui lòng nhập họ và tên bệnh nhân.', 'error');
      return;
    }
    const digits = guestPhone.replace(/[^0-9]/g, '');
    if (digits.length < 8) {
      showToast?.('Vui lòng nhập số điện thoại hợp lệ (tối thiểu 8 chữ số).', 'error');
      return;
    }
    if (!selectedSlotId) {
      showToast?.('Vui lòng chọn ngày và khung giờ khám còn trống.', 'error');
      return;
    }
    if (!symptom.trim()) {
      showToast?.('Vui lòng nhập triệu chứng hiện tại.', 'error');
      return;
    }

    const chosenGroup = groupedDaySlots.find(
      (g) => String(g.availableSlotId) === String(selectedSlotId)
    );

    const resolvedSpecialty =
      selectedSpecialty !== 'ALL'
        ? selectedSpecialty
        : chosenGroup?.availableSpecialty || 'Đa khoa';

    setSubmitting(true);
    try {
      const res = await appointmentApi.publicBook({
        patientName: guestName.trim(),
        phone: guestPhone.trim(),
        email: guestEmail.trim() || null,
        specialty: resolvedSpecialty,
        date: selectedDate,
        startTime: selectedSlotTime.split(' - ')[0],
        slotId: Number(selectedSlotId),
        reason: symptom.trim(),
      });

      const bookedData = res.data || {};
      const resolvedDoctor = bookedData.doctorUsername
        ? `BS. ${bookedData.doctorUsername}`
        : 'Hệ thống sắp xếp';
      const slotTimeLabel = selectedSlotTime || formatTimeShort(bookedData.startTime);

      if (bookedData.appoinments_id) {
        const entry = {
          appointmentId: bookedData.appoinments_id,
          phone: bookedData.phone || guestPhone.trim(),
          patientName: bookedData.patientName || guestName.trim(),
          doctorName: resolvedDoctor,
          specialty: resolvedSpecialty,
          date: bookedData.date || selectedDate,
          slotTime: slotTimeLabel,
          createdAt: new Date().toISOString(),
        };

        setRecentAppointments((prev) => {
          const next = [
            entry,
            ...prev.filter((item) => String(item.appointmentId) !== String(entry.appointmentId)),
          ].slice(0, MAX_RECENT_APPOINTMENTS);
          try {
            localStorage.setItem(RECENT_APPOINTMENTS_KEY, JSON.stringify(next));
          } catch {
            // Ignore storage quota errors
          }
          return next;
        });
      }

      try {
        localStorage.setItem(
          LAST_PATIENT_KEY,
          JSON.stringify({
            patientName: guestName.trim(),
            phone: guestPhone.trim(),
          })
        );
      } catch {
        // Ignore storage quota errors
      }

      setLastBookedAppointment(
        res.data ? { ...res.data, resolvedSpecialty, resolvedSlotTime: slotTimeLabel } : null
      );
      setLookupPhone(guestPhone.trim());
      if (res.data?.appoinments_id) {
        setLookupCode(String(res.data.appoinments_id));
      }
      setGuestEmail('');
      setSymptom('');
      setSelectedSlotId(null);
      setSelectedSlotTime('');
      await loadAllSlots();
      showToast?.(
        res.data?.appoinments_id
          ? `Đặt lịch thành công! Mã lịch hẹn của bạn là #${res.data.appoinments_id}.`
          : 'Đặt lịch khám thành công!'
      );
    } catch (err) {
      showToast?.(err.message || 'Không thể đặt lịch khám.', 'error');
      await loadAllSlots();
    } finally {
      setSubmitting(false);
    }
  };

  const performLookup = async (codeValue, phoneValue) => {
    const trimmedCode = String(codeValue).trim().replace(/^#/, '');
    const trimmedPhone = String(phoneValue).trim();
    if (!trimmedPhone || !trimmedCode || Number.isNaN(Number(trimmedCode))) {
      setLookupError('Vui lòng nhập đúng số điện thoại và mã lịch hẹn (dạng số).');
      return;
    }
    setLookupLoading(true);
    setLookupError('');
    setRescheduleOpen(false);
    setRescheduleSlotId(null);
    try {
      const res = await appointmentApi.publicLookup(Number(trimmedCode), trimmedPhone);
      setLookupResult(res.data || null);
    } catch (err) {
      setLookupResult(null);
      setLookupError(err.message || 'Không tìm thấy lịch hẹn khớp thông tin đã nhập.');
    } finally {
      setLookupLoading(false);
    }
  };

  const handlePublicLookup = async (e) => {
    e.preventDefault();
    await performLookup(lookupCode, lookupPhone);
  };

  const handleSelectRecentLookup = (item) => {
    setLookupPhone(item.phone || '');
    setLookupCode(String(item.appointmentId || ''));
    performLookup(item.appointmentId, item.phone);
  };

  const handlePublicCancel = async () => {
    if (!lookupResult) return;
    setLookupCancelling(true);
    try {
      const res = await appointmentApi.publicCancel(
        Number(lookupResult.appoinments_id),
        lookupPhone.trim()
      );
      setLookupResult(res.data || { ...lookupResult, status: 'CANCELLED' });
      setRescheduleOpen(false);
      await loadAllSlots();
      showToast?.('Đã hủy lịch hẹn thành công.');
    } catch (err) {
      showToast?.(err.message || 'Không thể hủy lịch hẹn.', 'error');
    } finally {
      setLookupCancelling(false);
    }
  };

  const rescheduleAvailableSlots = useMemo(() => {
    if (!lookupResult) return [];
    const todayIso = getTodayISO();
    const targetDocId =
      lookupResult.doctor_id ?? lookupResult.doctor?.doctor_id ?? null;
    const targetDocUsername = lookupResult.doctorUsername || lookupResult.doctor?.username;
    const currentSlotId = lookupResult.doctorSlot_id ?? lookupResult.doctorSlot?.DoctorSlot_Id;

    return dbSlots
      .filter((slot) => {
        if (slot.active === false || slot.book === true) return false;
        const slotId = slot.DoctorSlot_Id || slot.doctorSlot_Id || slot.id;
        if (currentSlotId != null && String(slotId) === String(currentSlotId)) return false;

        const slotDate = slot.workDate || slot.date;
        if (!slotDate || slotDate < todayIso) return false;

        const docObj =
          slot.doctor ||
          (slot.doctor_id != null ? doctorMap.get(Number(slot.doctor_id)) : null);
        const slotDocId = docObj?.doctor_id ?? slot.doctor_id;
        const slotDocUsername = docObj?.username;

        if (targetDocId != null && slotDocId != null) {
          return Number(slotDocId) === Number(targetDocId);
        }
        if (targetDocUsername && slotDocUsername) {
          return slotDocUsername === targetDocUsername;
        }
        return true;
      })
      .sort((a, b) => {
        const dA = a.workDate || a.date || '';
        const dB = b.workDate || b.date || '';
        if (dA !== dB) return dA.localeCompare(dB);
        return String(a.startTime || '').localeCompare(String(b.startTime || ''));
      });
  }, [lookupResult, dbSlots, doctorMap]);

  const handleConfirmReschedule = async () => {
    if (!lookupResult || !rescheduleSlotId) return;
    setRescheduleSubmitting(true);
    try {
      const res = await appointmentApi.publicReschedule(
        Number(lookupResult.appoinments_id),
        lookupPhone.trim(),
        Number(rescheduleSlotId)
      );
      const updated = res.data || lookupResult;
      setLookupResult(updated);
      setRescheduleOpen(false);
      setRescheduleSlotId(null);

      // Cập nhật lịch gần đây trong localStorage
      setRecentAppointments((prev) => {
        const next = prev.map((item) =>
          String(item.appointmentId) === String(updated.appoinments_id)
            ? {
                ...item,
                date: updated.date || item.date,
                slotTime: formatTimeShort(updated.startTime),
              }
            : item
        );
        try {
          localStorage.setItem(RECENT_APPOINTMENTS_KEY, JSON.stringify(next));
        } catch {
          // Ignore storage errors
        }
        return next;
      });

      await loadAllSlots();
      showToast?.('Đổi giờ khám thành công!');
    } catch (err) {
      showToast?.(err.message || 'Không thể đổi giờ khám.', 'error');
      await loadAllSlots();
    } finally {
      setRescheduleSubmitting(false);
    }
  };

  const getStatusBadge = (status) => {
    if (status === 'COMPLETED') {
      return <span className="badge badge-completed">Đã khám</span>;
    }
    if (status === 'CANCELLED' || (status && status.startsWith('REJECT'))) {
      return <span className="badge badge-cancelled">Đã hủy</span>;
    }
    if (status === 'PENDING' || status === 'REASSIGNED_PENDING') {
      return <span className="badge badge-empty">Chờ bác sĩ xác nhận</span>;
    }
    return <span className="badge badge-confirmed">Đã xác nhận</span>;
  };

  const resolveDoctorDisplay = (app) => {
    const docObj =
      app.doctor ||
      doctors.find(
        (d) =>
          Number(d.doctor_id) === Number(app.doctor_id) ||
          d.username === app.doctorUsername
      );
    const name = app.doctorUsername || docObj?.username;
    const specialty = docObj?.specialty || 'Chuyên khoa';
    return { name: name ? `BS. ${name}` : 'Hệ thống sắp xếp', specialty };
  };

  return (
    <div className="page-stack">
      {/* Page Header & Switcher */}
      <div className="page-header">
        <div>
          <h1 className="page-title">
            {isLookupView ? 'Tra cứu & Hủy lịch hẹn' : 'Đặt lịch khám bệnh'}
          </h1>
          <p className="page-subtitle">
            {isLookupView
              ? 'Nhập số điện thoại và mã lịch hẹn để kiểm tra trạng thái hoặc hủy lịch'
              : 'Chọn chuyên khoa, ngày khám và khung giờ phù hợp — không cần đăng nhập'}
          </p>
        </div>

        <div className="segmented-tabs" role="tablist">
          <button
            type="button"
            role="tab"
            aria-selected={isBookingView}
            className={`segmented-tab ${isBookingView ? 'active' : ''}`}
            onClick={() => {
              setActiveView('patient-booking');
              loadBookingMetadata();
            }}
          >
            Đặt lịch khám
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={isLookupView}
            className={`segmented-tab ${isLookupView ? 'active' : ''}`}
            onClick={() => setActiveView('patient-lookup')}
          >
            Tra cứu lịch hẹn
          </button>
        </div>
      </div>

      {/* ==================== TRANG ĐẶT LỊCH KHÁM ==================== */}
      {isBookingView && (
        <div className="card">
          {lastBookedAppointment && (() => {
            const ticketInfo = resolveDoctorDisplay(lastBookedAppointment);
            const displaySpecialty =
              lastBookedAppointment.resolvedSpecialty || ticketInfo.specialty;
            return (
              <div style={{ marginBottom: '22px' }}>
                <div
                  className="empty-box"
                  style={{
                    marginBottom: '14px',
                    textAlign: 'left',
                    borderColor: '#0284C7',
                    background: '#F0F9FF',
                    color: '#0C4A6E',
                  }}
                >
                  <div style={{ fontWeight: 700, marginBottom: '6px' }}>
                    Đặt lịch thành công! Mã lịch hẹn của bạn: #{lastBookedAppointment.appoinments_id}
                  </div>
                  <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap' }}>
                    <button
                      type="button"
                      className="btn btn-primary btn-sm"
                      onClick={() => {
                        setLookupResult(lastBookedAppointment);
                        setLookupError('');
                        setActiveView('patient-lookup');
                      }}
                    >
                      Tra cứu / Quản lý lịch này
                    </button>
                    <button
                      type="button"
                      className="btn btn-secondary btn-sm"
                      onClick={() => setLastBookedAppointment(null)}
                    >
                      Đóng phiếu hẹn
                    </button>
                  </div>
                </div>

                <AppointmentTicketCard
                  appointmentId={lastBookedAppointment.appoinments_id}
                  patientName={lastBookedAppointment.patientName}
                  phone={lastBookedAppointment.phone}
                  doctorName={ticketInfo.name}
                  specialty={displaySpecialty}
                  dateLabel={formatDateVN(lastBookedAppointment.date)}
                  timeLabel={
                    lastBookedAppointment.resolvedSlotTime ||
                    formatTimeShort(lastBookedAppointment.startTime)
                  }
                  rawDate={lastBookedAppointment.date}
                  rawStartTime={lastBookedAppointment.startTime}
                />
              </div>
            );
          })()}

          <form onSubmit={handleBookAppointment}>
            <div className="form-grid-2" style={{ marginBottom: '18px' }}>
              <div className="form-field">
                <label className="form-label" htmlFor="guestNameInput">
                  Họ và tên bệnh nhân *
                </label>
                <input
                  id="guestNameInput"
                  type="text"
                  className="form-control"
                  value={guestName}
                  onChange={(e) => setGuestName(e.target.value)}
                  placeholder="Nguyễn Văn A"
                  maxLength={100}
                  required
                />
              </div>

              <div className="form-field">
                <label className="form-label" htmlFor="guestPhoneInput">
                  Số điện thoại *
                </label>
                <input
                  id="guestPhoneInput"
                  type="tel"
                  className="form-control"
                  value={guestPhone}
                  onChange={(e) => setGuestPhone(e.target.value)}
                  placeholder="0912345678"
                  maxLength={20}
                  required
                />
              </div>

              <div className="form-field" style={{ gridColumn: '1 / -1' }}>
                <label className="form-label" htmlFor="guestEmailInput">
                  Email (không bắt buộc)
                </label>
                <input
                  id="guestEmailInput"
                  type="email"
                  className="form-control"
                  value={guestEmail}
                  onChange={(e) => setGuestEmail(e.target.value)}
                  placeholder="benhnhan@example.com"
                  maxLength={120}
                />
              </div>
            </div>

            {/* Gợi ý chuyên khoa nhanh theo triệu chứng */}
            <div className="symptom-chips-box">
              <div className="symptom-chips-label">Bạn đang gặp triệu chứng gì?</div>
              <div className="symptom-chips-list">
                {SYMPTOM_CHIPS.map((chip) => (
                  <button
                    key={chip.id}
                    type="button"
                    className={`symptom-chip ${selectedSymptomChip === chip.id ? 'active' : ''}`}
                    onClick={() => handleSymptomChipClick(chip)}
                  >
                    {chip.label}
                  </button>
                ))}
                <button
                  type="button"
                  className={`symptom-chip ${selectedSymptomChip === null && selectedSpecialty === 'ALL' ? 'active' : ''}`}
                  onClick={() => handleSymptomChipClick(null)}
                >
                  Xem tất cả
                </button>
              </div>
            </div>

            {/* Bộ lọc 2 cột: Chuyên khoa & Ngày khám (không cho chọn bác sĩ) */}
            <div className="form-grid-2">
              <div className="form-field">
                <label className="form-label" htmlFor="patientSpecialtySelect">
                  Chuyên khoa
                </label>
                <select
                  id="patientSpecialtySelect"
                  className="form-control"
                  value={selectedSpecialty}
                  onChange={(e) => {
                    setSelectedSymptomChip(null);
                    handleSpecialtyChange(e.target.value);
                  }}
                >
                  <option value="ALL">Tất cả chuyên khoa</option>
                  {specialtyOptions.map((spec) => (
                    <option key={spec} value={spec}>
                      {spec}
                    </option>
                  ))}
                </select>
              </div>

              <div className="form-field">
                <label className="form-label" htmlFor="patientDateInput">
                  Ngày khám
                </label>
                <input
                  id="patientDateInput"
                  type="date"
                  className="form-control"
                  min={getTodayISO()}
                  value={selectedDate}
                  onChange={(e) => {
                    setSelectedDate(e.target.value);
                    setSelectedSlotId(null);
                    setSelectedSlotTime('');
                  }}
                  required
                />
              </div>
            </div>

            {/* Danh sách khung giờ (Slot theo ngày, cách 1 tiếng) */}
            <div style={{ marginTop: '24px' }}>
              <div className="card-header">
                <h2 className="card-title">
                  Khung giờ khám ({formatDateVN(selectedDate)})
                </h2>
                <div style={{ display: 'flex', alignItems: 'center', gap: '14px', flexWrap: 'wrap' }}>
                  <div className="slot-legend">
                    <span className="legend-item">
                      <span className="legend-dot available"></span>
                      <span>Còn trống</span>
                    </span>
                    <span className="legend-item">
                      <span className="legend-dot selected"></span>
                      <span>Đang chọn</span>
                    </span>
                    <span className="legend-item">
                      <span className="legend-dot booked"></span>
                      <span>Đã kín</span>
                    </span>
                  </div>
                  <button
                    type="button"
                    className="btn btn-secondary btn-sm"
                    onClick={loadBookingMetadata}
                    disabled={loadingSlots}
                  >
                    <RefreshCw size={14} />
                    <span>Cập nhật giờ trống</span>
                  </button>
                </div>
              </div>

              {loadingSlots ? (
                <div className="empty-box">Đang tải khung giờ khám...</div>
              ) : groupedDaySlots.length === 0 ? (
                <div className="empty-box">
                  Chưa có khung giờ khám trong ngày {formatDateVN(selectedDate)} cho chuyên khoa này.
                </div>
              ) : (
                <div className="slots-grid">
                  {groupedDaySlots.map((group) => {
                    const isBooked = !group.availableSlotId;
                    const isSelected =
                      !isBooked && String(selectedSlotId) === String(group.availableSlotId);

                    return (
                      <button
                        key={group.timeKey}
                        type="button"
                        disabled={isBooked}
                        className={`slot-btn ${isBooked ? 'booked' : ''} ${
                          isSelected ? 'selected' : ''
                        }`}
                        onClick={() => {
                          setSelectedSlotId(group.availableSlotId);
                          setSelectedSlotTime(group.timeKey);
                        }}
                      >
                        <span className="slot-time">{group.timeKey}</span>
                        <span className="slot-state">
                          {isBooked ? 'Đã kín' : isSelected ? 'Đang chọn' : 'Còn trống'}
                        </span>
                      </button>
                    );
                  })}
                </div>
              )}
            </div>

            {/* Triệu chứng hiện tại & nút Xác nhận đặt lịch */}
            <div className="booking-confirm-row">
              <div className="form-field">
                <label className="form-label" htmlFor="patientSymptomInput">
                  Triệu chứng hiện tại
                </label>
                <input
                  id="patientSymptomInput"
                  type="text"
                  className="form-control"
                  value={symptom}
                  onChange={(e) => setSymptom(e.target.value)}
                  placeholder="Ví dụ: Đau đầu, sốt nhẹ từ hôm qua..."
                  maxLength={200}
                  required
                />
              </div>

              <button
                type="submit"
                className="btn btn-primary"
                disabled={submitting || !selectedSlotId}
              >
                {submitting ? 'Đang gửi lịch...' : 'Xác nhận đặt lịch'}
              </button>
            </div>
          </form>
        </div>
      )}

      {/* ==================== TRANG TRA CỨU & HỦY LỊCH HẸN ==================== */}
      {isLookupView && (
        <div className="card">
          <div className="card-header">
            <h2 className="card-title">Tra cứu lịch hẹn bằng SĐT và Mã lịch hẹn</h2>
          </div>

          {recentAppointments.length > 0 && (
            <div className="recent-lookup-box">
              <div className="recent-lookup-title">
                <Clock size={16} aria-hidden="true" />
                <span>Lịch hẹn gần đây trên thiết bị này (bấm để tra cứu nhanh)</span>
              </div>
              <div className="recent-lookup-list">
                {recentAppointments.map((item) => (
                  <button
                    key={item.appointmentId}
                    type="button"
                    className="recent-lookup-item"
                    onClick={() => handleSelectRecentLookup(item)}
                  >
                    <strong>#{item.appointmentId}</strong>
                    <span>{item.patientName || 'Bệnh nhân'}</span>
                    <span className="recent-lookup-meta">
                      {item.phone} · {item.slotTime || '--:--'}
                    </span>
                  </button>
                ))}
              </div>
            </div>
          )}

          <form onSubmit={handlePublicLookup}>
            <div className="form-grid-2">
              <div className="form-field">
                <label className="form-label" htmlFor="lookupPhoneInput">
                  Số điện thoại *
                </label>
                <input
                  id="lookupPhoneInput"
                  type="tel"
                  className="form-control"
                  value={lookupPhone}
                  onChange={(e) => setLookupPhone(e.target.value)}
                  placeholder="Nhập số điện thoại đã đặt lịch"
                  required
                />
              </div>

              <div className="form-field">
                <label className="form-label" htmlFor="lookupCodeInput">
                  Mã lịch hẹn *
                </label>
                <input
                  id="lookupCodeInput"
                  type="text"
                  className="form-control"
                  value={lookupCode}
                  onChange={(e) => setLookupCode(e.target.value)}
                  placeholder="Ví dụ: 12 hoặc #12"
                  required
                />
              </div>
            </div>

            <div style={{ marginTop: '16px', display: 'flex', justifyContent: 'flex-end' }}>
              <button type="submit" className="btn btn-primary" disabled={lookupLoading}>
                {lookupLoading ? 'Đang tra cứu...' : 'Tra cứu lịch hẹn'}
              </button>
            </div>
          </form>

          {lookupError && (
            <div
              className="empty-box"
              style={{
                marginTop: '20px',
                borderColor: '#FCA5A5',
                background: '#FEF2F2',
                color: '#991B1B',
              }}
            >
              {lookupError}
            </div>
          )}

          {lookupResult && (() => {
            const { name, specialty } = resolveDoctorDisplay(lookupResult);
            const isCompleted = lookupResult.status === 'COMPLETED';
            const isCancelled =
              lookupResult.status === 'CANCELLED' ||
              (lookupResult.status && lookupResult.status.startsWith('REJECT'));
            const canCancel = !isCompleted && !isCancelled;

            return (
              <div style={{ marginTop: '20px', display: 'flex', flexDirection: 'column', gap: '18px' }}>
                <div className="table-wrap">
                  <table className="clean-table">
                    <thead>
                      <tr>
                        <th>Mã lịch hẹn</th>
                        <th>Bệnh nhân</th>
                        <th>Bác sĩ phụ trách</th>
                        <th>Ngày &amp; Khung giờ</th>
                        <th>Trạng thái</th>
                        <th style={{ textAlign: 'right' }}>Thao tác</th>
                      </tr>
                    </thead>
                    <tbody>
                      <tr>
                        <td>
                          <strong>#{lookupResult.appoinments_id}</strong>
                        </td>
                        <td>
                          <div>{lookupResult.patientName || '--'}</div>
                          <div className="td-muted">{lookupResult.phone || '--'}</div>
                        </td>
                        <td>
                          <div>{name}</div>
                          <div className="td-muted">{specialty}</div>
                        </td>
                        <td>
                          <div>{formatDateVN(lookupResult.date)}</div>
                          <div className="td-muted">
                            {formatTimeShort(lookupResult.startTime)}
                          </div>
                        </td>
                        <td>{getStatusBadge(lookupResult.status)}</td>
                        <td style={{ textAlign: 'right' }}>
                          {canCancel ? (
                            <div style={{ display: 'inline-flex', gap: '8px', flexWrap: 'wrap', justifyContent: 'flex-end' }}>
                              <button
                                type="button"
                                className="btn btn-outline-primary btn-sm"
                                onClick={() => {
                                  setRescheduleOpen((v) => !v);
                                  setRescheduleSlotId(null);
                                  loadAllSlots();
                                }}
                              >
                                {rescheduleOpen ? 'Đóng đổi giờ' : 'Đổi giờ khám'}
                              </button>
                              <button
                                type="button"
                                className="btn btn-danger btn-sm"
                                onClick={handlePublicCancel}
                                disabled={lookupCancelling}
                              >
                                {lookupCancelling ? 'Đang hủy...' : 'Hủy lịch hẹn'}
                              </button>
                            </div>
                          ) : (
                            <span className="td-muted">--</span>
                          )}
                        </td>
                      </tr>
                    </tbody>
                  </table>
                </div>

                {canCancel && rescheduleOpen && (
                  <div className="reschedule-panel">
                    <div className="reschedule-panel-head">
                      <strong>Chọn khung giờ khám mới ({name})</strong>
                      <span className="td-muted">
                        Chọn 1 khung giờ còn trống dưới đây và bấm Xác nhận đổi lịch
                      </span>
                    </div>

                    {rescheduleAvailableSlots.length === 0 ? (
                      <div className="empty-box" style={{ marginTop: '10px' }}>
                        Bác sĩ hiện chưa có khung giờ trống khác trong những ngày tới.
                      </div>
                    ) : (
                      <>
                        <div className="slots-grid" style={{ marginTop: '12px' }}>
                          {rescheduleAvailableSlots.map((slot) => {
                            const sId = slot.DoctorSlot_Id || slot.doctorSlot_Id || slot.id;
                            const isPicked = String(rescheduleSlotId) === String(sId);
                            const sDate = formatDateVN(slot.workDate || slot.date);
                            const sTime = `${formatTimeShort(slot.startTime)} - ${formatTimeShort(slot.endTime)}`;
                            return (
                              <button
                                key={sId}
                                type="button"
                                className={`slot-btn ${isPicked ? 'selected' : ''}`}
                                onClick={() => setRescheduleSlotId(sId)}
                              >
                                <span className="slot-time">{sTime}</span>
                                <span className="slot-state">{sDate}</span>
                              </button>
                            );
                          })}
                        </div>

                        <div style={{ marginTop: '14px', display: 'flex', justifyContent: 'flex-end', gap: '8px' }}>
                          <button
                            type="button"
                            className="btn btn-secondary btn-sm"
                            onClick={() => {
                              setRescheduleOpen(false);
                              setRescheduleSlotId(null);
                            }}
                          >
                            Hủy bỏ
                          </button>
                          <button
                            type="button"
                            className="btn btn-primary btn-sm"
                            disabled={!rescheduleSlotId || rescheduleSubmitting}
                            onClick={handleConfirmReschedule}
                          >
                            {rescheduleSubmitting ? 'Đang đổi lịch...' : 'Xác nhận đổi lịch'}
                          </button>
                        </div>
                      </>
                    )}
                  </div>
                )}

                {canCancel && (
                  <AppointmentTicketCard
                    appointmentId={lookupResult.appoinments_id}
                    patientName={lookupResult.patientName}
                    phone={lookupResult.phone}
                    doctorName={name}
                    specialty={specialty}
                    dateLabel={formatDateVN(lookupResult.date)}
                    timeLabel={formatTimeShort(lookupResult.startTime)}
                    rawDate={lookupResult.date}
                    rawStartTime={lookupResult.startTime}
                  />
                )}
              </div>
            );
          })()}
        </div>
      )}

    </div>
  );
}
