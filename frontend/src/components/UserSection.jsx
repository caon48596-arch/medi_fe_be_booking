import React, { useState, useEffect, useMemo } from 'react';
import { Baby, Clock, RefreshCw, Stethoscope } from 'lucide-react';
import AppointmentTicketCard from './AppointmentTicketCard';
import {
  appointmentApi,
  catalogApi,
  childApi,
  doctorApi,
  slotApi,
  userApi,
} from '../services/api';

const RECENT_APPOINTMENTS_KEY = 'EMEDICAL_RECENT_APPOINTMENTS';
const LAST_PATIENT_KEY = 'EMEDICAL_LAST_PATIENT';
const MAX_RECENT_APPOINTMENTS = 5;

const loadLastPatient = () => {
  try {
    const raw = localStorage.getItem(LAST_PATIENT_KEY);
    if (!raw) return { patientName: '', phone: '', patientAge: '' };
    const parsed = JSON.parse(raw);
    return {
      patientName: typeof parsed?.patientName === 'string' ? parsed.patientName : '',
      phone: typeof parsed?.phone === 'string' ? parsed.phone : '',
      patientAge:
        parsed?.patientAge !== undefined && parsed?.patientAge !== null
          ? String(parsed.patientAge)
          : '',
    };
  } catch {
    return { patientName: '', phone: '', patientAge: '' };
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
  'Nội tổng quát',
  'Nhi',
];

const isAllowedSpecialty = (specialty) => {
  const s = (specialty || '').trim().toLowerCase();
  return s === 'nội tổng quát' || s === 'nhi';
};

const getNowVNParts = () => {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Ho_Chi_Minh',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  }).formatToParts(new Date());
  const map = Object.fromEntries(parts.map((p) => [p.type, p.value]));
  return {
    date: `${map.year}-${map.month}-${map.day}`,
    time: `${map.hour === '24' ? '00' : map.hour}:${map.minute}`,
  };
};

const getTodayISO = () => getNowVNParts().date;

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

const isSlotInPast = (slotDate, startTime) => {
  if (!slotDate) return true;
  const now = getNowVNParts();
  if (slotDate < now.date) return true;
  if (slotDate > now.date) return false;
  const shortTime = formatTimeShort(startTime);
  return shortTime !== '--:--' && shortTime <= now.time;
};

const formatAgeLabel = (app) => {
  if (app?.patientAge === 0 && app?.patientAgeMonths != null) {
    return `${app.patientAgeMonths} tháng tuổi`;
  }
  if (app?.patientAge != null) {
    return `${app.patientAge} tuổi`;
  }
  return null;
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
  currentUser = null,
  currentRole = null,
  preselectedChildId = null,
  onClearPreselectedChild,
}) {
  const isLookupView = activeView === 'patient-lookup';
  const isBookingView = !isLookupView;
  const isParentLoggedIn = Boolean(currentUser && currentRole === 'ROLE_USER');

  const initialPatient = useMemo(() => loadLastPatient(), []);

  // Thông tin bệnh nhân đặt lịch (khách hoặc phụ huynh đã đăng nhập)
  const [parentChildren, setParentChildren] = useState([]);
  const [selectedChildId, setSelectedChildId] = useState('');
  const [guestName, setGuestName] = useState(initialPatient.patientName);
  const [guestAge, setGuestAge] = useState(initialPatient.patientAge);
  const [guestAgeMonths, setGuestAgeMonths] = useState('');
  const [guestPhone, setGuestPhone] = useState(initialPatient.phone);
  const [guestEmail, setGuestEmail] = useState('');
  const [guestWeightKg, setGuestWeightKg] = useState('');
  const [guestAllergies, setGuestAllergies] = useState('');
  const [lastBookedAppointment, setLastBookedAppointment] = useState(null);
  const [recentAppointments, setRecentAppointments] = useState(loadRecentAppointments);

  // Danh mục triệu chứng & gợi ý khoa
  const [catalogUniqueSymptoms, setCatalogUniqueSymptoms] = useState([]);
  const [selectedSymptoms, setSelectedSymptoms] = useState([]);
  const [symptomNote, setSymptomNote] = useState('');
  const [suggestion, setSuggestion] = useState(null);
  const [suggestLoading, setSuggestLoading] = useState(false);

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

  // Bộ lọc đặt lịch (chuyên khoa, ngày khám & khung giờ gộp — tự động phân bổ bác sĩ)
  const [doctors, setDoctors] = useState([]);
  const [selectedSpecialty, setSelectedSpecialty] = useState('Nội tổng quát');
  const [selectedDate, setSelectedDate] = useState(getTodayISO);

  // Slots trống theo khoa & ngày + dbSlots phục vụ đổi giờ trong Tra cứu
  const [availableSlots, setAvailableSlots] = useState([]);
  const [dbSlots, setDbSlots] = useState([]);
  const [loadingSlots, setLoadingSlots] = useState(false);
  const [selectedStartTime, setSelectedStartTime] = useState('');
  const [selectedSlotTime, setSelectedSlotTime] = useState('');
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    loadBookingMetadata();
  }, []);

  useEffect(() => {
    if (!isParentLoggedIn) {
      setParentChildren([]);
      setSelectedChildId('');
      return;
    }
    let cancelled = false;
    (async () => {
      try {
        const [childrenRes, profileRes] = await Promise.all([
          childApi.list().catch(() => ({ data: [] })),
          userApi.getProfile(currentUser).catch(() => ({ data: null })),
        ]);
        if (cancelled) return;
        const kids = Array.isArray(childrenRes?.data) ? childrenRes.data : [];
        setParentChildren(kids);
        const profile = profileRes?.data;
        if (profile?.phone && !guestPhone) {
          setGuestPhone(profile.phone);
        }
        if (profile?.email && !guestEmail) {
          setGuestEmail(profile.email);
        }
      } catch {
        // Ignore non-fatal parent metadata failures
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [isParentLoggedIn, currentUser]);

  const applyChildSelection = (childIdVal, childrenList = parentChildren) => {
    setSelectedChildId(childIdVal);
    if (!childIdVal) return;
    const child = childrenList.find((c) => String(c.id) === String(childIdVal));
    if (child) {
      setGuestName(child.fullName || '');
      setGuestAge(child.ageYears != null ? String(child.ageYears) : '0');
      setGuestAgeMonths(child.ageMonths != null ? String(child.ageMonths) : '');
      setGuestWeightKg(child.weightKg != null ? String(child.weightKg) : '');
      setGuestAllergies(child.allergies || '');
    }
  };

  useEffect(() => {
    if (preselectedChildId && parentChildren.length > 0) {
      applyChildSelection(String(preselectedChildId), parentChildren);
      onClearPreselectedChild?.();
    }
  }, [preselectedChildId, parentChildren]);

  const loadAvailableSlots = async (dept = selectedSpecialty, dateVal = selectedDate) => {
    setLoadingSlots(true);
    try {
      const res = await slotApi.getAvailable(dept, dateVal);
      setAvailableSlots(Array.isArray(res.data) ? res.data : []);
    } catch {
      setAvailableSlots([]);
    } finally {
      setLoadingSlots(false);
    }
  };

  useEffect(() => {
    loadAvailableSlots(selectedSpecialty, selectedDate);
    setSelectedStartTime('');
    setSelectedSlotTime('');
  }, [selectedSpecialty, selectedDate]);

  const loadBookingMetadata = async () => {
    setLoadingSlots(true);
    try {
      const [docsRes, slotsRes, catalogRes, availableRes] = await Promise.all([
        doctorApi.getAll(),
        slotApi.read(),
        catalogApi.getTree().catch(() => ({ data: null })),
        slotApi.getAvailable(selectedSpecialty, selectedDate).catch(() => ({ data: [] })),
      ]);
      const rawDocs = Array.isArray(docsRes.data) ? docsRes.data : [];
      setDoctors(rawDocs.filter((doc) => isAllowedSpecialty(doc.specialty)));
      setDbSlots(Array.isArray(slotsRes.data) ? slotsRes.data : []);
      setAvailableSlots(Array.isArray(availableRes.data) ? availableRes.data : []);

      const catalogData = catalogRes?.data;
      if (catalogData) {
        const uniqueList = Array.isArray(catalogData.uniqueSymptoms)
          ? catalogData.uniqueSymptoms
          : [];
        setCatalogUniqueSymptoms(uniqueList);
      }
    } catch (err) {
      showToast?.(err.message || 'Không tải được dữ liệu đặt lịch.', 'error');
    } finally {
      setLoadingSlots(false);
    }
  };

  const loadAllSlots = async () => {
    setLoadingSlots(true);
    try {
      const [slotsRes, availableRes] = await Promise.all([
        slotApi.read(),
        slotApi.getAvailable(selectedSpecialty, selectedDate).catch(() => ({ data: [] })),
      ]);
      setDbSlots(Array.isArray(slotsRes.data) ? slotsRes.data : []);
      setAvailableSlots(Array.isArray(availableRes.data) ? availableRes.data : []);
    } catch {
      setDbSlots([]);
      setAvailableSlots([]);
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

  const specialtyOptions = DEFAULT_SPECIALTIES;

  const handleSpecialtyChange = (nextSpec) => {
    setSelectedSpecialty((prev) => {
      if (prev !== nextSpec) {
        setSelectedStartTime('');
        setSelectedSlotTime('');
      }
      return nextSpec;
    });
  };

  const toggleSymptom = (symptomName) => {
    setSelectedSymptoms((prev) =>
      prev.includes(symptomName)
        ? prev.filter((item) => item !== symptomName)
        : [...prev, symptomName]
    );
  };

  // Tự động gọi gợi ý khoa & kiểm tra cảnh báo cấp cứu khi tuổi hoặc triệu chứng thay đổi
  useEffect(() => {
    const trimmedAge = String(guestAge).trim();
    const hasValidAge =
      trimmedAge !== '' && !Number.isNaN(Number(trimmedAge)) && Number(trimmedAge) >= 0 && Number(trimmedAge) <= 150;
    const trimmedMonths = String(guestAgeMonths).trim();
    const hasValidMonths =
      trimmedAge === '0' &&
      trimmedMonths !== '' &&
      !Number.isNaN(Number(trimmedMonths)) &&
      Number(trimmedMonths) >= 0 &&
      Number(trimmedMonths) <= 11;
    const hasSymptoms = selectedSymptoms.length > 0 || symptomNote.trim().length > 0;

    if (!hasValidAge && !hasValidMonths && !hasSymptoms) {
      setSuggestion(null);
      return;
    }

    let cancelled = false;
    const timer = setTimeout(async () => {
      setSuggestLoading(true);
      try {
        const res = await catalogApi.suggestDepartment({
          age: hasValidAge ? Number(trimmedAge) : null,
          ageMonths: hasValidMonths ? Number(trimmedMonths) : null,
          symptoms: selectedSymptoms,
          freeText: symptomNote.trim(),
        });
        if (cancelled) return;
        const data = res?.data || null;
        setSuggestion(data);
        if (data?.suggestedDepartment && DEFAULT_SPECIALTIES.includes(data.suggestedDepartment)) {
          handleSpecialtyChange(data.suggestedDepartment);
        }
      } catch {
        // Ignore transient suggestion failures
      } finally {
        if (!cancelled) {
          setSuggestLoading(false);
        }
      }
    }, 250);

    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [guestAge, guestAgeMonths, selectedSymptoms, symptomNote]);

  // Nhóm khung giờ còn trống theo 3 buổi: Sáng (07:30-12:00), Chiều (12:00-18:00), Tối (18:00-20:00)
  const groupedAvailableSlots = useMemo(() => {
    const groups = {
      MORNING: [],
      AFTERNOON: [],
      EVENING: [],
    };
    availableSlots.forEach((opt) => {
      const start = formatTimeShort(opt.startTime);
      const end = formatTimeShort(opt.endTime);
      if (start === '--:--' || isSlotInPast(selectedDate, start)) {
        return;
      }
      const sessionKey =
        opt.session ||
        (start < '12:00' ? 'MORNING' : start < '18:00' ? 'AFTERNOON' : 'EVENING');
      if (!groups[sessionKey]) {
        groups[sessionKey] = [];
      }
      groups[sessionKey].push({
        startTime: start,
        endTime: end,
        availableCount: Number(opt.availableCount || 0),
        session: sessionKey,
      });
    });
    return groups;
  }, [availableSlots, selectedDate]);

  const totalAvailableSlotCount =
    groupedAvailableSlots.MORNING.length +
    groupedAvailableSlots.AFTERNOON.length +
    groupedAvailableSlots.EVENING.length;

  const handleBookAppointment = async (e) => {
    e.preventDefault();
    if (!guestName.trim()) {
      showToast?.('Vui lòng nhập họ và tên bệnh nhân.', 'error');
      return;
    }
    const parsedAge = guestAge === '' ? NaN : Number(guestAge);
    if (Number.isNaN(parsedAge) || !Number.isInteger(parsedAge) || parsedAge < 0 || parsedAge > 150) {
      showToast?.('Vui lòng nhập tuổi bệnh nhân hợp lệ (từ 0 đến 150).', 'error');
      return;
    }
    let parsedMonths = null;
    if (parsedAge === 0 && guestAgeMonths !== '') {
      parsedMonths = Number(guestAgeMonths);
      if (Number.isNaN(parsedMonths) || !Number.isInteger(parsedMonths) || parsedMonths < 0 || parsedMonths > 11) {
        showToast?.('Số tháng tuổi cho trẻ dưới 1 tuổi phải từ 0 đến 11.', 'error');
        return;
      }
    }
    const digits = guestPhone.replace(/[^0-9]/g, '');
    if (digits.length < 8) {
      showToast?.('Vui lòng nhập số điện thoại hợp lệ (tối thiểu 8 chữ số).', 'error');
      return;
    }
    if (selectedSymptoms.length === 0 && !symptomNote.trim()) {
      showToast?.('Vui lòng tick ít nhất một triệu chứng hoặc nhập mô tả triệu chứng.', 'error');
      return;
    }
    if (!selectedStartTime) {
      showToast?.('Vui lòng chọn ngày và khung giờ khám còn trống.', 'error');
      return;
    }

    const combinedReason = [...selectedSymptoms, symptomNote.trim()].filter(Boolean).join(', ');
    const resolvedSpecialty =
      selectedSpecialty && selectedSpecialty !== 'ALL'
        ? selectedSpecialty
        : suggestion?.suggestedDepartment || (parsedAge < 16 ? 'Nhi' : 'Nội tổng quát');

    const payload = {
      patientName: guestName.trim(),
      patientAge: parsedAge,
      patientAgeMonths: parsedAge === 0 ? parsedMonths : null,
      weightKg: guestWeightKg !== '' ? Number(guestWeightKg) : null,
      allergies: guestAllergies.trim() || null,
      phone: guestPhone.trim(),
      email: guestEmail.trim() || null,
      specialty: resolvedSpecialty,
      department: resolvedSpecialty,
      date: selectedDate,
      startTime: selectedStartTime,
      symptoms: selectedSymptoms,
      reason: combinedReason,
    };

    setSubmitting(true);
    try {
      const res =
        isParentLoggedIn && selectedChildId
          ? await childApi.book(Number(selectedChildId), payload)
          : isParentLoggedIn
          ? await userApi.bookAppointment({ ...payload, username: currentUser })
          : await appointmentApi.publicBook(payload);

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
            patientAge: parsedAge,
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
      setSelectedSymptoms([]);
      setSymptomNote('');
      setSelectedStartTime('');
      setSelectedSlotTime('');
      await loadAllSlots();
      showToast?.(
        res.data?.appoinments_id
          ? `Đặt lịch thành công! Mã lịch hẹn của bạn là #${res.data.appoinments_id}.`
          : 'Đặt lịch khám thành công!'
      );
    } catch (err) {
      showToast?.(err.message || 'Không thể đặt lịch khám.', 'error');
      setSelectedStartTime('');
      setSelectedSlotTime('');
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
        if (!slotDate || slotDate < todayIso || isSlotInPast(slotDate, slot.startTime)) return false;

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
              : 'Chọn chuyên khoa, ngày khám và khung giờ phù hợp — hệ thống tự động sắp xếp bác sĩ khám'}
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
            {isParentLoggedIn && (
              <div className="inline-alert inline-alert-info" style={{ marginBottom: '16px', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: '10px' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                  <Baby size={18} />
                  <span>
                    Đặt lịch với tài khoản phụ huynh <strong>{currentUser}</strong>
                  </span>
                </div>
                <div style={{ display: 'flex', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
                  <label htmlFor="selectChildProfile" style={{ fontWeight: 600 }}>
                    Chọn hồ sơ:
                  </label>
                  <select
                    id="selectChildProfile"
                    className="form-control child-select-control"
                    value={selectedChildId}
                    onChange={(e) => applyChildSelection(e.target.value)}
                  >
                    <option value="">Tự nhập thông tin bệnh nhân</option>
                    {parentChildren.map((child) => (
                      <option key={child.id} value={child.id}>
                        {child.fullName} ({child.ageDisplay})
                      </option>
                    ))}
                  </select>
                </div>
              </div>
            )}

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
                  readOnly={Boolean(isParentLoggedIn && selectedChildId)}
                  required
                />
              </div>

              <div className="form-field">
                <label className="form-label" htmlFor="guestAgeInput">
                  Tuổi bệnh nhân * (nhập 0 nếu trẻ dưới 1 tuổi)
                </label>
                <div className="age-input-row">
                  <input
                    id="guestAgeInput"
                    type="number"
                    className="form-control"
                    value={guestAge}
                    onChange={(e) => {
                      const val = e.target.value;
                      setGuestAge(val);
                      if (val !== '0') {
                        setGuestAgeMonths('');
                      }
                    }}
                    placeholder="Ví dụ: 8 hoặc 32"
                    min={0}
                    max={150}
                    readOnly={Boolean(isParentLoggedIn && selectedChildId)}
                    required
                  />
                  {guestAge === '0' && (
                    <input
                      id="guestAgeMonthsInput"
                      type="number"
                      className="form-control age-months-control"
                      value={guestAgeMonths}
                      onChange={(e) => setGuestAgeMonths(e.target.value)}
                      placeholder="Số tháng (0-11)"
                      min={0}
                      max={11}
                      readOnly={Boolean(isParentLoggedIn && selectedChildId)}
                      aria-label="Số tháng tuổi"
                    />
                  )}
                </div>
                {isParentLoggedIn && selectedChildId && (
                  <div className="td-muted">Tuổi tự tính từ ngày sinh trong hồ sơ bé.</div>
                )}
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

              <div className="form-field">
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

              <div className="form-field">
                <label className="form-label" htmlFor="guestWeightInput">
                  Cân nặng (kg - không bắt buộc)
                </label>
                <input
                  id="guestWeightInput"
                  type="number"
                  step="0.1"
                  min="0.5"
                  max="250"
                  className="form-control"
                  value={guestWeightKg}
                  onChange={(e) => setGuestWeightKg(e.target.value)}
                  placeholder="Ví dụ: 14.5 hoặc 58"
                />
              </div>

              <div className="form-field">
                <label className="form-label" htmlFor="guestAllergiesInput">
                  Tiền sử dị ứng thuốc / thức ăn (không bắt buộc)
                </label>
                <input
                  id="guestAllergiesInput"
                  type="text"
                  className="form-control"
                  value={guestAllergies}
                  onChange={(e) => setGuestAllergies(e.target.value)}
                  placeholder="Ví dụ: Dị ứng Penicillin, hải sản (để trống nếu không có)"
                  maxLength={400}
                />
              </div>
            </div>

            {/* Tick triệu chứng & Lý do khám */}
            <div className="symptom-chips-box">
              <div className="symptom-chips-label">
                Tick các triệu chứng đang gặp hoặc nhập lý do khám (dùng để gợi ý chuyên khoa phù hợp)
              </div>

              {catalogUniqueSymptoms.length > 0 && (
                <div className="symptom-checkbox-grid">
                  {catalogUniqueSymptoms.map((symName) => {
                    const checked = selectedSymptoms.includes(symName);
                    return (
                      <label
                        key={symName}
                        className={`symptom-check-item ${checked ? 'checked' : ''}`}
                      >
                        <input
                          type="checkbox"
                          checked={checked}
                          onChange={() => toggleSymptom(symName)}
                        />
                        <span>{symName}</span>
                      </label>
                    );
                  })}
                </div>
              )}

              <div className="form-field" style={{ marginTop: '14px' }}>
                <label className="form-label" htmlFor="patientSymptomInput">
                  Mô tả thêm triệu chứng / ghi chú cho bác sĩ
                </label>
                <input
                  id="patientSymptomInput"
                  type="text"
                  className="form-control"
                  value={symptomNote}
                  onChange={(e) => setSymptomNote(e.target.value)}
                  placeholder="Ví dụ: Sốt nhẹ 38 độ từ tối qua, ho khan..."
                  maxLength={250}
                />
              </div>
            </div>

            {/* Gợi ý khoa phù hợp (theo tuổi trước, không tự chẩn đoán) */}
            {(suggestion?.suggestedDepartment || suggestLoading) && (
              <div className="suggestion-banner" style={{ marginBottom: '18px' }}>
                <div className="suggestion-banner-main">
                  <Stethoscope size={18} color="#0284C7" style={{ flexShrink: 0, marginTop: '2px' }} />
                  <div>
                    <div className="suggestion-banner-title">
                      {suggestLoading
                        ? 'Đang phân tích gợi ý khoa phù hợp...'
                        : `Khoa gợi ý: ${suggestion.suggestedDepartment}`}
                    </div>
                    {!suggestLoading && suggestion?.suggestionReason && (
                      <div className="suggestion-banner-reason">{suggestion.suggestionReason}</div>
                    )}
                    {!suggestLoading && suggestion?.disclaimer && (
                      <div className="suggestion-banner-disclaimer">{suggestion.disclaimer}</div>
                    )}
                  </div>
                </div>
              </div>
            )}

            {/* Bộ lọc 2 cột: Chuyên khoa & Ngày khám */}
            <div className="form-grid-2">
              <div className="form-field">
                <label className="form-label" htmlFor="patientSpecialtySelect">
                  Chuyên khoa *
                </label>
                <select
                  id="patientSpecialtySelect"
                  className="form-control"
                  value={selectedSpecialty}
                  onChange={(e) => handleSpecialtyChange(e.target.value)}
                >
                  {specialtyOptions.map((spec) => (
                    <option key={spec} value={spec}>
                      {spec}
                    </option>
                  ))}
                </select>
              </div>

              <div className="form-field">
                <label className="form-label" htmlFor="patientDateInput">
                  Ngày khám *
                </label>
                <input
                  id="patientDateInput"
                  type="date"
                  className="form-control"
                  min={getTodayISO()}
                  value={selectedDate}
                  onChange={(e) => {
                    setSelectedDate(e.target.value);
                    setSelectedStartTime('');
                    setSelectedSlotTime('');
                  }}
                  required
                />
              </div>
            </div>

            {/* Danh sách khung giờ gộp theo buổi (07:30 - 20:00) — tự động phân bổ bác sĩ */}
            <div style={{ marginTop: '24px' }}>
              <div className="card-header">
                <div>
                  <h2 className="card-title">
                    Khung giờ khám khoa {selectedSpecialty} ({formatDateVN(selectedDate)})
                  </h2>
                  <p className="td-muted" style={{ marginTop: '2px' }}>
                    Hệ thống sẽ tự động phân bổ bác sĩ phù hợp còn trống trong khung giờ bạn chọn (07:30 – 20:00).
                  </p>
                </div>
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  onClick={() => loadAvailableSlots(selectedSpecialty, selectedDate)}
                  disabled={loadingSlots}
                >
                  <RefreshCw size={14} />
                  <span>Cập nhật giờ trống</span>
                </button>
              </div>

              {loadingSlots ? (
                <div className="empty-box">Đang tải khung giờ khám...</div>
              ) : totalAvailableSlotCount === 0 ? (
                <div className="empty-box">
                  Chưa còn khung giờ trống nào cho khoa {selectedSpecialty} trong ngày{' '}
                  {formatDateVN(selectedDate)}. Vui lòng chọn ngày khác.
                </div>
              ) : (
                <div className="patient-sessions-stack">
                  {[
                    { key: 'MORNING', label: 'Buổi Sáng (07:30 – 12:00)' },
                    { key: 'AFTERNOON', label: 'Buổi Chiều (12:00 – 18:00)' },
                    { key: 'EVENING', label: 'Buổi Tối (18:00 – 20:00)' },
                  ].map((section) => {
                    const list = groupedAvailableSlots[section.key] || [];
                    if (list.length === 0) return null;
                    return (
                      <div key={section.key} className="patient-session-group">
                        <div className="patient-session-title">{section.label}</div>
                        <div className="slots-grid">
                          {list.map((opt) => {
                            const timeKey = `${opt.startTime} - ${opt.endTime}`;
                            const isSelected = selectedStartTime === opt.startTime;
                            return (
                              <button
                                key={`${opt.startTime}-${opt.endTime}`}
                                type="button"
                                className={`slot-btn ${isSelected ? 'selected' : ''}`}
                                onClick={() => {
                                  setSelectedStartTime(opt.startTime);
                                  setSelectedSlotTime(timeKey);
                                }}
                              >
                                <span className="slot-time">{timeKey}</span>
                                <span className="slot-state">
                                  {isSelected
                                    ? 'Đang chọn'
                                    : `Còn ${opt.availableCount} chỗ trống`}
                                </span>
                              </button>
                            );
                          })}
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}
            </div>

            {/* Nút xác nhận đặt lịch */}
            <div style={{ marginTop: '22px', display: 'flex', justifyContent: 'flex-end' }}>
              <button
                type="submit"
                className="btn btn-primary"
                disabled={submitting || !selectedStartTime}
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
                          <div>
                            {lookupResult.patientName || '--'}
                            {formatAgeLabel(lookupResult) && (
                              <span className="td-muted"> ({formatAgeLabel(lookupResult)})</span>
                            )}
                          </div>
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
