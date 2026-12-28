import React, { useState, useEffect, useMemo, useRef } from 'react';
import { Baby, Check, Plus, RefreshCw, Search, Stethoscope, X } from 'lucide-react';
import AppointmentTicketCard from './AppointmentTicketCard';
import { SYMPTOM_CATALOG, normalizeVietnamese } from '../utils/symptomCatalog';
import { DEFAULT_SPECIALTIES, FIXED_SLOT_SECTIONS } from '../constants/bookingSlots';
import {
  appointmentApi,
  catalogApi,
  childApi,
  doctorApi,
  slotApi,
  userApi,
} from '../services/api';
import {
  getNowVNParts,
  getTodayVN as getTodayISO,
  formatDateVN,
  formatTimeShort,
  getStatusBadge as getStatusBadgeMeta,
} from '../utils/formatters';

const LAST_PATIENT_KEY = 'EMEDICAL_LAST_PATIENT';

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

const matchesSpecialtyName = (docSpec, targetSpec) => {
  const a = (docSpec || '').trim().toLowerCase();
  const b = (targetSpec || '').trim().toLowerCase();
  if (!a || !b) return false;
  if (a === b) return true;
  if (b === 'nhi' && a.startsWith('nhi')) return true;
  if (b === 'nội tổng quát' && a.includes('nội')) return true;
  return false;
};

const isAllowedSpecialty = (specialty) => {
  const s = (specialty || '').trim().toLowerCase();
  return s === 'nội tổng quát' || s === 'nhi';
};

const isSlotInPast = (slotDate, startTime) => {
  if (!slotDate) return true;
  const now = getNowVNParts();
  if (slotDate < now.date) return true;
  if (slotDate > now.date) return false;
  const shortTime = formatTimeShort(startTime);
  return shortTime !== '--:--' && shortTime <= now.time;
};

export default function UserSection({
  activeView,
  setActiveView,
  showToast,
  currentUser = null,
  currentRole = null,
  preselectedChildId = null,
  onClearPreselectedChild,
  preselectedSpecialty = null,
  onClearPreselectedSpecialty,
  preselectedBodyRegions = [],
  onClearPreselectedBodyRegions,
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
  const [lastBookedAppointment, setLastBookedAppointment] = useState(null);

  // Searchable List triệu chứng & vùng cần khám (client-side)
  const [catalogUniqueSymptoms, setCatalogUniqueSymptoms] = useState([]);
  const [selectedSymptoms, setSelectedSymptoms] = useState([]);
  const [symptomQuery, setSymptomQuery] = useState('');
  const [symptomDropdownOpen, setSymptomDropdownOpen] = useState(false);
  const symptomBoxRef = useRef(null);
  const [suggestion, setSuggestion] = useState(null);
  const [suggestLoading, setSuggestLoading] = useState(false);

  // Tra cứu lịch hẹn bằng SĐT
  const [lookupPhone, setLookupPhone] = useState(initialPatient.phone || '');
  const [lookupLoading, setLookupLoading] = useState(false);
  const [lookupResults, setLookupResults] = useState([]);
  const [lookupSearched, setLookupSearched] = useState(false);
  const [lookupError, setLookupError] = useState('');
  const [expandedTicketId, setExpandedTicketId] = useState(null);
  const [cancellingId, setCancellingId] = useState(null);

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
    }
  };

  useEffect(() => {
    if (preselectedChildId && parentChildren.length > 0) {
      applyChildSelection(String(preselectedChildId), parentChildren);
      onClearPreselectedChild?.();
    }
  }, [preselectedChildId, parentChildren]);

  useEffect(() => {
    if (preselectedSpecialty && isAllowedSpecialty(preselectedSpecialty)) {
      setSelectedSpecialty(preselectedSpecialty);
      onClearPreselectedSpecialty?.();
    }
  }, [preselectedSpecialty]);

  useEffect(() => {
    if (Array.isArray(preselectedBodyRegions) && preselectedBodyRegions.length > 0) {
      setSelectedSymptoms((prev) => {
        const seen = new Set(prev.map((item) => normalizeVietnamese(item)));
        const next = [...prev];
        preselectedBodyRegions.forEach((regionName) => {
          const trimmed = String(regionName || '').trim();
          const norm = normalizeVietnamese(trimmed);
          if (trimmed && !seen.has(norm)) {
            seen.add(norm);
            next.push(trimmed);
          }
        });
        return next;
      });
      onClearPreselectedBodyRegions?.();
    }
  }, [preselectedBodyRegions]);

  useEffect(() => {
    const handleOutsideClick = (event) => {
      if (symptomBoxRef.current && !symptomBoxRef.current.contains(event.target)) {
        setSymptomDropdownOpen(false);
      }
    };
    document.addEventListener('mousedown', handleOutsideClick);
    document.addEventListener('touchstart', handleOutsideClick);
    return () => {
      document.removeEventListener('mousedown', handleOutsideClick);
      document.removeEventListener('touchstart', handleOutsideClick);
    };
  }, []);

  const loadAvailableSlots = async (
    dept = selectedSpecialty,
    dateVal = selectedDate,
    isCancelled = () => false
  ) => {
    setLoadingSlots(true);
    try {
      const res = await slotApi.getAvailable(dept, dateVal);
      if (isCancelled()) return;
      setAvailableSlots(Array.isArray(res.data) ? res.data : []);
    } catch (err) {
      if (isCancelled()) return;
      setAvailableSlots([]);
      showToast?.(err.message || 'Không tải được khung giờ khám trống.', 'error');
    } finally {
      if (!isCancelled()) {
        setLoadingSlots(false);
      }
    }
  };

  useEffect(() => {
    let cancelled = false;
    loadAvailableSlots(selectedSpecialty, selectedDate, () => cancelled);
    setSelectedStartTime('');
    setSelectedSlotTime('');
    return () => {
      cancelled = true;
    };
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

  const searchableOptions = useMemo(() => {
    const seen = new Set();
    const list = [];
    SYMPTOM_CATALOG.forEach((item) => {
      const key = normalizeVietnamese(item.label);
      if (key && !seen.has(key)) {
        seen.add(key);
        list.push(item);
      }
    });
    catalogUniqueSymptoms.forEach((symName) => {
      const trimmed = String(symName || '').trim();
      const key = normalizeVietnamese(trimmed);
      if (trimmed && key && !seen.has(key)) {
        seen.add(key);
        list.push({ label: trimmed, group: 'Danh mục phòng khám', specialty: null });
      }
    });
    return list;
  }, [catalogUniqueSymptoms]);

  const normalizedSelectedSet = useMemo(
    () => new Set(selectedSymptoms.map((item) => normalizeVietnamese(item))),
    [selectedSymptoms]
  );

  const normalizedSymptomQuery = normalizeVietnamese(symptomQuery);

  const filteredSymptomOptions = useMemo(() => {
    if (!normalizedSymptomQuery) {
      return searchableOptions.filter((opt) =>
        [
          'Ho khan',
          'Đau họng',
          'Đau đầu',
          'Chóng mặt',
          'Mất ngủ',
          'Huyết áp cao',
          'Đau dạ dày',
          'Đau bụng',
          'Đau vai gáy',
          'Đau lưng',
          'Sốt cao (trẻ em)',
          'Tiêm chủng',
          'Khám sức khỏe định kỳ',
        ].includes(opt.label)
      );
    }
    return searchableOptions
      .filter(
        (opt) =>
          normalizeVietnamese(opt.label).includes(normalizedSymptomQuery) ||
          normalizeVietnamese(opt.group).includes(normalizedSymptomQuery)
      )
      .slice(0, 12);
  }, [searchableOptions, normalizedSymptomQuery]);

  const trimmedSymptomQuery = symptomQuery.trim();
  const hasExactCatalogMatch = useMemo(
    () =>
      Boolean(normalizedSymptomQuery) &&
      searchableOptions.some(
        (opt) => normalizeVietnamese(opt.label) === normalizedSymptomQuery
      ),
    [searchableOptions, normalizedSymptomQuery]
  );
  const canAddCustomSymptom =
    Boolean(trimmedSymptomQuery) &&
    !hasExactCatalogMatch &&
    !normalizedSelectedSet.has(normalizeVietnamese(trimmedSymptomQuery));

  const handleSelectSymptomOption = (option) => {
    const label = String(option?.label || '').trim();
    if (!label) return;
    const norm = normalizeVietnamese(label);
    const alreadySelected = normalizedSelectedSet.has(norm);
    setSelectedSymptoms((prev) =>
      alreadySelected
        ? prev.filter((item) => normalizeVietnamese(item) !== norm)
        : [...prev, label]
    );
    if (!alreadySelected && option?.specialty && DEFAULT_SPECIALTIES.includes(option.specialty)) {
      handleSpecialtyChange(option.specialty);
    }
    setSymptomQuery('');
  };

  const handleAddCustomSymptom = () => {
    if (!trimmedSymptomQuery) return;
    const norm = normalizeVietnamese(trimmedSymptomQuery);
    if (!normalizedSelectedSet.has(norm)) {
      setSelectedSymptoms((prev) => [...prev, trimmedSymptomQuery]);
    }
    setSymptomQuery('');
  };

  const handleRemoveSymptom = (label) => {
    const norm = normalizeVietnamese(label);
    setSelectedSymptoms((prev) =>
      prev.filter((item) => normalizeVietnamese(item) !== norm)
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
    const hasSymptoms = selectedSymptoms.length > 0 || symptomQuery.trim().length > 0;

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
          freeText: symptomQuery.trim(),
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
  }, [guestAge, guestAgeMonths, selectedSymptoms, symptomQuery]);

  // Bảng tra cứu khung giờ cố định 30 phút (07:30 - 20:00): còn trống / đã kín / chưa có lịch / đã qua giờ
  const availableByStart = useMemo(() => {
    const map = new Map();
    availableSlots.forEach((opt) => {
      const start = formatTimeShort(opt.startTime);
      if (start !== '--:--') {
        map.set(start, {
          availableCount: Number(opt.availableCount || 0),
          endTime: formatTimeShort(opt.endTime),
        });
      }
    });
    return map;
  }, [availableSlots]);

  const bookedStartTimesForSpecialty = useMemo(() => {
    const bookedSet = new Set();
    dbSlots.forEach((slot) => {
      const slotDate = slot.workDate || slot.date;
      if (slotDate !== selectedDate) return;
      const isBooked = Boolean(slot.book || slot.isBooked);
      if (!isBooked) return;
      const docId = Number(slot.doctor?.doctor_id ?? slot.doctor_id);
      const doc = doctorMap.get(docId) || slot.doctor;
      const docSpec = doc?.specialty;
      if (!matchesSpecialtyName(docSpec, selectedSpecialty)) return;
      const start = formatTimeShort(slot.startTime);
      if (start !== '--:--') {
        bookedSet.add(start);
      }
    });
    return bookedSet;
  }, [dbSlots, selectedDate, selectedSpecialty, doctorMap]);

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
    if (selectedSymptoms.length === 0 && !symptomQuery.trim()) {
      showToast?.('Vui lòng chọn vùng cần khám hoặc nhập triệu chứng.', 'error');
      return;
    }
    if (!selectedStartTime) {
      showToast?.('Vui lòng chọn ngày và khung giờ khám còn trống.', 'error');
      return;
    }

    const finalSymptoms = [...selectedSymptoms];
    const extraNote = symptomQuery.trim();
    if (extraNote && !normalizedSelectedSet.has(normalizeVietnamese(extraNote))) {
      finalSymptoms.push(extraNote);
    }
    const combinedReason = finalSymptoms.join(', ');
    const resolvedSpecialty =
      selectedSpecialty ||
      suggestion?.suggestedDepartment ||
      (parsedAge < 16 ? 'Nhi' : 'Nội tổng quát');

    const payload = {
      patientName: guestName.trim(),
      patientAge: parsedAge,
      patientAgeMonths: parsedAge === 0 ? parsedMonths : null,
      weightKg: null,
      allergies: null,
      phone: guestPhone.trim(),
      email: null,
      specialty: resolvedSpecialty,
      department: resolvedSpecialty,
      date: selectedDate,
      startTime: selectedStartTime,
      symptoms: finalSymptoms,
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
      const slotTimeLabel = selectedSlotTime || formatTimeShort(bookedData.startTime);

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
      setSelectedSymptoms([]);
      setSymptomQuery('');
      setSymptomDropdownOpen(false);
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

  const performLookupByPhone = async (phoneValue) => {
    const trimmedPhone = String(phoneValue || '').trim();
    const digits = trimmedPhone.replace(/[^0-9]/g, '');
    if (digits.length < 8) {
      setLookupError('Vui lòng nhập số điện thoại hợp lệ (tối thiểu 8 chữ số).');
      return;
    }
    setLookupLoading(true);
    setLookupError('');
    setLookupSearched(true);
    setExpandedTicketId(null);
    try {
      const res = await appointmentApi.publicLookupByPhone(trimmedPhone);
      const list = Array.isArray(res.data) ? res.data : [];
      setLookupResults(list);
    } catch (err) {
      setLookupResults([]);
      setLookupError(err.message || 'Không tra cứu được lịch hẹn cho số điện thoại này.');
    } finally {
      setLookupLoading(false);
    }
  };

  const handlePublicLookup = async (e) => {
    e.preventDefault();
    await performLookupByPhone(lookupPhone);
  };

  const handleCancelById = async (appItem) => {
    const appId = Number(appItem?.appoinments_id);
    const phoneToUse = appItem?.phone || lookupPhone.trim();
    if (!appId || !phoneToUse) return;
    setCancellingId(appId);
    try {
      const res = await appointmentApi.publicCancel(appId, phoneToUse);
      const updated = res.data || { ...appItem, status: 'CANCELLED' };
      setLookupResults((prev) =>
        prev.map((item) => (Number(item.appoinments_id) === appId ? updated : item))
      );
      await loadAllSlots();
      showToast?.(`Đã hủy lịch hẹn #${appId} thành công.`);
    } catch (err) {
      showToast?.(err.message || 'Không thể hủy lịch hẹn.', 'error');
    } finally {
      setCancellingId(null);
    }
  };

  const getStatusBadge = (status) => {
    const meta = getStatusBadgeMeta(status, 'Chờ bác sĩ xác nhận');
    return <span className={meta.className}>{meta.label}</span>;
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
      {/* Page Header gọn gàng (bỏ thanh tab phụ trùng lặp) */}
      <div className="page-header page-header--compact">
        <div>
          <h1 className="page-title">
            {isLookupView ? 'Lịch sử đặt lịch khám bệnh' : 'Đặt lịch khám nhanh'}
          </h1>
          <p className="page-subtitle">
            {isLookupView
              ? 'Nhập số điện thoại để xem, lấy phiếu hẹn hoặc hủy lịch.'
              : 'Điền thông tin cơ bản và chọn khung giờ trống bên dưới.'}
          </p>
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
                    borderColor: '#244d54',
                    background: '#edf7f5',
                    color: '#151515',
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
                        setLookupPhone(lastBookedAppointment.phone || guestPhone);
                        setLookupResults([lastBookedAppointment]);
                        setLookupSearched(true);
                        setExpandedTicketId(lastBookedAppointment.appoinments_id);
                        setLookupError('');
                        setActiveView('patient-lookup');
                      }}
                    >
                      Xem lịch sử đặt lịch khám bệnh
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
                    Đặt lịch với tài khoản của bạn <strong>{currentUser}</strong>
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
            </div>

            {/* Vùng cần khám / Triệu chứng — Searchable List / Autocomplete gọn nhẹ */}
            <div className="symptom-chips-box symptom-autocomplete" ref={symptomBoxRef}>
              <label className="symptom-chips-label" htmlFor="patientSymptomSearch">
                Vùng cần khám / Triệu chứng *
              </label>

              {selectedSymptoms.length > 0 && (
                <div className="symptom-selected-chips" aria-label="Các vùng và triệu chứng đã chọn">
                  {selectedSymptoms.map((item) => (
                    <button
                      key={item}
                      type="button"
                      className="region-pill-chip"
                      onClick={() => handleRemoveSymptom(item)}
                      title={`Bỏ chọn ${item}`}
                      aria-label={`Bỏ chọn ${item}`}
                    >
                      <span>{item}</span>
                      <X size={14} aria-hidden="true" />
                    </button>
                  ))}
                </div>
              )}

              <div className="symptom-search-wrap">
                <Search size={18} className="symptom-search-icon" aria-hidden="true" />
                <input
                  id="patientSymptomSearch"
                  type="text"
                  className="form-control symptom-search-input"
                  value={symptomQuery}
                  onFocus={() => setSymptomDropdownOpen(true)}
                  onChange={(e) => {
                    setSymptomQuery(e.target.value);
                    setSymptomDropdownOpen(true);
                  }}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter') {
                      e.preventDefault();
                      if (canAddCustomSymptom) {
                        handleAddCustomSymptom();
                      } else if (filteredSymptomOptions.length === 1) {
                        handleSelectSymptomOption(filteredSymptomOptions[0]);
                      }
                    } else if (e.key === 'Escape') {
                      setSymptomDropdownOpen(false);
                    }
                  }}
                  placeholder="Gõ triệu chứng (vd: ho, dau bung, mất ngủ)..."
                  maxLength={200}
                  autoComplete="off"
                  role="combobox"
                  aria-expanded={symptomDropdownOpen}
                  aria-controls="symptom-autocomplete-listbox"
                />
                {symptomQuery && (
                  <button
                    type="button"
                    className="symptom-search-clear"
                    onClick={() => setSymptomQuery('')}
                    aria-label="Xóa từ khóa tìm kiếm"
                  >
                    <X size={16} aria-hidden="true" />
                  </button>
                )}
              </div>

              {symptomDropdownOpen && (
                <div
                  id="symptom-autocomplete-listbox"
                  className="symptom-dropdown"
                  role="listbox"
                  aria-label="Danh sách gợi ý vùng khám và triệu chứng"
                >
                  {canAddCustomSymptom && (
                    <button
                      type="button"
                      className="symptom-add-custom-row"
                      onClick={handleAddCustomSymptom}
                    >
                      <Plus size={18} aria-hidden="true" />
                      <span>
                        Thêm nội dung này: <strong>&ldquo;{trimmedSymptomQuery}&rdquo;</strong>
                      </span>
                    </button>
                  )}

                  {filteredSymptomOptions.length > 0 ? (
                    filteredSymptomOptions.map((opt) => {
                      const isSelected = normalizedSelectedSet.has(
                        normalizeVietnamese(opt.label)
                      );
                      return (
                        <button
                          key={opt.label}
                          type="button"
                          role="option"
                          aria-selected={isSelected}
                          className={`symptom-option-row ${isSelected ? 'is-selected' : ''}`}
                          onClick={() => handleSelectSymptomOption(opt)}
                        >
                          <div className="symptom-option-text">
                            <span className="symptom-option-label">{opt.label}</span>
                            <span className="symptom-option-meta">
                              {opt.group}
                              {opt.specialty
                                ? ` · ${opt.specialty === 'Nhi' ? 'Nhi khoa' : opt.specialty}`
                                : ''}
                            </span>
                          </div>
                          {isSelected && (
                            <Check size={18} className="symptom-option-check" aria-hidden="true" />
                          )}
                        </button>
                      );
                    })
                  ) : (
                    !canAddCustomSymptom && (
                      <div className="symptom-dropdown-empty">
                        Không có mục gợi ý khác phù hợp.
                      </div>
                    )
                  )}
                </div>
              )}

              <p className="symptom-search-hint">
                Có thể gõ không dấu (vd: <em>dau bung</em>, <em>ho</em>) và chọn nhiều mục cùng lúc.
              </p>
            </div>

            {/* Gợi ý khoa phù hợp (theo tuổi trước, không tự chẩn đoán) */}
            {(suggestion?.suggestedDepartment || suggestLoading) && (
              <div className="suggestion-banner" style={{ marginBottom: '18px' }}>
                <div className="suggestion-banner-main">
                  <Stethoscope size={18} color="#244d54" style={{ flexShrink: 0, marginTop: '2px' }} />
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
                  onClick={loadAllSlots}
                  disabled={loadingSlots}
                >
                  <RefreshCw size={14} />
                  <span>Cập nhật giờ trống</span>
                </button>
              </div>

              <div className="slot-legend" aria-label="Chú thích trạng thái khung giờ">
                <span className="slot-legend-item">
                  <span className="slot-legend-swatch is-available" aria-hidden="true" />
                  <span>Còn trống</span>
                </span>
                <span className="slot-legend-item">
                  <span className="slot-legend-swatch is-selected" aria-hidden="true" />
                  <span>Đang chọn</span>
                </span>
                <span className="slot-legend-item">
                  <span className="slot-legend-swatch is-booked" aria-hidden="true" />
                  <span>Đã kín</span>
                </span>
                <span className="slot-legend-item">
                  <span className="slot-legend-swatch is-empty" aria-hidden="true" />
                  <span>Chưa có lịch</span>
                </span>
              </div>

              {loadingSlots ? (
                <div className="empty-box">Đang tải khung giờ khám...</div>
              ) : (
                <div className="patient-sessions-stack">
                  {FIXED_SLOT_SECTIONS.map((section) => (
                    <div key={section.key} className="patient-session-group">
                      <div className="patient-session-title">{section.label}</div>
                      <div className="slots-grid">
                        {section.slots.map((slot) => {
                          const timeKey = `${slot.startTime} - ${slot.endTime}`;
                          const isPast = isSlotInPast(selectedDate, slot.startTime);
                          const info = availableByStart.get(slot.startTime);
                          const availableCount = info?.availableCount || 0;
                          const isAvailable = !isPast && availableCount > 0;
                          const isBooked =
                            !isPast && !isAvailable && bookedStartTimesForSpecialty.has(slot.startTime);
                          const isSelected = isAvailable && selectedStartTime === slot.startTime;

                          let stateClass = 'slot-btn--unavailable';
                          let stateLabel = 'Chưa có lịch';
                          if (isPast) {
                            stateClass = 'slot-btn--past';
                            stateLabel = 'Đã qua giờ';
                          } else if (isSelected) {
                            stateClass = 'selected';
                            stateLabel = 'Đang chọn';
                          } else if (isAvailable) {
                            stateClass = '';
                            stateLabel = `Còn ${availableCount} chỗ trống`;
                          } else if (isBooked) {
                            stateClass = 'slot-btn--booked';
                            stateLabel = 'Đã kín';
                          }

                          return (
                            <button
                              key={slot.startTime}
                              type="button"
                              disabled={!isAvailable}
                              aria-pressed={isSelected}
                              className={`slot-btn ${stateClass}`}
                              onClick={() => {
                                if (!isAvailable) return;
                                setSelectedStartTime(slot.startTime);
                                setSelectedSlotTime(timeKey);
                              }}
                            >
                              <span className="slot-time">{timeKey}</span>
                              <span className="slot-state">{stateLabel}</span>
                            </button>
                          );
                        })}
                      </div>
                    </div>
                  ))}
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

      {/* ==================== TRANG LỊCH CỦA TÔI (CHỈ 1 Ô SĐT + NÚT TRA CỨU) ==================== */}
      {isLookupView && (
        <div className="card lookup-minimal-card">
          <form onSubmit={handlePublicLookup} className="phone-lookup-form">
            <div className="form-field" style={{ flex: 1, minWidth: 0 }}>
              <label className="form-label" htmlFor="lookupPhoneInput">
                Số điện thoại đã đặt lịch
              </label>
              <input
                id="lookupPhoneInput"
                type="tel"
                inputMode="tel"
                className="form-control"
                value={lookupPhone}
                onChange={(e) => setLookupPhone(e.target.value)}
                placeholder="Nhập SĐT, ví dụ: 0912345678"
                required
              />
            </div>

            <button
              type="submit"
              className="btn btn-primary phone-lookup-btn"
              disabled={lookupLoading}
            >
              {lookupLoading ? 'Đang tìm...' : 'Tra cứu'}
            </button>
          </form>

          {lookupError && (
            <div
              className="empty-box"
              style={{
                marginTop: '16px',
                borderColor: '#FCA5A5',
                background: '#FEF2F2',
                color: '#991B1B',
              }}
            >
              {lookupError}
            </div>
          )}

          {!lookupError && lookupSearched && lookupResults.length === 0 && (
            <div className="empty-box" style={{ marginTop: '16px' }}>
              Chưa tìm thấy lịch hẹn nào cho số điện thoại <strong>{lookupPhone}</strong>.
            </div>
          )}

          {lookupResults.length > 0 && (
            <div className="lookup-cards-list">
              {lookupResults.map((app) => {
                const { name, specialty } = resolveDoctorDisplay(app);
                const appId = app.appoinments_id;
                const isCompleted = app.status === 'COMPLETED';
                const isCancelled =
                  app.status === 'CANCELLED' ||
                  (app.status && app.status.startsWith('REJECT'));
                const canCancel = !isCompleted && !isCancelled;
                const isTicketOpen = expandedTicketId === appId;

                return (
                  <article key={appId} className="lookup-apt-card">
                    <div className="lookup-apt-top">
                      <div>
                        <span className="lookup-apt-code">Mã #{appId}</span>
                        <h3 className="lookup-apt-spec">{specialty}</h3>
                      </div>
                      {getStatusBadge(app.status)}
                    </div>

                    <div className="lookup-apt-meta">
                      <div>
                        <strong>Ngày khám:</strong> {formatDateVN(app.date)}
                      </div>
                      <div>
                        <strong>Giờ khám:</strong> {formatTimeShort(app.startTime)}
                      </div>
                      <div>
                        <strong>Bác sĩ:</strong> {name}
                      </div>
                      <div>
                        <strong>Bệnh nhân:</strong> {app.patientName || '--'}
                      </div>
                    </div>

                    <div className="lookup-apt-actions">
                      <button
                        type="button"
                        className="btn btn-outline-primary btn-sm"
                        onClick={() =>
                          setExpandedTicketId((prev) => (prev === appId ? null : appId))
                        }
                      >
                        {isTicketOpen ? 'Ẩn phiếu hẹn' : 'Xem phiếu hẹn'}
                      </button>

                      {canCancel && (
                        <button
                          type="button"
                          className="btn btn-danger-outline btn-sm"
                          onClick={() => handleCancelById(app)}
                          disabled={cancellingId === appId}
                        >
                          {cancellingId === appId ? 'Đang hủy...' : 'Hủy lịch'}
                        </button>
                      )}
                    </div>

                    {isTicketOpen && (
                      <div style={{ marginTop: '14px' }}>
                        <AppointmentTicketCard
                          appointmentId={appId}
                          patientName={app.patientName}
                          phone={app.phone}
                          doctorName={name}
                          specialty={specialty}
                          dateLabel={formatDateVN(app.date)}
                          timeLabel={formatTimeShort(app.startTime)}
                          rawDate={app.date}
                          rawStartTime={app.startTime}
                        />
                      </div>
                    )}
                  </article>
                );
              })}
            </div>
          )}
        </div>
      )}

    </div>
  );
}
