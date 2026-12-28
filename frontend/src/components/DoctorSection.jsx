import React, { useState, useEffect, useMemo } from 'react';
import {
  Activity,
  AlertTriangle,
  Baby,
  Calendar,
  Check,
  CheckCircle2,
  Clock,
  Eraser,
  FilePlus2,
  History,
  Lock,
  Plus,
  Printer,
  RefreshCw,
  Save,
  Search,
  Stethoscope,
  Syringe,
  Trash2,
  X,
} from 'lucide-react';
import MedicalDocumentPrintModal from './MedicalDocumentPrintModal';
import PatientHistoryModal from './PatientHistoryModal';
import {
  doctorApi,
  slotApi,
  medicalRecordsApi,
  healthMetricsApi,
  catalogApi,
  childApi,
} from '../services/api';
import {
  getTodayVN,
  formatDateVN,
  formatTimeShort,
  formatPatientAge as formatAgeValue,
  parsePrescriptionItems,
} from '../utils/formatters';

const addDaysToISO = (isoDate, days) => {
  const base = isoDate ? new Date(`${isoDate}T00:00:00`) : new Date();
  if (Number.isNaN(base.getTime())) return '';
  base.setDate(base.getDate() + days);
  const y = base.getFullYear();
  const m = String(base.getMonth() + 1).padStart(2, '0');
  const d = String(base.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
};

const formatDateTimeShort = (dtStr) => {
  if (!dtStr) return 'Chưa ghi nhận';
  const str = String(dtStr);
  if (str.includes('T')) {
    const [d, t] = str.split('T');
    return `${t.slice(0, 5)} (${formatDateVN(d)})`;
  }
  return str.slice(0, 16);
};

const SLOT_DURATION_OPTIONS = [15, 30, 45, 60];

const SHIFT_PRESET_CONFIG = {
  MORNING: {
    key: 'MORNING',
    label: 'Buổi Sáng',
    starts: ['07:30', '08:00'],
    ends: ['10:00', '10:30', '11:00'],
    gridStart: '07:30',
    gridEnd: '12:00',
  },
  AFTERNOON: {
    key: 'AFTERNOON',
    label: 'Buổi Chiều',
    starts: ['12:00', '12:30', '13:00'],
    ends: ['17:00', '17:30', '18:00'],
    gridStart: '12:00',
    gridEnd: '18:00',
  },
  EVENING: {
    key: 'EVENING',
    label: 'Buổi Tối',
    starts: ['18:00', '18:30'],
    ends: ['20:00'],
    gridStart: '18:00',
    gridEnd: '20:00',
  },
};

const toMinutes = (hhmm) => {
  const [h, m] = String(hhmm || '00:00').split(':').map(Number);
  return h * 60 + m;
};

const toHHMM = (minutes) => {
  const h = Math.floor(minutes / 60);
  const m = minutes % 60;
  return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`;
};

const buildSessionSlotsGrid = (gridStart, gridEnd, preferredStart, durationMinutes) => {
  const baseline = toMinutes(gridStart);
  const chosenStart = toMinutes(preferredStart);
  const limitEnd = toMinutes(gridEnd);
  const startMin =
    chosenStart >= baseline && (chosenStart - baseline) % durationMinutes === 0
      ? baseline
      : chosenStart;

  const list = [];
  for (let cur = startMin; cur + durationMinutes <= limitEnd; cur += durationMinutes) {
    const startTime = toHHMM(cur);
    const endTime = toHHMM(cur + durationMinutes);
    list.push({
      key: `${startTime}-${endTime}`,
      startTime,
      endTime,
    });
  }
  return list;
};

const getShortWeekdayVN = (isoDate) => {
  if (!isoDate) return '';
  const dt = new Date(`${isoDate}T00:00:00`);
  if (Number.isNaN(dt.getTime())) return '';
  const days = ['CN', 'T2', 'T3', 'T4', 'T5', 'T6', 'T7'];
  return days[dt.getDay()];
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

const hasRealAllergies = (allergies) => {
  if (!allergies || !String(allergies).trim()) return false;
  return String(allergies)
    .split(/[,;/\n|]+/)
    .some((raw) => {
      const clean = stripAccentsAndLower(raw)
        .replace(/^(di ung thuoc|di ung khang sinh|di ung voi|di ung)\s+/, '')
        .replace(/^[^\p{L}\p{N}]+|[^\p{L}\p{N}]+$/gu, '')
        .trim();
      return clean.length >= 2 && !NON_ALLERGY_TOKENS.has(clean);
    });
};

const detectAllergyConflicts = (allergies, prescriptionText) => {
  if (!allergies || !prescriptionText) return [];
  const normPrescription = String(prescriptionText)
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

const formatPatientAge = (app) =>
  formatAgeValue(app?.patientAge, app?.patientAgeMonths, '--');

const UNIT_OPTIONS = ['Viên', 'Gói', 'Chai', 'Lọ', 'Ống', 'Tuýp', 'Xịt'];
const USAGE_SUGGESTIONS = [
  'Uống sau ăn',
  'Uống trước ăn 30 phút',
  'Uống khi sốt > 38.5°C',
  'Nhỏ mũi',
  'Bôi ngoài da',
  'Uống nhiều nước',
];
const CLS_PRESETS = [
  'Xét nghiệm máu (CTM)',
  'Đường huyết / HbA1c',
  'Tổng phân tích nước tiểu',
  'Siêu âm',
  'Điện tim (ECG)',
  'X-quang',
];

const createEmptyRxRow = (days = 5) => ({
  id: `${Date.now()}_${Math.random().toString(36).slice(2, 7)}`,
  drugName: '',
  unit: 'Viên',
  days: String(days),
  morning: '',
  noon: '',
  afternoon: '',
  evening: '',
  totalQty: '',
  manualTotal: false,
  usage: 'Uống sau ăn',
});

const computeRowTotal = (row) => {
  const sumPerDay =
    (Number(row.morning) || 0) +
    (Number(row.noon) || 0) +
    (Number(row.afternoon) || 0) +
    (Number(row.evening) || 0);
  const days = Number(row.days) || 0;
  if (sumPerDay <= 0 || days <= 0) return '';
  const total = Math.round(sumPerDay * days * 100) / 100;
  return String(total);
};

const buildPrescriptionTextSummary = (rows, fallbackText = '') => {
  const validRows = (rows || []).filter((r) => r.drugName && r.drugName.trim());
  if (validRows.length === 0) return fallbackText || '';
  return validRows
    .map((r) => {
      const doses = [
        r.morning ? `Sáng ${r.morning}` : null,
        r.noon ? `Trưa ${r.noon}` : null,
        r.afternoon ? `Chiều ${r.afternoon}` : null,
        r.evening ? `Tối ${r.evening}` : null,
      ]
        .filter(Boolean)
        .join(', ');
      const qtyPart = r.totalQty ? `${r.totalQty} ${r.unit || 'Viên'}` : r.unit || 'Viên';
      const detailParts = [
        doses || null,
        r.days ? `${r.days} ngày` : null,
        `SL: ${qtyPart}`,
        r.usage ? r.usage.trim() : null,
      ].filter(Boolean);
      return `${r.drugName.trim()} - ${detailParts.join(' | ')}`;
    })
    .join('\n');
};

const parseLegacyOrStructuredCls = (raw) => {
  if (!raw) return { selected: [], note: '' };
  const lines = String(raw).split(/\r?\n/);
  const selected = [];
  const otherLines = [];
  lines.forEach((line) => {
    const trimmed = line.replace(/^-\s*/, '').trim();
    if (!trimmed) return;
    if (CLS_PRESETS.includes(trimmed)) {
      selected.push(trimmed);
    } else {
      otherLines.push(trimmed);
    }
  });
  return { selected, note: otherLines.join('\n') };
};

const createEmptyExamState = (app = null, existing = null, doctorInfo = null) => {
  const clsParsed = parseLegacyOrStructuredCls(existing?.paraclinicalOrders);
  const parsedItems = parsePrescriptionItems(existing?.prescriptionItemsJson);
  const rxItems =
    parsedItems.length > 0
      ? parsedItems.map((it, idx) => ({
          id: `loaded_${idx}_${Date.now()}`,
          drugName: it.drugName || '',
          unit: it.unit || 'Viên',
          days: it.days != null ? String(it.days) : '5',
          morning: it.morning != null && it.morning !== 0 ? String(it.morning) : '',
          noon: it.noon != null && it.noon !== 0 ? String(it.noon) : '',
          afternoon: it.afternoon != null && it.afternoon !== 0 ? String(it.afternoon) : '',
          evening: it.evening != null && it.evening !== 0 ? String(it.evening) : '',
          totalQty: it.totalQty != null ? String(it.totalQty) : '',
          manualTotal: true,
          usage: it.usage || 'Uống sau ăn',
        }))
      : [createEmptyRxRow(5)];

  return {
    medical_recordId: existing ? existing.medical_id || existing.medical_recordId : null,
    recordStatus: existing?.recordStatus || 'FINAL',
    reason: existing?.reason ?? app?.reason ?? '',
    diagnosis: existing?.diagnosis || '',
    icdCode: existing?.icdCode || '',
    secondaryDiagnosis: existing?.secondaryDiagnosis || '',
    clinicalNotes: existing?.clinicalNotes || '',
    clsSelected: clsParsed.selected,
    clsNote: clsParsed.note,
    vitalBpSystolic: existing?.vitalBpSystolic != null ? String(existing.vitalBpSystolic) : '',
    vitalBpDiastolic: existing?.vitalBpDiastolic != null ? String(existing.vitalBpDiastolic) : '',
    vitalHeartRate: existing?.vitalHeartRate != null ? String(existing.vitalHeartRate) : '',
    vitalTemperature: existing?.vitalTemperature != null ? String(existing.vitalTemperature) : '',
    vitalBloodSugar: existing?.vitalBloodSugar != null ? String(existing.vitalBloodSugar) : '',
    vitalBloodSugarUnit: existing?.vitalBloodSugarUnit || 'mg/dL',
    patientWeightKg:
      existing?.patientWeightKg != null
        ? String(existing.patientWeightKg)
        : app?.patientWeightKg != null
        ? String(app.patientWeightKg)
        : '',
    vitalHeightCm: existing?.vitalHeightCm != null ? String(existing.vitalHeightCm) : '',
    prescriptionSource: existing?.prescriptionSource || 'Toa mua tại quầy',
    prescriptionItems: rxItems,
    legacyPrescriptionText: parsedItems.length === 0 ? existing?.prescription || '' : '',
    treatment: existing?.treatment || '',
    note: existing?.note || '',
    disposition: existing?.disposition || (existing?.followUpDate ? 'Hẹn tái khám' : 'Cấp toa cho về'),
    followUpDate: existing?.followUpDate || '',
    followUpTime: existing?.followUpTime || '',
    followUpNote: existing?.followUpNote || '',
    examFee: existing?.examFee != null ? String(existing.examFee) : '',
    medicineFee: existing?.medicineFee != null ? String(existing.medicineFee) : '',
    confirmAllergyOverride: Boolean(existing?.allergyWarningConfirmed),
    departmentName: existing?.departmentName || doctorInfo?.specialty || '',
  };
};

export default function DoctorSection({
  currentUser,
  showToast,
  mobileTab = 'queue',
  onMobileTabChange,
  historySignal = 0,
}) {
  const [doctorInfo, setDoctorInfo] = useState(null);
  const [doctorId, setDoctorId] = useState('');
  const [workspaceTab, setWorkspaceTab] = useState('workbench'); // 'workbench' | 'slots'
  const [density, setDensity] = useState(() => {
    const saved = localStorage.getItem('EMEDICAL_UI_DENSITY');
    return saved === 'compact' ? 'compact' : 'comfortable';
  });

  // Queue & Filters (Left column)
  const [selectedDate, setSelectedDate] = useState(getTodayVN);
  const [queueDeptFilter, setQueueDeptFilter] = useState('ALL');
  const [queueSearch, setQueueSearch] = useState('');
  const [queueStatusFilter, setQueueStatusFilter] = useState('ALL'); // 'ALL' | 'WAITING' | 'IN_PROGRESS' | 'COMPLETED'

  const [slots, setSlots] = useState([]);
  const [appointments, setAppointments] = useState([]);
  const [medicalRecords, setMedicalRecords] = useState([]);
  const [catalogTree, setCatalogTree] = useState(null);
  const [loading, setLoading] = useState(false);
  const [busyAppointmentId, setBusyAppointmentId] = useState(null);

  // Selected patient & active exam form (Right column)
  const [selectedAppId, setSelectedAppId] = useState(null);
  const [examForm, setExamForm] = useState(() => createEmptyExamState());
  const [isDirty, setIsDirty] = useState(false);
  const [savingExam, setSavingExam] = useState(false);
  const [historyCount, setHistoryCount] = useState(0);

  // Modals & Drawers
  const [showHistoryModal, setShowHistoryModal] = useState(false);
  const [printContext, setPrintContext] = useState(null);
  const [patientMetricsModal, setPatientMetricsModal] = useState(null);
  const [childDrawer, setChildDrawer] = useState(null);
  const [newVacForm, setNewVacForm] = useState({
    vaccineName: '',
    doseNumber: '',
    scheduledDate: '',
    administeredDate: '',
    status: 'PLANNED',
    notes: '',
  });
  const [savingVac, setSavingVac] = useState(false);

  // Slot Management State (07:30 - 20:00, duration + shift presets + multi-day batch sync)
  const [slotDuration, setSlotDuration] = useState(30);
  const [applyDates, setApplyDates] = useState(() => [getTodayVN()]);
  const [shiftEnabled, setShiftEnabled] = useState({
    MORNING: false,
    AFTERNOON: false,
    EVENING: false,
  });
  const [shiftBounds, setShiftBounds] = useState({
    MORNING: { start: '07:30', end: '11:00' },
    AFTERNOON: { start: '13:00', end: '17:30' },
    EVENING: { start: '18:00', end: '20:00' },
  });
  const [checkedSlotKeys, setCheckedSlotKeys] = useState(new Set());
  const [savingSlot, setSavingSlot] = useState(false);

  useEffect(() => {
    if (mobileTab === 'slots') {
      setWorkspaceTab('slots');
    } else {
      setWorkspaceTab('workbench');
    }
  }, [mobileTab]);

  useEffect(() => {
    if (historySignal > 0) {
      if (selectedApp) {
        setShowHistoryModal(true);
      } else {
        showToast?.('Vui lòng chọn bệnh nhân trong hàng đợi trước để xem lịch sử.', 'error');
      }
    }
  }, [historySignal]);

  const handleToggleDensity = (nextDensity) => {
    setDensity(nextDensity);
    localStorage.setItem('EMEDICAL_UI_DENSITY', nextDensity);
  };

  useEffect(() => {
    if (currentUser) {
      resolveDoctor();
      loadCatalog();
    }
  }, [currentUser]);

  useEffect(() => {
    if (doctorId) {
      loadAllDoctorData(doctorId);
    }
  }, [doctorId]);

  const loadCatalog = async () => {
    try {
      const res = await catalogApi.getTree();
      setCatalogTree(res.data || null);
    } catch {
      setCatalogTree(null);
    }
  };

  const resolveDoctor = async () => {
    try {
      const meRes = await doctorApi.getMe();
      if (meRes?.data?.doctor_id) {
        setDoctorInfo(meRes.data);
        setDoctorId(String(meRes.data.doctor_id));
        return;
      }
    } catch {
      // fallback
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
      const appList = Array.isArray(appsRes.data) ? appsRes.data : [];
      const recList = Array.isArray(recsRes.data) ? recsRes.data : [];
      setSlots(Array.isArray(slotsRes.data) ? slotsRes.data : []);
      setAppointments(appList);
      setMedicalRecords(recList);

      // Sync selected appointment if already selected
      setSelectedAppId((prevId) => {
        if (prevId && appList.some((a) => a.appoinments_id === prevId)) {
          return prevId;
        }
        return null;
      });
    } catch (err) {
      showToast?.(err.message || 'Không thể tải dữ liệu ca khám.', 'error');
    } finally {
      setLoading(false);
    }
  };

  const findExistingRecord = (app) => {
    if (!medicalRecords.length || app?.appoinments_id == null) return null;
    return (
      medicalRecords.find(
        (rec) =>
          (rec.appointmentId != null && Number(rec.appointmentId) === Number(app.appoinments_id)) ||
          (rec.appoinmentId != null && Number(rec.appoinmentId) === Number(app.appoinments_id))
      ) || null
    );
  };

  const queueAppointments = useMemo(() => {
    const q = stripAccentsAndLower(queueSearch);
    return appointments
      .filter(
        (app) =>
          app.status !== 'CANCELLED' &&
          app.status !== 'NO_SHOW_CANCELLED' &&
          !(app.status && app.status.startsWith('REJECT'))
      )
      .filter((app) => !selectedDate || app.date === selectedDate)
      .filter((app) => {
        if (queueDeptFilter === 'ALL') return true;
        const appDept = app.doctor?.specialty || doctorInfo?.specialty || '';
        return appDept.toLowerCase() === queueDeptFilter.toLowerCase();
      })
      .filter((app) => {
        if (queueStatusFilter === 'ALL') return true;
        if (queueStatusFilter === 'WAITING') {
          return isPendingStatus(app.status) || app.status === 'CONFIRMED';
        }
        if (queueStatusFilter === 'IN_PROGRESS') {
          return app.status === 'IN_PROGRESS';
        }
        if (queueStatusFilter === 'COMPLETED') {
          return app.status === 'COMPLETED';
        }
        return true;
      })
      .filter((app) => {
        if (!q) return true;
        const name = stripAccentsAndLower(
          app.patientName || app.user?.full_name || app.user?.username || ''
        );
        const phone = String(app.phone || '');
        const pid = String(app.patient_id || app.user?.user_id || app.appoinments_id || '');
        return name.includes(q) || phone.includes(q) || pid.includes(q);
      })
      .sort((a, b) => {
        const order = (st) => {
          if (st === 'IN_PROGRESS') return 0;
          if (st === 'CONFIRMED' || isPendingStatus(st)) return 1;
          if (st === 'NO_SHOW_PENDING_CALL') return 2;
          return 3;
        };
        const diff = order(a.status) - order(b.status);
        if (diff !== 0) return diff;
        const qA = a.queueOrder != null ? Number(a.queueOrder) : Number.MAX_SAFE_INTEGER;
        const qB = b.queueOrder != null ? Number(b.queueOrder) : Number.MAX_SAFE_INTEGER;
        if (qA !== qB) return qA - qB;
        return String(a.startTime || '').localeCompare(String(b.startTime || ''));
      });
  }, [appointments, selectedDate, queueDeptFilter, queueStatusFilter, queueSearch, doctorInfo]);

  const selectedApp = useMemo(
    () => appointments.find((a) => a.appoinments_id === selectedAppId) || null,
    [appointments, selectedAppId]
  );

  // Auto-select first patient in queue when none selected
  useEffect(() => {
    if (!selectedApp && queueAppointments.length > 0 && !isDirty) {
      const first = queueAppointments[0];
      const existing = findExistingRecord(first);
      setSelectedAppId(first.appoinments_id);
      setExamForm(createEmptyExamState(first, existing, doctorInfo));
      setIsDirty(false);
    }
  }, [queueAppointments, selectedApp, isDirty, medicalRecords, doctorInfo]);

  // Fetch patient history count whenever selected patient changes
  useEffect(() => {
    if (!selectedApp?.appoinments_id) {
      setHistoryCount(0);
      return;
    }
    let cancelled = false;
    medicalRecordsApi
      .getPatientHistory({ appointmentId: selectedApp.appoinments_id })
      .then((res) => {
        if (!cancelled) {
          setHistoryCount(Array.isArray(res.data) ? res.data.length : 0);
        }
      })
      .catch(() => {
        if (!cancelled) setHistoryCount(0);
      });
    return () => {
      cancelled = true;
    };
  }, [selectedApp?.appoinments_id, medicalRecords.length]);

  const selectQueuePatient = (app) => {
    if (!app || app.appoinments_id === selectedAppId) return;
    if (isDirty) {
      const ok = window.confirm(
        'Phiếu khám hiện tại đang có thay đổi chưa lưu. Bạn có chắc muốn chuyển sang bệnh nhân khác?'
      );
      if (!ok) return;
    }
    const existing = findExistingRecord(app);
    setSelectedAppId(app.appoinments_id);
    setExamForm(createEmptyExamState(app, existing, doctorInfo));
    setIsDirty(false);
    onMobileTabChange?.('exam');
  };

  const updateExamField = (patch) => {
    setExamForm((prev) => ({ ...prev, ...patch }));
    setIsDirty(true);
  };

  // Catalog helpers for Khối C
  const catalogDepartments = useMemo(() => {
    const depts = Array.isArray(catalogTree?.departments) ? catalogTree.departments : [];
    const currentDept =
      selectedApp?.doctor?.specialty || doctorInfo?.specialty || '';
    if (!currentDept) return depts;
    return [...depts].sort((a, b) => {
      const aMatch = a.name?.toLowerCase() === currentDept.toLowerCase() ? 0 : 1;
      const bMatch = b.name?.toLowerCase() === currentDept.toLowerCase() ? 0 : 1;
      return aMatch - bMatch;
    });
  }, [catalogTree, selectedApp, doctorInfo]);

  const catalogSymptomChips = useMemo(() => {
    const seen = new Set();
    const list = [];
    catalogDepartments.forEach((dept) => {
      (dept.diseases || []).forEach((dis) => {
        (dis.symptoms || []).forEach((sym) => {
          if (sym.active === false) return;
          const key = sym.name?.toLowerCase();
          if (key && !seen.has(key)) {
            seen.add(key);
            list.push(sym.name);
          }
        });
      });
    });
    return list;
  }, [catalogDepartments]);

  const catalogDiseaseSuggestions = useMemo(() => {
    const list = [];
    catalogDepartments.forEach((dept) => {
      (dept.diseases || []).forEach((dis) => {
        if (dis.active === false) return;
        list.push({ id: dis.id, name: dis.name, department: dept.name });
      });
    });
    return list;
  }, [catalogDepartments]);

  // Live allergy conflict check across structured rows + fallback text
  const combinedDrugNamesForAllergy = useMemo(() => {
    const names = (examForm.prescriptionItems || [])
      .map((r) => (r.drugName || '').trim())
      .filter(Boolean);
    if (examForm.legacyPrescriptionText?.trim()) {
      names.push(examForm.legacyPrescriptionText.trim());
    }
    return names.join('\n');
  }, [examForm.prescriptionItems, examForm.legacyPrescriptionText]);

  const liveAllergyConflicts = useMemo(
    () => detectAllergyConflicts(selectedApp?.patientAllergies, combinedDrugNamesForAllergy),
    [selectedApp?.patientAllergies, combinedDrugNamesForAllergy]
  );

  // Abnormal vitals indicators
  const vitalsAlerts = useMemo(() => {
    const sys = Number(examForm.vitalBpSystolic);
    const dia = Number(examForm.vitalBpDiastolic);
    const hr = Number(examForm.vitalHeartRate);
    const temp = Number(examForm.vitalTemperature);
    const sugar = Number(examForm.vitalBloodSugar);
    const isMmol = examForm.vitalBloodSugarUnit === 'mmol/L';
    return {
      bp:
        (examForm.vitalBpSystolic && (sys >= 140 || sys < 90)) ||
        (examForm.vitalBpDiastolic && (dia >= 90 || dia < 60)),
      hr: examForm.vitalHeartRate && (hr > 100 || hr < 50),
      temp: examForm.vitalTemperature && (temp >= 37.5 || temp < 35.5),
      sugar:
        examForm.vitalBloodSugar &&
        (isMmol ? sugar >= 7.0 || sugar < 3.9 : sugar >= 126 || sugar < 70),
    };
  }, [examForm]);

  // Prescription table handlers
  const handleRxRowChange = (rowId, field, value) => {
    setExamForm((prev) => {
      const nextItems = prev.prescriptionItems.map((row) => {
        if (row.id !== rowId) return row;
        const updated = { ...row, [field]: value };
        if (field === 'totalQty') {
          updated.manualTotal = true;
        } else if (
          field === 'morning' ||
          field === 'noon' ||
          field === 'afternoon' ||
          field === 'evening' ||
          field === 'days'
        ) {
          if (!updated.manualTotal) {
            updated.totalQty = computeRowTotal(updated);
          }
        }
        return updated;
      });
      return {
        ...prev,
        prescriptionItems: nextItems,
        confirmAllergyOverride: field === 'drugName' ? false : prev.confirmAllergyOverride,
      };
    });
    setIsDirty(true);
  };

  const handleAddRxRow = () => {
    setExamForm((prev) => ({
      ...prev,
      prescriptionItems: [...prev.prescriptionItems, createEmptyRxRow(5)],
    }));
    setIsDirty(true);
  };

  const handleRemoveRxRow = (rowId) => {
    setExamForm((prev) => {
      const remaining = prev.prescriptionItems.filter((r) => r.id !== rowId);
      return {
        ...prev,
        prescriptionItems: remaining.length > 0 ? remaining : [createEmptyRxRow(5)],
      };
    });
    setIsDirty(true);
  };

  const handleClearRx = () => {
    if (!window.confirm('Xóa toàn bộ các dòng thuốc trong toa hiện tại?')) return;
    setExamForm((prev) => ({
      ...prev,
      prescriptionItems: [createEmptyRxRow(5)],
      legacyPrescriptionText: '',
      confirmAllergyOverride: false,
    }));
    setIsDirty(true);
  };

  const handleApplyDaysToAll = (days) => {
    setExamForm((prev) => ({
      ...prev,
      prescriptionItems: prev.prescriptionItems.map((row) => {
        const updated = { ...row, days: String(days) };
        if (!updated.manualTotal) {
          updated.totalQty = computeRowTotal(updated);
        }
        return updated;
      }),
    }));
    setIsDirty(true);
  };

  const handleLoadOldPrescription = (oldRecord, { includeDiagnosisAndNote }) => {
    const oldItems = parsePrescriptionItems(oldRecord?.prescriptionItemsJson);
    const mappedItems =
      oldItems.length > 0
        ? oldItems.map((it, idx) => ({
            id: `reused_${idx}_${Date.now()}`,
            drugName: it.drugName || '',
            unit: it.unit || 'Viên',
            days: it.days != null ? String(it.days) : '5',
            morning: it.morning != null && it.morning !== 0 ? String(it.morning) : '',
            noon: it.noon != null && it.noon !== 0 ? String(it.noon) : '',
            afternoon: it.afternoon != null && it.afternoon !== 0 ? String(it.afternoon) : '',
            evening: it.evening != null && it.evening !== 0 ? String(it.evening) : '',
            totalQty: it.totalQty != null ? String(it.totalQty) : '',
            manualTotal: false,
            usage: it.usage || 'Uống sau ăn',
          }))
        : oldRecord?.prescription
        ? oldRecord.prescription
            .split(/\r?\n/)
            .map((line) => line.trim())
            .filter(Boolean)
            .map((line, idx) => {
              const parts = line.split(/\s+-\s+|\s+\|\s+|\t/);
              return {
                ...createEmptyRxRow(5),
                id: `reused_txt_${idx}_${Date.now()}`,
                drugName: parts[0] || line,
                usage: parts.slice(1).join(' - ') || 'Uống sau ăn',
              };
            })
        : [createEmptyRxRow(5)];

    setExamForm((prev) => ({
      ...prev,
      prescriptionItems: mappedItems,
      prescriptionSource: oldRecord?.prescriptionSource || prev.prescriptionSource,
      confirmAllergyOverride: false,
      ...(includeDiagnosisAndNote
        ? {
            diagnosis: oldRecord?.diagnosis || prev.diagnosis,
            icdCode: oldRecord?.icdCode || prev.icdCode,
            secondaryDiagnosis: oldRecord?.secondaryDiagnosis || prev.secondaryDiagnosis,
            treatment: oldRecord?.treatment || prev.treatment,
            note: oldRecord?.note || prev.note,
          }
        : {}),
    }));
    setIsDirty(true);
    showToast?.('Đã nạp toa cũ vào bảng kê đơn. Vui lòng kiểm tra lại liều lượng và cảnh báo dị ứng.');
  };

  // Appointment workflow actions
  const handleConfirmAppointment = async (appointmentId) => {
    if (!doctorId || !appointmentId) return;
    setBusyAppointmentId(appointmentId);
    try {
      await doctorApi.confirmAppointment(Number(doctorId), appointmentId);
      await loadAllDoctorData(doctorId);
      showToast?.('Đã tiếp nhận bệnh nhân (xác nhận lịch khám).');
    } catch (err) {
      showToast?.(err.message || 'Không thể tiếp nhận bệnh nhân.', 'error');
    } finally {
      setBusyAppointmentId(null);
    }
  };

  const handleStartExam = async (appointmentId) => {
    if (!doctorId || !appointmentId) return;
    setBusyAppointmentId(appointmentId);
    try {
      await doctorApi.startExam(Number(doctorId), appointmentId);
      await loadAllDoctorData(doctorId);
      showToast?.('Đã ghi nhận giờ bắt đầu khám.');
    } catch (err) {
      showToast?.(err.message || 'Không thể chuyển trạng thái bắt đầu khám.', 'error');
    } finally {
      setBusyAppointmentId(null);
    }
  };

  const handleRejectAppointment = async (appointmentId) => {
    if (!doctorId || !appointmentId) return;
    setBusyAppointmentId(appointmentId);
    try {
      await doctorApi.rejectAppointment(Number(doctorId), appointmentId);
      if (selectedAppId === appointmentId) {
        setSelectedAppId(null);
        setIsDirty(false);
      }
      await loadAllDoctorData(doctorId);
      showToast?.('Đã từ chối / chuyển lịch khám và giải phóng slot.');
    } catch (err) {
      showToast?.(err.message || 'Không thể từ chối lịch khám.', 'error');
    } finally {
      setBusyAppointmentId(null);
    }
  };

  const handleMarkNoShow = async (appointmentId) => {
    if (!doctorId || !appointmentId) return;
    setBusyAppointmentId(appointmentId);
    try {
      await doctorApi.markNoShow(Number(doctorId), appointmentId);
      await loadAllDoctorData(doctorId);
      showToast?.('Đã chuyển bệnh nhân vắng mặt sang hàng đợi CSKH gọi lại.');
    } catch (err) {
      showToast?.(err.message || 'Không thể chuyển trạng thái vắng mặt.', 'error');
    } finally {
      setBusyAppointmentId(null);
    }
  };

  const buildExamPayload = (targetStatus) => {
    const patientId = selectedApp.patient_id || selectedApp.user?.user_id || null;
    const patientUsername =
      selectedApp.patientName || selectedApp.user?.username || 'Bệnh nhân';

    const cleanItems = (examForm.prescriptionItems || [])
      .filter((r) => r.drugName && r.drugName.trim())
      .map((r) => ({
        drugName: r.drugName.trim(),
        unit: r.unit || 'Viên',
        days: r.days ? Number(r.days) : null,
        morning: r.morning !== '' ? Number(r.morning) : 0,
        noon: r.noon !== '' ? Number(r.noon) : 0,
        afternoon: r.afternoon !== '' ? Number(r.afternoon) : 0,
        evening: r.evening !== '' ? Number(r.evening) : 0,
        totalQty: r.totalQty !== '' ? Number(r.totalQty) : null,
        usage: (r.usage || '').trim(),
      }));

    const summaryPrescription = buildPrescriptionTextSummary(
      examForm.prescriptionItems,
      examForm.legacyPrescriptionText
    );

    const clsCombined = [
      ...(examForm.clsSelected || []),
      examForm.clsNote?.trim() || null,
    ]
      .filter(Boolean)
      .join('\n');

    return {
      appointmentId: selectedApp.appoinments_id,
      appoinmentId: selectedApp.appoinments_id,
      patient_id: patientId ? Number(patientId) : null,
      username: patientUsername,
      doctorId: doctorId ? Number(doctorId) : null,
      doctorUsername: doctorInfo?.username || currentUser,
      recordStatus: targetStatus,
      reason: examForm.reason.trim(),
      diagnosis: examForm.diagnosis.trim(),
      icdCode: examForm.icdCode.trim() || null,
      secondaryDiagnosis: examForm.secondaryDiagnosis.trim() || null,
      clinicalNotes: examForm.clinicalNotes.trim() || null,
      paraclinicalOrders: clsCombined || null,
      vitalBpSystolic: examForm.vitalBpSystolic !== '' ? Number(examForm.vitalBpSystolic) : null,
      vitalBpDiastolic: examForm.vitalBpDiastolic !== '' ? Number(examForm.vitalBpDiastolic) : null,
      vitalHeartRate: examForm.vitalHeartRate !== '' ? Number(examForm.vitalHeartRate) : null,
      vitalTemperature: examForm.vitalTemperature !== '' ? Number(examForm.vitalTemperature) : null,
      vitalBloodSugar: examForm.vitalBloodSugar !== '' ? Number(examForm.vitalBloodSugar) : null,
      vitalBloodSugarUnit: examForm.vitalBloodSugarUnit || 'mg/dL',
      patientWeightKg: examForm.patientWeightKg !== '' ? Number(examForm.patientWeightKg) : null,
      vitalHeightCm: examForm.vitalHeightCm !== '' ? Number(examForm.vitalHeightCm) : null,
      prescriptionSource: examForm.prescriptionSource || 'Toa mua tại quầy',
      prescriptionItemsJson: cleanItems.length > 0 ? JSON.stringify(cleanItems) : null,
      prescription: summaryPrescription,
      treatment: examForm.treatment.trim(),
      note: examForm.note.trim(),
      disposition: examForm.disposition || 'Cấp toa cho về',
      followUpDate: examForm.followUpDate || null,
      followUpTime: examForm.followUpTime || null,
      followUpNote: examForm.followUpNote.trim() || null,
      examFee: examForm.examFee !== '' ? Number(examForm.examFee) : null,
      medicineFee: examForm.medicineFee !== '' ? Number(examForm.medicineFee) : null,
      confirmAllergyOverride: examForm.confirmAllergyOverride,
      syncVitalsToHistory: targetStatus === 'FINAL',
    };
  };

  const handleSaveRecord = async (mode) => {
    if (!selectedApp) return;
    const isFinal = mode === 'FINAL';

    if (isFinal) {
      if (!examForm.diagnosis.trim()) {
        showToast?.('Vui lòng nhập chẩn đoán chính trước khi hoàn tất khám.', 'error');
        return;
      }
      const hasDrug =
        (examForm.prescriptionItems || []).some((r) => r.drugName && r.drugName.trim()) ||
        Boolean(examForm.legacyPrescriptionText?.trim()) ||
        Boolean(examForm.treatment?.trim());
      if (!hasDrug) {
        showToast?.('Vui lòng kê ít nhất 1 thuốc hoặc nhập phương pháp điều trị.', 'error');
        return;
      }
    }

    if (liveAllergyConflicts.length > 0 && !examForm.confirmAllergyOverride) {
      showToast?.(
        `Đơn thuốc khớp tiền sử dị ứng (${liveAllergyConflicts.join(', ')}). Vui lòng tích xác nhận trước khi lưu.`,
        'error'
      );
      return;
    }

    setSavingExam(true);
    try {
      const payload = buildExamPayload(isFinal ? 'FINAL' : 'DRAFT');
      let savedRecord;
      if (examForm.medical_recordId) {
        const res = await medicalRecordsApi.update({
          ...payload,
          medical_recordId: examForm.medical_recordId,
        });
        savedRecord = res.data;
      } else {
        const res = await medicalRecordsApi.create(payload);
        savedRecord = res.data;
      }

      if (isFinal && selectedApp.status !== 'COMPLETED') {
        await doctorApi.completeAppointment(Number(doctorId), selectedApp.appoinments_id);
      } else if (!isFinal && selectedApp.status !== 'IN_PROGRESS' && selectedApp.status !== 'COMPLETED') {
        await doctorApi.startExam(Number(doctorId), selectedApp.appoinments_id);
      }

      await loadAllDoctorData(doctorId);
      setExamForm(createEmptyExamState(selectedApp, savedRecord, doctorInfo));
      setIsDirty(false);
      showToast?.(
        isFinal
          ? 'Đã hoàn tất khám, lưu phiếu + sinh hiệu + lịch tái khám và mở lại slot.'
          : 'Đã lưu nháp phiếu khám.'
      );
    } catch (err) {
      showToast?.(err.message || 'Không thể lưu phiếu khám.', 'error');
    } finally {
      setSavingExam(false);
    }
  };

  const handleOpenPrintPreview = () => {
    if (!selectedApp) return;
    const existing = findExistingRecord(selectedApp);
    const livePayload = buildExamPayload(examForm.recordStatus || 'FINAL');
    const previewRecord = {
      ...(existing || {}),
      ...livePayload,
      medical_id: examForm.medical_recordId || existing?.medical_id || null,
      patientAge: selectedApp.patientAge,
      patientAgeMonths: selectedApp.patientAgeMonths,
      patientAllergies: selectedApp.patientAllergies,
      examDate: existing?.examDate || selectedApp.date,
      departmentName: selectedApp.doctor?.specialty || doctorInfo?.specialty || '',
      allergyWarningNote:
        liveAllergyConflicts.length > 0 && examForm.confirmAllergyOverride
          ? `Bác sĩ đã xác nhận kê đơn dù có cảnh báo khớp dị ứng (${liveAllergyConflicts.join(', ')}). ${ALLERGY_DISCLAIMER}`
          : existing?.allergyWarningNote || null,
    };
    setPrintContext({ record: previewRecord, appointment: selectedApp });
  };

  // Side Drawer: Child Profile + Vaccination
  const handleOpenChildDrawer = async () => {
    if (!selectedApp?.childProfileId) {
      showToast?.('Lịch hẹn này không gắn hồ sơ bé đã lưu.', 'error');
      return;
    }
    setChildDrawer({
      loading: true,
      childId: selectedApp.childProfileId,
      profile: null,
      vaccinations: [],
    });
    try {
      const [childRes, vacRes] = await Promise.all([
        childApi.get(selectedApp.childProfileId),
        childApi.listVaccinations(selectedApp.childProfileId),
      ]);
      setChildDrawer({
        loading: false,
        childId: selectedApp.childProfileId,
        profile: childRes.data || null,
        vaccinations: Array.isArray(vacRes.data) ? vacRes.data : [],
      });
    } catch (err) {
      setChildDrawer(null);
      showToast?.(err.message || 'Không thể tải hồ sơ bé và lịch tiêm.', 'error');
    }
  };

  const handleAddDrawerVaccination = async (e) => {
    e.preventDefault();
    if (!childDrawer?.childId || !newVacForm.vaccineName.trim()) {
      showToast?.('Vui lòng nhập tên vắc-xin.', 'error');
      return;
    }
    setSavingVac(true);
    try {
      await childApi.createVaccination(childDrawer.childId, {
        vaccineName: newVacForm.vaccineName.trim(),
        doseNumber: newVacForm.doseNumber.trim(),
        scheduledDate: newVacForm.scheduledDate || null,
        administeredDate: newVacForm.administeredDate || null,
        status: newVacForm.status,
        notes: newVacForm.notes.trim(),
      });
      setNewVacForm({
        vaccineName: '',
        doseNumber: '',
        scheduledDate: '',
        administeredDate: '',
        status: 'PLANNED',
        notes: '',
      });
      const vacRes = await childApi.listVaccinations(childDrawer.childId);
      setChildDrawer((prev) =>
        prev ? { ...prev, vaccinations: Array.isArray(vacRes.data) ? vacRes.data : [] } : prev
      );
      showToast?.('Đã thêm mũi tiêm vào hồ sơ bé.');
    } catch (err) {
      showToast?.(err.message || 'Không thể thêm mũi tiêm.', 'error');
    } finally {
      setSavingVac(false);
    }
  };

  const handleToggleDrawerVaccination = async (item) => {
    if (!childDrawer?.childId) return;
    const nextStatus = item.status === 'DONE' ? 'PLANNED' : 'DONE';
    try {
      await childApi.updateVaccination(childDrawer.childId, item.id, {
        status: nextStatus,
        administeredDate:
          nextStatus === 'DONE' ? item.administeredDate || getTodayVN() : null,
      });
      const vacRes = await childApi.listVaccinations(childDrawer.childId);
      setChildDrawer((prev) =>
        prev ? { ...prev, vaccinations: Array.isArray(vacRes.data) ? vacRes.data : [] } : prev
      );
    } catch (err) {
      showToast?.(err.message || 'Không thể cập nhật mũi tiêm.', 'error');
    }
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

  // Slot Management handlers (07:30 - 20:00 batch sync)
  const daySlots = useMemo(() => {
    return slots
      .filter((s) => (s.workDate || s.date) === selectedDate)
      .sort((a, b) => String(a.startTime || '').localeCompare(String(b.startTime || '')));
  }, [slots, selectedDate]);

  useEffect(() => {
    if (!selectedDate) return;
    setApplyDates([selectedDate]);
  }, [selectedDate]);

  useEffect(() => {
    const keys = new Set();
    daySlots.forEach((s) => {
      if (s.active === false) return;
      const start = formatTimeShort(s.startTime);
      const end = formatTimeShort(s.endTime);
      if (start !== '--:--' && end !== '--:--') {
        keys.add(`${start}-${end}`);
      }
    });
    setCheckedSlotKeys(keys);
  }, [daySlots]);

  const slotGridsBySession = useMemo(() => ({
    MORNING: buildSessionSlotsGrid(
      SHIFT_PRESET_CONFIG.MORNING.gridStart,
      SHIFT_PRESET_CONFIG.MORNING.gridEnd,
      shiftBounds.MORNING.start,
      slotDuration
    ),
    AFTERNOON: buildSessionSlotsGrid(
      SHIFT_PRESET_CONFIG.AFTERNOON.gridStart,
      SHIFT_PRESET_CONFIG.AFTERNOON.gridEnd,
      shiftBounds.AFTERNOON.start,
      slotDuration
    ),
    EVENING: buildSessionSlotsGrid(
      SHIFT_PRESET_CONFIG.EVENING.gridStart,
      SHIFT_PRESET_CONFIG.EVENING.gridEnd,
      shiftBounds.EVENING.start,
      slotDuration
    ),
  }), [shiftBounds, slotDuration]);

  const existingDaySlotByKey = useMemo(() => {
    const map = new Map();
    daySlots.forEach((s) => {
      const start = formatTimeShort(s.startTime);
      const end = formatTimeShort(s.endTime);
      if (start !== '--:--' && end !== '--:--') {
        map.set(`${start}-${end}`, s);
      }
    });
    return map;
  }, [daySlots]);

  const customBookedSlots = useMemo(() => {
    const gridKeys = new Set([
      ...slotGridsBySession.MORNING.map((s) => s.key),
      ...slotGridsBySession.AFTERNOON.map((s) => s.key),
      ...slotGridsBySession.EVENING.map((s) => s.key),
    ]);
    return daySlots.filter((s) => {
      const key = `${formatTimeShort(s.startTime)}-${formatTimeShort(s.endTime)}`;
      return s.book === true && !gridKeys.has(key);
    });
  }, [daySlots, slotGridsBySession]);

  const applySessionPresetToKeys = (sessionKey, enable, customBounds = null) => {
    const bounds = customBounds || shiftBounds[sessionKey];
    const gridList = buildSessionSlotsGrid(
      SHIFT_PRESET_CONFIG[sessionKey].gridStart,
      SHIFT_PRESET_CONFIG[sessionKey].gridEnd,
      bounds.start,
      slotDuration
    );
    setCheckedSlotKeys((prev) => {
      const next = new Set(prev);
      gridList.forEach((item) => {
        const existing = existingDaySlotByKey.get(item.key);
        if (existing?.book === true) {
          next.add(item.key);
          return;
        }
        const inRange = item.startTime >= bounds.start && item.endTime <= bounds.end;
        if (inRange) {
          if (enable) {
            next.add(item.key);
          } else {
            next.delete(item.key);
          }
        } else if (enable) {
          next.delete(item.key);
        }
      });
      return next;
    });
  };

  const handleToggleShiftPreset = (sessionKey) => {
    const nextEnabled = !shiftEnabled[sessionKey];
    setShiftEnabled((prev) => ({ ...prev, [sessionKey]: nextEnabled }));
    applySessionPresetToKeys(sessionKey, nextEnabled);
  };

  const handleUpdateShiftBound = (sessionKey, field, val) => {
    const updatedBounds = { ...shiftBounds[sessionKey], [field]: val };
    setShiftBounds((prev) => ({ ...prev, [sessionKey]: updatedBounds }));
    setShiftEnabled((prev) => ({ ...prev, [sessionKey]: true }));
    setTimeout(() => {
      applySessionPresetToKeys(sessionKey, true, updatedBounds);
    }, 0);
  };

  const handleChangeDuration = (nextDuration) => {
    setSlotDuration(nextDuration);
    const nextKeys = new Set();
    daySlots.forEach((s) => {
      if (s.book === true) {
        nextKeys.add(`${formatTimeShort(s.startTime)}-${formatTimeShort(s.endTime)}`);
      }
    });
    Object.keys(SHIFT_PRESET_CONFIG).forEach((sKey) => {
      if (!shiftEnabled[sKey]) return;
      const bounds = shiftBounds[sKey];
      const gridList = buildSessionSlotsGrid(
        SHIFT_PRESET_CONFIG[sKey].gridStart,
        SHIFT_PRESET_CONFIG[sKey].gridEnd,
        bounds.start,
        nextDuration
      );
      gridList.forEach((item) => {
        if (item.startTime >= bounds.start && item.endTime <= bounds.end) {
          nextKeys.add(item.key);
        }
      });
    });
    setCheckedSlotKeys(nextKeys);
  };

  const handleToggleSlotKey = (key) => {
    const existing = existingDaySlotByKey.get(key);
    if (existing?.book === true) {
      showToast?.('Khung giờ này đã có bệnh nhân đặt lịch, hệ thống tự động giữ nguyên.', 'error');
      return;
    }
    setCheckedSlotKeys((prev) => {
      const next = new Set(prev);
      if (next.has(key)) {
        next.delete(key);
      } else {
        next.add(key);
      }
      return next;
    });
  };

  const handleToggleApplyDate = (isoDate) => {
    setApplyDates((prev) => {
      if (prev.includes(isoDate)) {
        if (prev.length === 1) return prev;
        return prev.filter((d) => d !== isoDate);
      }
      return [...prev, isoDate].sort();
    });
  };

  const handleBatchSaveSlots = async () => {
    if (!doctorId) return;
    if (applyDates.length === 0) {
      showToast?.('Vui lòng chọn ít nhất 1 ngày để lưu lịch khám.', 'error');
      return;
    }
    const allGridSlots = [
      ...slotGridsBySession.MORNING,
      ...slotGridsBySession.AFTERNOON,
      ...slotGridsBySession.EVENING,
    ];
    const gridByKey = new Map(allGridSlots.map((s) => [s.key, s]));
    const selectedRanges = [];
    checkedSlotKeys.forEach((key) => {
      const item = gridByKey.get(key);
      if (item) {
        selectedRanges.push({
          startTime: `${item.startTime}:00`,
          endTime: `${item.endTime}:00`,
        });
      }
    });

    setSavingSlot(true);
    try {
      const res = await slotApi.batchSync({
        doctorId: Number(doctorId),
        dates: applyDates,
        durationMinutes: slotDuration,
        slots: selectedRanges,
      });
      await loadAllDoctorData(doctorId);
      const data = res?.data || {};
      showToast?.(
        `Đã lưu lịch khám cho ${applyDates.length} ngày (+${data.createdCount || 0} khung mới, giữ nguyên ${data.preservedBookedCount || 0} ca đã đặt).`
      );
    } catch (err) {
      showToast?.(err.message || 'Không thể lưu lịch khám.', 'error');
    } finally {
      setSavingSlot(false);
    }
  };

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

  const renderQueueStatusBadge = (status) => {
    if (status === 'COMPLETED') return <span className="badge badge-completed">Hoàn tất</span>;
    if (status === 'IN_PROGRESS') return <span className="badge his-badge-progress">Đang khám</span>;
    if (status === 'CONFIRMED') return <span className="badge badge-confirmed">Đã tiếp nhận</span>;
    if (status === 'NO_SHOW_PENDING_CALL') return <span className="badge badge-empty">Chờ CSKH gọi lại</span>;
    if (status === 'NO_SHOW_CANCELLED') return <span className="badge badge-cancelled">Hủy vắng mặt</span>;
    return <span className="badge badge-empty">Đặt lịch</span>;
  };

  const selectedPatientDisplay =
    selectedApp?.patientName ||
    selectedApp?.user?.full_name ||
    selectedApp?.user?.username ||
    'Bệnh nhân';
  const selectedDepartment =
    selectedApp?.doctor?.specialty || doctorInfo?.specialty || 'Nội tổng quát';
  const isPediatricPatient =
    selectedDepartment.toLowerCase().includes('nhi') || Boolean(selectedApp?.childProfileId);
  const selectedHasRealAllergies = hasRealAllergies(selectedApp?.patientAllergies);

  return (
    <div className="page-stack" style={{ gap: '14px' }}>
      {/* Header chuyển nhanh giữa Bàn khám & Quản lý Slot */}
      <div className="page-header">
        <div>
          <h1 className="page-title">Bàn khám ngoại trú HIS • Phòng khám Đa khoa An Tâm</h1>
          <p className="page-subtitle">
            BS. {doctorInfo?.username || currentUser} • Khoa {doctorInfo?.specialty || 'Chuyên khoa'}
            {doctorInfo?.room_number ? ` • Phòng ${doctorInfo.room_number}` : ''}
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

          <div className="segmented-tabs desktop-only-control">
            <button
              type="button"
              className={`segmented-tab ${workspaceTab === 'workbench' ? 'active' : ''}`}
              onClick={() => {
                setWorkspaceTab('workbench');
                if (mobileTab === 'slots') onMobileTabChange?.('queue');
              }}
            >
              <Stethoscope size={15} />
              <span>Bàn khám ngoại trú</span>
            </button>
            <button
              type="button"
              className={`segmented-tab ${workspaceTab === 'slots' ? 'active' : ''}`}
              onClick={() => {
                setWorkspaceTab('slots');
                onMobileTabChange?.('slots');
              }}
            >
              <Clock size={15} />
              <span>Khung giờ (Slot)</span>
            </button>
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
      </div>

      {/* ==================== TAB 1: BÀN KHÁM NGOẠI TRÚ 1 MÀN HÌNH (SPLIT-VIEW) ==================== */}
      {workspaceTab === 'workbench' && (
        <>
          <div className="his-mobile-subtabs" role="tablist" aria-label="Các bước bàn khám trên di động">
            <button
              type="button"
              role="tab"
              aria-selected={mobileTab === 'queue'}
              className={`his-mobile-subtab ${mobileTab === 'queue' ? 'active' : ''}`}
              onClick={() => onMobileTabChange?.('queue')}
            >
              1. Hàng đợi ({queueAppointments.length})
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={mobileTab === 'exam'}
              className={`his-mobile-subtab ${mobileTab === 'exam' ? 'active' : ''}`}
              onClick={() => onMobileTabChange?.('exam')}
            >
              2. Khám &amp; Sinh hiệu
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={mobileTab === 'rx'}
              className={`his-mobile-subtab ${mobileTab === 'rx' ? 'active' : ''}`}
              onClick={() => onMobileTabChange?.('rx')}
            >
              3. Đơn thuốc &amp; Xong
            </button>
          </div>

        <div
          className={`his-workbench ${density === 'compact' ? 'his-density-compact' : ''}`}
          data-mobile-tab={mobileTab}
        >
          {/* CỘT TRÁI (~29%): HÀNG ĐỢI BỆNH NHÂN TRONG NGÀY */}
          <aside className="his-queue-panel">
            <div className="his-queue-filters">
              <div className="his-queue-filter-row">
                <div style={{ display: 'flex', alignItems: 'center', gap: '6px', flex: 1 }}>
                  <Calendar size={14} color="#244d54" />
                  <input
                    type="date"
                    className="form-control his-compact-input"
                    value={selectedDate}
                    onChange={(e) => setSelectedDate(e.target.value)}
                    aria-label="Chọn ngày khám"
                  />
                </div>
                <select
                  className="form-control his-compact-input"
                  style={{ width: 'auto', minWidth: '115px' }}
                  value={queueDeptFilter}
                  onChange={(e) => setQueueDeptFilter(e.target.value)}
                  aria-label="Lọc theo khoa"
                >
                  <option value="ALL">Tất cả khoa</option>
                  <option value="Nội tổng quát">Nội tổng quát</option>
                  <option value="Nhi">Nhi</option>
                </select>
              </div>

              <div className="his-search-box">
                <Search size={14} color="#64748B" />
                <input
                  type="text"
                  value={queueSearch}
                  onChange={(e) => setQueueSearch(e.target.value)}
                  placeholder="Tìm họ tên, SĐT, mã BN..."
                />
              </div>

              <div className="his-status-pills">
                {[
                  { id: 'ALL', label: 'Tất cả' },
                  { id: 'WAITING', label: 'Chờ khám' },
                  { id: 'IN_PROGRESS', label: 'Đang khám' },
                  { id: 'COMPLETED', label: 'Đã khám' },
                ].map((tab) => (
                  <button
                    key={tab.id}
                    type="button"
                    className={`his-pill-btn ${queueStatusFilter === tab.id ? 'active' : ''}`}
                    onClick={() => setQueueStatusFilter(tab.id)}
                  >
                    {tab.label}
                  </button>
                ))}
              </div>
            </div>

            <div className="his-queue-count">
              Hàng đợi {selectedDate ? formatDateVN(selectedDate) : 'tất cả ngày'} ({queueAppointments.length} BN)
            </div>

            <div className="his-queue-list">
              {loading && queueAppointments.length === 0 ? (
                <div className="empty-box">Đang tải hàng đợi...</div>
              ) : queueAppointments.length === 0 ? (
                <div className="empty-box">
                  Không có bệnh nhân phù hợp bộ lọc.
                  {selectedDate && (
                    <div style={{ marginTop: '8px' }}>
                      <button
                        type="button"
                        className="btn btn-secondary btn-sm"
                        onClick={() => setSelectedDate('')}
                      >
                        Xem tất cả các ngày
                      </button>
                    </div>
                  )}
                </div>
              ) : (
                queueAppointments.map((app, index) => {
                  const isActive = app.appoinments_id === selectedAppId;
                  const pName =
                    app.patientName || app.user?.full_name || app.user?.username || 'Bệnh nhân';
                  const appDept = app.doctor?.specialty || doctorInfo?.specialty || 'Khám bệnh';
                  const hasAllergy = hasRealAllergies(app.patientAllergies);

                  return (
                    <button
                      key={app.appoinments_id}
                      type="button"
                      className={`his-queue-item ${isActive ? 'active' : ''}`}
                      onClick={() => selectQueuePatient(app)}
                    >
                      <div className="his-queue-item-top">
                        <span className="his-queue-stt">#{index + 1}</span>
                        <span className="his-queue-name">{pName}</span>
                        {renderQueueStatusBadge(app.status)}
                      </div>

                      <div className="his-queue-meta">
                        <span>{formatPatientAge(app)}</span>
                        <span>•</span>
                        <span>{appDept}</span>
                        <span>•</span>
                        <strong>{formatTimeShort(app.startTime)}</strong>
                      </div>

                      {hasAllergy && (
                        <div className="his-queue-badges">
                          <span className="allergy-badge">
                            Dị ứng: {app.patientAllergies}
                          </span>
                        </div>
                      )}
                    </button>
                  );
                })
              )}
            </div>
          </aside>

          {/* CỘT PHẢI (~71%): KHÔNG GIAN KHÁM BỆNH -> CHẨN ĐOÁN -> KÊ LIỆU TRÌNH */}
          <section className="his-exam-panel">
            {!selectedApp ? (
              <div className="card empty-box" style={{ padding: '48px 20px' }}>
                Chọn một bệnh nhân ở cột hàng đợi bên trái để bắt đầu tiếp nhận, khám bệnh và kê đơn.
              </div>
            ) : (
              <div className="his-exam-stack">
                {/* KHỐI A: THANH HÀNH CHÍNH, CẢNH BÁO AN TOÀN & 3 MỐC THỜI GIAN (CỐ ĐỊNH TRÊN ĐẦU) */}
                <div className="card his-sticky-header his-mobile-step-exam">
                  <div className="his-admin-top">
                    <div>
                      <div className="his-patient-headline">
                        <h2 className="his-patient-name">{selectedPatientDisplay}</h2>
                        <span className="badge badge-confirmed">{selectedDepartment}</span>
                        {renderQueueStatusBadge(selectedApp.status)}
                      </div>
                      <div className="td-muted" style={{ marginTop: '4px' }}>
                        Mã LH: <strong>#{selectedApp.appoinments_id}</strong>
                        {selectedApp.patient_id || selectedApp.user?.user_id
                          ? ` • Mã BN: #${selectedApp.patient_id || selectedApp.user?.user_id}`
                          : ''}
                        {selectedApp.phone ? ` • SĐT: ${selectedApp.phone}` : ''}
                        {' • '}Tuổi: <strong>{formatPatientAge(selectedApp)}</strong>
                      </div>
                    </div>

                    <div className="his-quick-tools">
                      <button
                        type="button"
                        className="btn btn-outline-primary btn-sm"
                        onClick={() => setShowHistoryModal(true)}
                      >
                        <History size={14} />
                        <span>Lịch sử khám &amp; Dùng toa cũ ({historyCount})</span>
                      </button>

                      {selectedApp.childProfileId != null && (
                        <button
                          type="button"
                          className={`btn btn-sm ${isPediatricPatient ? 'btn-primary' : 'btn-outline-primary'}`}
                          onClick={handleOpenChildDrawer}
                        >
                          <Baby size={14} />
                          <span>Hồ sơ bé &amp; Tiêm chủng</span>
                        </button>
                      )}

                      {(selectedApp.user?.user_id || selectedApp.patient_id) && (
                        <button
                          type="button"
                          className="btn btn-secondary btn-sm"
                          onClick={() =>
                            handleOpenPatientMetrics(
                              selectedApp.user?.user_id || selectedApp.patient_id,
                              selectedPatientDisplay
                            )
                          }
                        >
                          <Activity size={14} />
                          <span>Chỉ số HA/ĐH</span>
                        </button>
                      )}
                    </div>
                  </div>

                  {/* 3 mốc thời gian & thao tác trạng thái */}
                  <div className="his-timestamps-bar">
                    <div className="his-time-chips">
                      <span className="his-time-chip">
                        <Clock size={12} />
                        <span>Giờ đặt lịch: <strong>{formatTimeShort(selectedApp.startTime)} ({formatDateVN(selectedApp.date)})</strong></span>
                      </span>
                      <span className="his-time-chip">
                        <Check size={12} />
                        <span>Giờ tiếp nhận: <strong>{formatDateTimeShort(selectedApp.checkedInAt)}</strong></span>
                      </span>
                      <span className="his-time-chip">
                        <Stethoscope size={12} />
                        <span>Giờ bắt đầu khám: <strong>{formatDateTimeShort(selectedApp.examStartedAt)}</strong></span>
                      </span>
                    </div>

                    <div className="his-status-actions">
                      {isPendingStatus(selectedApp.status) && (
                        <>
                          <button
                            type="button"
                            className="btn btn-secondary btn-sm"
                            disabled={busyAppointmentId === selectedApp.appoinments_id}
                            onClick={() => handleConfirmAppointment(selectedApp.appoinments_id)}
                          >
                            Tiếp nhận
                          </button>
                          <button
                            type="button"
                            className="btn btn-danger-outline btn-sm"
                            disabled={busyAppointmentId === selectedApp.appoinments_id}
                            onClick={() => handleRejectAppointment(selectedApp.appoinments_id)}
                          >
                            Từ chối
                          </button>
                        </>
                      )}
                      {selectedApp.status !== 'COMPLETED' &&
                        selectedApp.status !== 'NO_SHOW_PENDING_CALL' &&
                        selectedApp.status !== 'NO_SHOW_CANCELLED' && (
                          <button
                            type="button"
                            className="btn btn-secondary btn-sm"
                            disabled={busyAppointmentId === selectedApp.appoinments_id}
                            onClick={() => handleMarkNoShow(selectedApp.appoinments_id)}
                            title="Chuyển bệnh nhân sang hàng đợi CSKH gọi lại"
                          >
                            Vắng mặt — Chuyển CSKH
                          </button>
                        )}
                      {selectedApp.status !== 'COMPLETED' &&
                        selectedApp.status !== 'IN_PROGRESS' &&
                        selectedApp.status !== 'NO_SHOW_PENDING_CALL' &&
                        selectedApp.status !== 'NO_SHOW_CANCELLED' && (
                        <button
                          type="button"
                          className="btn btn-primary btn-sm"
                          disabled={busyAppointmentId === selectedApp.appoinments_id}
                          onClick={() => handleStartExam(selectedApp.appoinments_id)}
                        >
                          Bắt đầu khám
                        </button>
                      )}
                    </div>
                  </div>

                  {/* Tóm tắt thông tin bệnh nhân tự điền sẵn từ lịch đặt */}
                  <div className="his-patient-intake-strip">
                    <span><strong>Họ tên:</strong> {selectedPatientDisplay}</span>
                    <span><strong>SĐT:</strong> {selectedApp.phone || 'Chưa cập nhật'}</span>
                    <span>
                      <strong>Vùng đau / Triệu chứng:</strong>{' '}
                      {selectedApp.reason || 'Chưa ghi nhận khi đặt lịch'}
                    </span>
                  </div>

                  {/* Banner Cảnh báo dị ứng */}
                  {selectedHasRealAllergies && (
                    <div className="his-safety-banners">
                      <div className="inline-alert inline-alert-danger" style={{ padding: '8px 12px' }}>
                        <AlertTriangle size={16} style={{ flexShrink: 0, marginTop: '2px' }} />
                        <div>
                          <strong>CẢNH BÁO DỊ ỨNG:</strong> {selectedApp.patientAllergies}
                        </div>
                      </div>
                    </div>
                  )}
                </div>

                {/* KHỐI B: CHỈ SỐ SINH HIỆU (VITALS) */}
                <div className="card his-block his-mobile-step-exam">
                  <div className="his-block-title">Chỉ số sinh hiệu (Vitals)</div>
                  <div className="his-vitals-row">
                    <div className="his-vital-field">
                      <label className="form-label" htmlFor="vitalSys">Huyết áp (mmHg)</label>
                      <div className="his-bp-pair">
                        <input
                          id="vitalSys"
                          type="number"
                          min="50"
                          max="300"
                          className={`form-control his-compact-input ${vitalsAlerts.bp ? 'is-abnormal' : ''}`}
                          placeholder="T.thu"
                          value={examForm.vitalBpSystolic}
                          onChange={(e) => updateExamField({ vitalBpSystolic: e.target.value })}
                        />
                        <span>/</span>
                        <input
                          type="number"
                          min="30"
                          max="200"
                          className={`form-control his-compact-input ${vitalsAlerts.bp ? 'is-abnormal' : ''}`}
                          placeholder="T.trương"
                          value={examForm.vitalBpDiastolic}
                          onChange={(e) => updateExamField({ vitalBpDiastolic: e.target.value })}
                          aria-label="Huyết áp tâm trương"
                        />
                      </div>
                    </div>

                    <div className="his-vital-field">
                      <label className="form-label" htmlFor="vitalHr">Mạch (l/p)</label>
                      <input
                        id="vitalHr"
                        type="number"
                        min="20"
                        max="250"
                        className={`form-control his-compact-input ${vitalsAlerts.hr ? 'is-abnormal' : ''}`}
                        placeholder="75"
                        value={examForm.vitalHeartRate}
                        onChange={(e) => updateExamField({ vitalHeartRate: e.target.value })}
                      />
                    </div>

                    <div className="his-vital-field">
                      <label className="form-label" htmlFor="vitalTemp">Nhiệt độ (°C)</label>
                      <input
                        id="vitalTemp"
                        type="number"
                        step="0.1"
                        min="34"
                        max="43"
                        className={`form-control his-compact-input ${vitalsAlerts.temp ? 'is-abnormal' : ''}`}
                        placeholder="36.8"
                        value={examForm.vitalTemperature}
                        onChange={(e) => updateExamField({ vitalTemperature: e.target.value })}
                      />
                    </div>

                    <div className="his-vital-field">
                      <label className="form-label" htmlFor="vitalSugar">Đường huyết</label>
                      <div className="his-bp-pair">
                        <input
                          id="vitalSugar"
                          type="number"
                          step="0.1"
                          min="1"
                          max="1000"
                          className={`form-control his-compact-input ${vitalsAlerts.sugar ? 'is-abnormal' : ''}`}
                          placeholder="95"
                          value={examForm.vitalBloodSugar}
                          onChange={(e) => updateExamField({ vitalBloodSugar: e.target.value })}
                        />
                        <select
                          className="form-control his-compact-input"
                          style={{ width: '82px' }}
                          value={examForm.vitalBloodSugarUnit}
                          onChange={(e) => updateExamField({ vitalBloodSugarUnit: e.target.value })}
                          aria-label="Đơn vị đường huyết"
                        >
                          <option value="mg/dL">mg/dL</option>
                          <option value="mmol/L">mmol/L</option>
                        </select>
                      </div>
                    </div>

                    <div className="his-vital-field">
                      <label className="form-label" htmlFor="vitalWeight">Cân nặng (kg)</label>
                      <input
                        id="vitalWeight"
                        type="number"
                        step="0.1"
                        min="0.5"
                        max="250"
                        className="form-control his-compact-input"
                        placeholder="kg"
                        value={examForm.patientWeightKg}
                        onChange={(e) => updateExamField({ patientWeightKg: e.target.value })}
                      />
                    </div>

                    <div className="his-vital-field">
                      <label className="form-label" htmlFor="vitalHeight">Chiều cao (cm)</label>
                      <input
                        id="vitalHeight"
                        type="number"
                        step="0.5"
                        min="30"
                        max="230"
                        className="form-control his-compact-input"
                        placeholder="cm"
                        value={examForm.vitalHeightCm}
                        onChange={(e) => updateExamField({ vitalHeightCm: e.target.value })}
                      />
                    </div>
                  </div>
                </div>

                {/* KHỐI C: KHÁM LÂM SÀNG, CHẨN ĐOÁN & CHỈ ĐỊNH CLS */}
                <div className="card his-block his-mobile-step-exam">
                  <div className="his-block-title">Khám lâm sàng, Chẩn đoán &amp; Chỉ định cận lâm sàng</div>

                  <div className="form-stack" style={{ gap: '12px' }}>
                    <div className="form-field">
                      <label className="form-label" htmlFor="hisReasonInput">
                        Lý do khám / Triệu chứng lâm sàng
                      </label>
                      <input
                        id="hisReasonInput"
                        type="text"
                        className="form-control"
                        value={examForm.reason}
                        onChange={(e) => updateExamField({ reason: e.target.value })}
                        placeholder="Chọn nhanh triệu chứng bên dưới hoặc nhập mô tả..."
                      />
                      {catalogSymptomChips.length > 0 && (
                        <div className="his-quick-chips">
                          {catalogSymptomChips.slice(0, 14).map((sym) => (
                            <button
                              key={sym}
                              type="button"
                              className={`his-chip ${
                                stripAccentsAndLower(examForm.reason).includes(stripAccentsAndLower(sym))
                                  ? 'active'
                                  : ''
                              }`}
                              onClick={() => {
                                const current = examForm.reason.trim();
                                const next = current
                                  ? stripAccentsAndLower(current).includes(stripAccentsAndLower(sym))
                                    ? current
                                    : `${current}, ${sym}`
                                  : sym;
                                updateExamField({ reason: next });
                              }}
                            >
                              + {sym}
                            </button>
                          ))}
                        </div>
                      )}
                    </div>

                    <div className="his-diag-row">
                      <div className="form-field" style={{ flex: 2 }}>
                        <label className="form-label" htmlFor="hisDiagInput">Chẩn đoán chính *</label>
                        <input
                          id="hisDiagInput"
                          type="text"
                          list="hisDiseaseSuggestions"
                          className="form-control"
                          value={examForm.diagnosis}
                          onChange={(e) => updateExamField({ diagnosis: e.target.value })}
                          placeholder="Chọn từ danh mục bệnh hoặc gõ chẩn đoán chính..."
                        />
                        <datalist id="hisDiseaseSuggestions">
                          {catalogDiseaseSuggestions.map((d) => (
                            <option key={d.id} value={d.name}>
                              {d.department}
                            </option>
                          ))}
                        </datalist>
                      </div>

                      <div className="form-field" style={{ flex: 1, maxWidth: '170px' }}>
                        <label className="form-label" htmlFor="hisIcdInput">Mã ICD-10</label>
                        <input
                          id="hisIcdInput"
                          type="text"
                          className="form-control"
                          value={examForm.icdCode}
                          onChange={(e) => updateExamField({ icdCode: e.target.value })}
                          placeholder="VD: J00, I10..."
                        />
                      </div>
                    </div>

                    {catalogDiseaseSuggestions.length > 0 && (
                      <div className="his-quick-chips">
                        {catalogDiseaseSuggestions.map((d) => (
                          <button
                            key={d.id}
                            type="button"
                            className={`his-chip ${examForm.diagnosis === d.name ? 'active' : ''}`}
                            onClick={() => updateExamField({ diagnosis: d.name })}
                          >
                            {d.name} ({d.department})
                          </button>
                        ))}
                      </div>
                    )}

                    <div className="form-grid-2">
                      <div className="form-field">
                        <label className="form-label" htmlFor="hisSecDiagInput">Bệnh kèm theo / Bệnh phụ</label>
                        <input
                          id="hisSecDiagInput"
                          type="text"
                          className="form-control"
                          value={examForm.secondaryDiagnosis}
                          onChange={(e) => updateExamField({ secondaryDiagnosis: e.target.value })}
                          placeholder="Nhập bệnh kèm theo (nếu có)..."
                        />
                      </div>

                      <div className="form-field">
                        <label className="form-label" htmlFor="hisClinicalNotes">Ghi chú lâm sàng / Khám thực thể</label>
                        <input
                          id="hisClinicalNotes"
                          type="text"
                          className="form-control"
                          value={examForm.clinicalNotes}
                          onChange={(e) => updateExamField({ clinicalNotes: e.target.value })}
                          placeholder="Họng đỏ, phổi thông khí rõ, bụng mềm..."
                        />
                      </div>
                    </div>

                    <div className="form-field">
                      <label className="form-label">Chỉ định cận lâm sàng (tùy chọn — không gán giá)</label>
                      <div className="his-quick-chips" style={{ marginBottom: '6px' }}>
                        {CLS_PRESETS.map((cls) => {
                          const checked = examForm.clsSelected.includes(cls);
                          return (
                            <button
                              key={cls}
                              type="button"
                              className={`his-chip ${checked ? 'active' : ''}`}
                              onClick={() => {
                                const next = checked
                                  ? examForm.clsSelected.filter((x) => x !== cls)
                                  : [...examForm.clsSelected, cls];
                                updateExamField({ clsSelected: next });
                              }}
                            >
                              {checked ? '✓ ' : '+ '}
                              {cls}
                            </button>
                          );
                        })}
                      </div>
                      <input
                        type="text"
                        className="form-control"
                        value={examForm.clsNote}
                        onChange={(e) => updateExamField({ clsNote: e.target.value })}
                        placeholder="Ghi chú thêm chỉ định cận lâm sàng (nếu có)..."
                      />
                    </div>
                  </div>

                  <div className="his-mobile-next-step">
                    <button
                      type="button"
                      className="btn btn-primary btn-block"
                      onClick={() => onMobileTabChange?.('rx')}
                    >
                      Tiếp: Kê đơn thuốc &amp; Kết thúc →
                    </button>
                  </div>
                </div>

                {/* KHỐI D: KÊ LIỆU TRÌNH THUỐC (PRESCRIPTION BUILDER) */}
                <div className="card his-block his-mobile-step-rx">
                  <div className="his-rx-toolbar">
                    <div>
                      <div className="his-block-title" style={{ marginBottom: 0 }}>
                        Kê liệu trình thuốc (Prescription Builder)
                      </div>
                    </div>

                    <div className="his-rx-toolbar-actions">
                      <select
                        className="form-control his-compact-input"
                        style={{ width: 'auto' }}
                        value={examForm.prescriptionSource}
                        onChange={(e) => updateExamField({ prescriptionSource: e.target.value })}
                        aria-label="Phân loại nơi mua thuốc"
                      >
                        <option value="Toa mua tại quầy">Toa mua tại quầy</option>
                        <option value="Toa mua ngoài">Toa mua ngoài</option>
                      </select>

                      <div className="his-days-quick">
                        <span className="td-muted">Số ngày nhanh:</span>
                        {[3, 5, 7, 14, 30].map((d) => (
                          <button
                            key={d}
                            type="button"
                            className="his-chip"
                            onClick={() => handleApplyDaysToAll(d)}
                          >
                            {d}n
                          </button>
                        ))}
                      </div>

                      <button
                        type="button"
                        className="btn btn-primary btn-sm"
                        onClick={handleAddRxRow}
                      >
                        <Plus size={14} />
                        <span>Thêm thuốc</span>
                      </button>

                      <button
                        type="button"
                        className="btn btn-outline-primary btn-sm"
                        onClick={() => setShowHistoryModal(true)}
                      >
                        <History size={14} />
                        <span>Dùng toa cũ</span>
                      </button>

                      <button
                        type="button"
                        className="btn btn-danger-outline btn-sm"
                        onClick={handleClearRx}
                      >
                        <Eraser size={14} />
                        <span>Xóa hết toa</span>
                      </button>
                    </div>
                  </div>

                  {liveAllergyConflicts.length > 0 && (
                    <div className="inline-alert inline-alert-danger" role="alert" style={{ marginBottom: '12px' }}>
                      <AlertTriangle size={18} style={{ flexShrink: 0, marginTop: '2px' }} />
                      <div style={{ display: 'flex', flexDirection: 'column', gap: '6px' }}>
                        <div>
                          <strong>CẢNH BÁO DỊ ỨNG THUỐC:</strong> Toa thuốc có chứa thành phần khớp tiền sử dị ứng (
                          <strong>{liveAllergyConflicts.join(', ')}</strong>).
                        </div>
                        <div style={{ fontSize: '12.5px' }}>{ALLERGY_DISCLAIMER}</div>
                        <label style={{ display: 'flex', alignItems: 'center', gap: '8px', fontWeight: 700, cursor: 'pointer' }}>
                          <input
                            type="checkbox"
                            checked={examForm.confirmAllergyOverride}
                            onChange={(e) =>
                              updateExamField({ confirmAllergyOverride: e.target.checked })
                            }
                          />
                          <span>Tôi (bác sĩ) đã kiểm tra và xác nhận vẫn kê đơn thuốc này</span>
                        </label>
                      </div>
                    </div>
                  )}

                  <datalist id="hisUsageSuggestions">
                    {USAGE_SUGGESTIONS.map((u) => (
                      <option key={u} value={u} />
                    ))}
                  </datalist>

                  <div className="table-wrap">
                    <table className="his-rx-table">
                      <thead>
                        <tr>
                          <th style={{ minWidth: '175px' }}>Tên thuốc / Hoạt chất</th>
                          <th style={{ width: '82px' }}>ĐVT</th>
                          <th style={{ width: '64px' }}>Ngày</th>
                          <th style={{ width: '58px' }}>Sáng</th>
                          <th style={{ width: '58px' }}>Trưa</th>
                          <th style={{ width: '58px' }}>Chiều</th>
                          <th style={{ width: '58px' }}>Tối</th>
                          <th style={{ width: '74px' }}>Tổng SL</th>
                          <th style={{ minWidth: '150px' }}>Cách dùng</th>
                          <th style={{ width: '40px' }}></th>
                        </tr>
                      </thead>
                      <tbody>
                        {examForm.prescriptionItems.map((row) => {
                          const rowConflict = detectAllergyConflicts(
                            selectedApp.patientAllergies,
                            row.drugName
                          );
                          return (
                            <tr key={row.id} className={rowConflict.length > 0 ? 'is-allergy-hit' : ''}>
                              <td data-label="Tên thuốc">
                                <input
                                  type="text"
                                  className={`form-control his-compact-input ${
                                    rowConflict.length > 0 ? 'is-abnormal' : ''
                                  }`}
                                  value={row.drugName}
                                  onChange={(e) =>
                                    handleRxRowChange(row.id, 'drugName', e.target.value)
                                  }
                                  placeholder="VD: Paracetamol 500mg"
                                />
                                {rowConflict.length > 0 && (
                                  <div className="his-row-allergy-tag">
                                    Khớp dị ứng: {rowConflict.join(', ')}
                                  </div>
                                )}
                              </td>
                              <td data-label="ĐVT">
                                <select
                                  className="form-control his-compact-input"
                                  value={row.unit}
                                  onChange={(e) => handleRxRowChange(row.id, 'unit', e.target.value)}
                                >
                                  {UNIT_OPTIONS.map((u) => (
                                    <option key={u} value={u}>{u}</option>
                                  ))}
                                </select>
                              </td>
                              <td data-label="Số ngày">
                                <input
                                  type="number"
                                  min="1"
                                  max="180"
                                  className="form-control his-compact-input"
                                  value={row.days}
                                  onChange={(e) => handleRxRowChange(row.id, 'days', e.target.value)}
                                />
                              </td>
                              <td data-label="Sáng">
                                <input
                                  type="number"
                                  step="0.5"
                                  min="0"
                                  className="form-control his-compact-input"
                                  value={row.morning}
                                  onChange={(e) => handleRxRowChange(row.id, 'morning', e.target.value)}
                                  placeholder="0"
                                />
                              </td>
                              <td data-label="Trưa">
                                <input
                                  type="number"
                                  step="0.5"
                                  min="0"
                                  className="form-control his-compact-input"
                                  value={row.noon}
                                  onChange={(e) => handleRxRowChange(row.id, 'noon', e.target.value)}
                                  placeholder="0"
                                />
                              </td>
                              <td data-label="Chiều">
                                <input
                                  type="number"
                                  step="0.5"
                                  min="0"
                                  className="form-control his-compact-input"
                                  value={row.afternoon}
                                  onChange={(e) =>
                                    handleRxRowChange(row.id, 'afternoon', e.target.value)
                                  }
                                  placeholder="0"
                                />
                              </td>
                              <td data-label="Tối">
                                <input
                                  type="number"
                                  step="0.5"
                                  min="0"
                                  className="form-control his-compact-input"
                                  value={row.evening}
                                  onChange={(e) =>
                                    handleRxRowChange(row.id, 'evening', e.target.value)
                                  }
                                  placeholder="0"
                                />
                              </td>
                              <td data-label="Tổng SL">
                                <input
                                  type="number"
                                  step="0.5"
                                  min="0"
                                  className="form-control his-compact-input"
                                  value={row.totalQty}
                                  onChange={(e) =>
                                    handleRxRowChange(row.id, 'totalQty', e.target.value)
                                  }
                                  placeholder="SL"
                                />
                              </td>
                              <td data-label="Cách dùng">
                                <input
                                  type="text"
                                  list="hisUsageSuggestions"
                                  className="form-control his-compact-input"
                                  value={row.usage}
                                  onChange={(e) => handleRxRowChange(row.id, 'usage', e.target.value)}
                                  placeholder="Uống sau ăn..."
                                />
                              </td>
                              <td className="actions-cell">
                                <button
                                  type="button"
                                  className="btn btn-danger-outline btn-sm"
                                  onClick={() => handleRemoveRxRow(row.id)}
                                  title="Xóa dòng"
                                >
                                  <Trash2 size={13} />
                                </button>
                              </td>
                            </tr>
                          );
                        })}
                      </tbody>
                    </table>
                  </div>

                  {examForm.legacyPrescriptionText && (
                    <div className="form-field" style={{ marginTop: '10px' }}>
                      <label className="form-label">Đơn thuốc dạng văn bản (dữ liệu cũ)</label>
                      <textarea
                        className="form-control"
                        value={examForm.legacyPrescriptionText}
                        onChange={(e) =>
                          updateExamField({
                            legacyPrescriptionText: e.target.value,
                            confirmAllergyOverride: false,
                          })
                        }
                      />
                    </div>
                  )}
                </div>

                {/* KHỐI E: PHƯƠNG PHÁP ĐIỀU TRỊ, XỬ TRÍ & TÁI KHÁM */}
                <div className="card his-block his-mobile-step-rx">
                  <div className="his-block-title">Phương pháp điều trị, Xử trí &amp; Tái khám</div>
                  <div className="form-stack" style={{ gap: '12px' }}>
                    <div className="form-grid-2">
                      <div className="form-field">
                        <label className="form-label" htmlFor="hisTreatmentInput">Phương pháp điều trị</label>
                        <input
                          id="hisTreatmentInput"
                          type="text"
                          className="form-control"
                          value={examForm.treatment}
                          onChange={(e) => updateExamField({ treatment: e.target.value })}
                          placeholder="Điều trị nội khoa ngoại trú, nghỉ ngơi..."
                        />
                      </div>

                      <div className="form-field">
                        <label className="form-label" htmlFor="hisDispositionSelect">Hướng xử trí</label>
                        <select
                          id="hisDispositionSelect"
                          className="form-control"
                          value={examForm.disposition}
                          onChange={(e) => updateExamField({ disposition: e.target.value })}
                        >
                          <option value="Cấp toa cho về">Cấp toa cho về</option>
                          <option value="Hẹn tái khám">Hẹn tái khám</option>
                          <option value="Chuyển tuyến / Nhập viện">Chuyển tuyến / Nhập viện</option>
                        </select>
                      </div>
                    </div>

                    <div className="form-field">
                      <label className="form-label" htmlFor="hisAdviceInput">
                        Lời dặn bác sĩ (ăn uống, dấu hiệu cần tái khám ngay)
                      </label>
                      <textarea
                        id="hisAdviceInput"
                        className="form-control"
                        style={{ minHeight: '66px' }}
                        value={examForm.note}
                        onChange={(e) => updateExamField({ note: e.target.value })}
                        placeholder="Uống đủ nước, theo dõi nhiệt độ. Tái khám ngay nếu sốt cao liên tục hoặc khó thở..."
                      />
                    </div>

                    <div className="form-grid-2">
                      <div className="form-field">
                        <label className="form-label" htmlFor="hisFollowUpDate">
                          Ngày hẹn tái khám (tự đồng bộ nhắc email)
                        </label>
                        <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap', alignItems: 'center' }}>
                          <input
                            id="hisFollowUpDate"
                            type="date"
                            className="form-control"
                            style={{ flex: 1, minWidth: '140px' }}
                            min={selectedApp.date || getTodayVN()}
                            value={examForm.followUpDate}
                            onChange={(e) =>
                              updateExamField({
                                followUpDate: e.target.value,
                                disposition: e.target.value ? 'Hẹn tái khám' : examForm.disposition,
                              })
                            }
                          />
                          <input
                            id="hisFollowUpTime"
                            type="time"
                            className="form-control"
                            style={{ width: '124px', flexShrink: 0 }}
                            aria-label="Giờ hẹn tái khám"
                            value={examForm.followUpTime || ''}
                            onChange={(e) =>
                              updateExamField({ followUpTime: e.target.value })
                            }
                          />
                          {[3, 7, 14, 30].map((d) => (
                            <button
                              key={d}
                              type="button"
                              className="his-chip"
                              onClick={() =>
                                updateExamField({
                                  followUpDate: addDaysToISO(selectedApp.date || getTodayVN(), d),
                                  disposition: 'Hẹn tái khám',
                                })
                              }
                            >
                              +{d} ngày
                            </button>
                          ))}
                        </div>
                      </div>

                      <div className="form-field">
                        <label className="form-label" htmlFor="hisFollowUpNote">Ghi chú tái khám</label>
                        <input
                          id="hisFollowUpNote"
                          type="text"
                          className="form-control"
                          value={examForm.followUpNote}
                          onChange={(e) => updateExamField({ followUpNote: e.target.value })}
                          placeholder="Mang theo kết quả xét nghiệm / đo lại huyết áp..."
                        />
                      </div>
                    </div>

                    <div className="form-grid-2">
                      <div className="form-field">
                        <label className="form-label" htmlFor="hisExamFee">
                          Phí khám (VNĐ — để trống nếu chưa thu)
                        </label>
                        <input
                          id="hisExamFee"
                          type="number"
                          min="0"
                          step="1000"
                          className="form-control"
                          value={examForm.examFee}
                          onChange={(e) => updateExamField({ examFee: e.target.value })}
                          placeholder="Chỉ nhập khi thu trực tiếp"
                        />
                      </div>

                      <div className="form-field">
                        <label className="form-label" htmlFor="hisMedFee">
                          Tiền thuốc (VNĐ — để trống nếu chưa tính)
                        </label>
                        <input
                          id="hisMedFee"
                          type="number"
                          min="0"
                          step="1000"
                          className="form-control"
                          value={examForm.medicineFee}
                          onChange={(e) => updateExamField({ medicineFee: e.target.value })}
                          placeholder="Chỉ nhập khi tính tiền thuốc"
                        />
                      </div>
                    </div>
                  </div>
                </div>

                {/* THANH NÚT HÀNH ĐỘNG CỐ ĐỊNH DƯỚI CÙNG */}
                <div className="his-sticky-footer his-mobile-step-rx">
                  <div className="td-muted">
                    {isDirty
                      ? 'Có thay đổi chưa lưu'
                      : examForm.medical_recordId
                      ? `Đã lưu phiếu #MED-${examForm.medical_recordId} (${
                          examForm.recordStatus === 'DRAFT' ? 'Bản nháp' : 'Hoàn chỉnh'
                        })`
                      : 'Phiếu khám mới'}
                  </div>
                  <div className="his-footer-actions">
                    <button
                      type="button"
                      className="btn btn-secondary btn-sm"
                      disabled={savingExam}
                      onClick={() => handleSaveRecord('DRAFT')}
                    >
                      <Save size={15} />
                      <span>Lưu nháp</span>
                    </button>

                    <button
                      type="button"
                      className="btn btn-outline-primary btn-sm"
                      onClick={handleOpenPrintPreview}
                    >
                      <Printer size={15} />
                      <span>In đơn thuốc</span>
                    </button>

                    <button
                      type="button"
                      className="btn btn-primary btn-sm"
                      disabled={savingExam}
                      onClick={() => handleSaveRecord('FINAL')}
                    >
                      <CheckCircle2 size={15} />
                      <span>{savingExam ? 'Đang gửi...' : 'Lưu & Gửi đơn xuống quầy'}</span>
                    </button>
                  </div>
                </div>
              </div>
            )}
          </section>
        </div>
        </>
      )}

      {/* ==================== TAB 2: QUẢN LÝ KHUNG GIỜ KHÁM (07:30 - 20:00) ==================== */}
      {workspaceTab === 'slots' && (
        <section className="card">
          <div className="card-header">
            <div>
              <h2 className="card-title">Quản lý khung giờ khám (07:30 – 20:00)</h2>
              <p className="td-muted" style={{ marginTop: '2px' }}>
                Chọn thời lượng mỗi ca, bật nhanh theo Buổi hoặc tích từng ô chi tiết rồi bấm <strong>Lưu lịch khám</strong>. Các ca đã có bệnh nhân đặt được giữ nguyên.
              </p>
            </div>

            <button
              type="button"
              className="btn btn-primary btn-sm"
              onClick={handleBatchSaveSlots}
              disabled={!doctorId || savingSlot}
            >
              <Save size={15} />
              <span>{savingSlot ? 'Đang lưu...' : `Lưu lịch khám (${applyDates.length} ngày)`}</span>
            </button>
          </div>

          {/* 1. Chọn ngày áp dụng (1 ngày hoặc nhiều ngày trong tuần) */}
          <div className="slot-manager-block">
            <div className="slot-manager-row">
              <div className="slot-manager-label">
                <Calendar size={15} color="#244d54" />
                <span>1. Ngày áp dụng</span>
              </div>
              <div className="slot-date-controls">
                <input
                  type="date"
                  className="form-control"
                  style={{ width: '165px', height: '36px' }}
                  min={getTodayVN()}
                  value={selectedDate}
                  onChange={(e) => {
                    const val = e.target.value;
                    if (val) setSelectedDate(val);
                  }}
                  aria-label="Chọn ngày xem và áp dụng"
                />
                <button
                  type="button"
                  className="his-chip"
                  onClick={() => {
                    const base = selectedDate || getTodayVN();
                    setApplyDates(Array.from({ length: 7 }, (_, i) => addDaysToISO(base, i)));
                  }}
                >
                  Chọn cả 7 ngày tới
                </button>
                <button
                  type="button"
                  className="his-chip"
                  onClick={() => setApplyDates([selectedDate || getTodayVN()])}
                >
                  Chỉ ngày {formatDateVN(selectedDate)}
                </button>
              </div>
            </div>

            <div className="slot-week-chips">
              {Array.from({ length: 7 }, (_, idx) => {
                const iso = addDaysToISO(selectedDate || getTodayVN(), idx);
                const checked = applyDates.includes(iso);
                return (
                  <button
                    key={iso}
                    type="button"
                    className={`slot-day-chip ${checked ? 'active' : ''}`}
                    onClick={() => handleToggleApplyDate(iso)}
                  >
                    <span>{getShortWeekdayVN(iso)}</span>
                    <strong>{iso.slice(8, 10)}/{iso.slice(5, 7)}</strong>
                  </button>
                );
              })}
            </div>
          </div>

          {/* 2. Chọn thời lượng mỗi ca khám */}
          <div className="slot-manager-block">
            <div className="slot-manager-label" style={{ marginBottom: '10px' }}>
              <Clock size={15} color="#244d54" />
              <span>2. Thời lượng mỗi ca khám</span>
            </div>
            <div className="slot-duration-group">
              {SLOT_DURATION_OPTIONS.map((mins) => (
                <button
                  key={mins}
                  type="button"
                  className={`slot-duration-btn ${slotDuration === mins ? 'active' : ''}`}
                  onClick={() => handleChangeDuration(mins)}
                >
                  {mins} phút
                </button>
              ))}
            </div>
          </div>

          {/* 3. Chọn nhanh theo Buổi & 4. Lưới ô checkbox chi tiết 07:30 - 20:00 */}
          <div className="slot-sessions-wrapper">
            {['MORNING', 'AFTERNOON', 'EVENING'].map((sessionKey) => {
              const cfg = SHIFT_PRESET_CONFIG[sessionKey];
              const bounds = shiftBounds[sessionKey];
              const enabled = shiftEnabled[sessionKey];
              const gridItems = slotGridsBySession[sessionKey] || [];

              return (
                <div key={sessionKey} className="slot-session-card">
                  <div className="slot-session-head">
                    <div className="slot-session-title-group">
                      <button
                        type="button"
                        className={`slot-preset-toggle ${enabled ? 'active' : ''}`}
                        onClick={() => handleToggleShiftPreset(sessionKey)}
                      >
                        <Check size={14} />
                        <span>{enabled ? `Đang chọn ${cfg.label}` : `Chọn nhanh ${cfg.label}`}</span>
                      </button>
                    </div>

                    <div className="slot-session-bounds">
                      <label className="slot-bound-field">
                        <span>Từ</span>
                        <select
                          className="form-control his-compact-input"
                          value={bounds.start}
                          onChange={(e) => handleUpdateShiftBound(sessionKey, 'start', e.target.value)}
                          aria-label={`${cfg.label} giờ bắt đầu`}
                        >
                          {cfg.starts.map((t) => (
                            <option key={t} value={t}>{t}</option>
                          ))}
                        </select>
                      </label>
                      <label className="slot-bound-field">
                        <span>Đến</span>
                        <select
                          className="form-control his-compact-input"
                          value={bounds.end}
                          onChange={(e) => handleUpdateShiftBound(sessionKey, 'end', e.target.value)}
                          aria-label={`${cfg.label} giờ kết thúc`}
                        >
                          {cfg.ends.map((t) => (
                            <option key={t} value={t}>{t}</option>
                          ))}
                        </select>
                      </label>
                    </div>
                  </div>

                  <div className="slot-checkbox-grid">
                    {gridItems.map((item) => {
                      const existing = existingDaySlotByKey.get(item.key);
                      const isBooked = existing?.book === true;
                      const isChecked = isBooked || checkedSlotKeys.has(item.key);
                      const matchedApp = isBooked ? findActiveAppointmentForSlot(existing) : null;

                      return (
                        <label
                          key={item.key}
                          className={`slot-check-tile ${isBooked ? 'is-booked' : isChecked ? 'is-checked' : ''}`}
                        >
                          <input
                            type="checkbox"
                            checked={isChecked}
                            disabled={isBooked}
                            onChange={() => handleToggleSlotKey(item.key)}
                          />
                          <div className="slot-check-body">
                            <span className="slot-check-time">{item.startTime} – {item.endTime}</span>
                            <span className="slot-check-meta">
                              {isBooked
                                ? matchedApp
                                  ? `Đã đặt (${matchedApp.patientName || 'BN'})`
                                  : 'Đã có khách đặt'
                                : isChecked
                                ? 'Mở nhận lịch'
                                : 'Nghỉ / Bận'}
                            </span>
                          </div>
                        </label>
                      );
                    })}
                  </div>
                </div>
              );
            })}
          </div>

          {/* Giữ hiển thị các slot đã có bệnh nhân đặt nằm ngoài lưới thời lượng hiện tại (nếu có) */}
          {customBookedSlots.length > 0 && (
            <div className="slot-session-card" style={{ marginTop: '14px' }}>
              <div className="slot-session-head">
                <strong>Các ca đã có bệnh nhân đặt khác múi thời lượng (tự động giữ nguyên)</strong>
              </div>
              <div className="slot-checkbox-grid">
                {customBookedSlots.map((slot) => {
                  const matchedApp = findActiveAppointmentForSlot(slot);
                  return (
                    <div
                      key={slot.DoctorSlot_Id || slot.id}
                      className="slot-check-tile is-booked"
                    >
                      <Lock size={14} />
                      <div className="slot-check-body">
                        <span className="slot-check-time">
                          {formatTimeShort(slot.startTime)} – {formatTimeShort(slot.endTime)}
                        </span>
                        <span className="slot-check-meta">
                          {matchedApp ? `Đã đặt (${matchedApp.patientName || 'BN'})` : 'Đã đặt'}
                        </span>
                      </div>
                    </div>
                  );
                })}
              </div>
            </div>
          )}

          <div className="slot-manager-footer">
            <span className="td-muted">
              Đã chọn <strong>{checkedSlotKeys.size}</strong> khung giờ cho ngày {formatDateVN(selectedDate)}
              {applyDates.length > 1 ? ` (áp dụng cho ${applyDates.length} ngày đã tích)` : ''}.
            </span>
            <button
              type="button"
              className="btn btn-primary"
              onClick={handleBatchSaveSlots}
              disabled={!doctorId || savingSlot}
            >
              <Save size={16} />
              <span>{savingSlot ? 'Đang lưu lịch...' : 'Lưu lịch khám'}</span>
            </button>
          </div>
        </section>
      )}

      {/* ==================== MODAL LỊCH SỬ KHÁM & DÙNG TOA CŨ (PHẦN 2) ==================== */}
      {showHistoryModal && selectedApp && (
        <PatientHistoryModal
          appointment={selectedApp}
          onClose={() => setShowHistoryModal(false)}
          onLoadPrescription={handleLoadOldPrescription}
          showToast={showToast}
        />
      )}

      {/* ==================== DRAWER HỒ SƠ BÉ & TIÊM CHỦNG (KHÔNG MẤT FORM) ==================== */}
      {childDrawer && (
        <div className="his-drawer-backdrop" role="dialog" aria-modal="true">
          <div className="his-child-drawer">
            <div className="modal-header">
              <h3 className="modal-title" style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                <Baby size={18} color="#244d54" />
                <span>Hồ sơ bé &amp; Tiêm chủng</span>
              </h3>
              <button
                type="button"
                className="modal-close"
                onClick={() => setChildDrawer(null)}
                aria-label="Đóng"
              >
                <X size={18} />
              </button>
            </div>

            {childDrawer.loading ? (
              <div className="empty-box">Đang tải hồ sơ bé...</div>
            ) : (
              <div className="form-stack" style={{ gap: '14px' }}>
                {childDrawer.profile && (
                  <div className="record-detail-item">
                    <div className="record-detail-label">Thông tin bé</div>
                    <div className="record-detail-value">
                      <strong>{childDrawer.profile.fullName}</strong> ({childDrawer.profile.ageDisplay || '--'} •{' '}
                      {childDrawer.profile.gender || '--'})
                      <br />
                      Ngày sinh: {formatDateVN(childDrawer.profile.dateOfBirth)} • Cân nặng:{' '}
                      <strong>
                        {childDrawer.profile.weightKg != null
                          ? `${childDrawer.profile.weightKg} kg`
                          : 'Chưa cập nhật'}
                      </strong>
                      <br />
                      Dị ứng: {childDrawer.profile.allergies || 'Không ghi nhận'}
                      {childDrawer.profile.vaccinationNote && (
                        <>
                          <br />
                          Ghi chú tiêm: {childDrawer.profile.vaccinationNote}
                        </>
                      )}
                    </div>
                  </div>
                )}

                <form onSubmit={handleAddDrawerVaccination} className="record-detail-item">
                  <div className="record-detail-label" style={{ display: 'flex', alignItems: 'center', gap: '6px' }}>
                    <Syringe size={13} />
                    <span>Thêm mũi tiêm mới</span>
                  </div>
                  <div className="form-grid-2" style={{ gap: '8px', marginTop: '8px' }}>
                    <input
                      type="text"
                      className="form-control his-compact-input"
                      placeholder="Tên vắc-xin *"
                      value={newVacForm.vaccineName}
                      onChange={(e) =>
                        setNewVacForm({ ...newVacForm, vaccineName: e.target.value })
                      }
                      required
                    />
                    <input
                      type="text"
                      className="form-control his-compact-input"
                      placeholder="Mũi / Liều"
                      value={newVacForm.doseNumber}
                      onChange={(e) =>
                        setNewVacForm({ ...newVacForm, doseNumber: e.target.value })
                      }
                    />
                    <input
                      type="date"
                      className="form-control his-compact-input"
                      value={newVacForm.scheduledDate}
                      onChange={(e) =>
                        setNewVacForm({ ...newVacForm, scheduledDate: e.target.value })
                      }
                      aria-label="Ngày dự kiến"
                    />
                    <select
                      className="form-control his-compact-input"
                      value={newVacForm.status}
                      onChange={(e) =>
                        setNewVacForm({ ...newVacForm, status: e.target.value })
                      }
                    >
                      <option value="PLANNED">Dự kiến tiêm</option>
                      <option value="DONE">Đã tiêm</option>
                    </select>
                  </div>
                  <div style={{ marginTop: '8px', display: 'flex', justifyContent: 'flex-end' }}>
                    <button type="submit" className="btn btn-primary btn-sm" disabled={savingVac}>
                      <FilePlus2 size={13} />
                      <span>{savingVac ? 'Đang lưu...' : 'Thêm mũi tiêm'}</span>
                    </button>
                  </div>
                </form>

                <div>
                  <div className="his-block-title">
                    Các mũi tiêm đã ghi nhận ({childDrawer.vaccinations.length})
                  </div>
                  {childDrawer.vaccinations.length === 0 ? (
                    <div className="empty-box">Chưa có mũi tiêm nào được ghi nhận.</div>
                  ) : (
                    <div className="form-stack" style={{ gap: '8px' }}>
                      {childDrawer.vaccinations.map((v) => (
                        <div key={v.id} className="record-detail-item" style={{ display: 'flex', justifyContent: 'space-between', gap: '8px', alignItems: 'center' }}>
                          <div>
                            <strong>{v.vaccineName}</strong>
                            {v.doseNumber ? ` (${v.doseNumber})` : ''}
                            <div className="td-muted">
                              Dự kiến: {formatDateVN(v.scheduledDate)} • Đã tiêm: {formatDateVN(v.administeredDate)}
                            </div>
                          </div>
                          <button
                            type="button"
                            className={`btn btn-sm ${
                              v.status === 'DONE' ? 'btn-secondary' : 'btn-outline-primary'
                            }`}
                            onClick={() => handleToggleDrawerVaccination(v)}
                          >
                            {v.status === 'DONE' ? 'Đã tiêm ✓' : 'Đánh dấu đã tiêm'}
                          </button>
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              </div>
            )}
          </div>
        </div>
      )}

      {/* ==================== MODAL CHỈ SỐ HUYẾT ÁP / ĐƯỜNG HUYẾT ==================== */}
      {patientMetricsModal && (
        <div className="modal-backdrop" role="dialog" aria-modal="true">
          <div className="modal-card" style={{ maxWidth: '640px' }}>
            <div className="modal-header">
              <h3 className="modal-title" style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                <Activity size={18} color="#244d54" />
                <span>Lịch sử huyết áp &amp; đường huyết • {patientMetricsModal.patientName}</span>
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
                          {m.systolicBp != null && m.diastolicBp != null ? (
                            <strong>{m.systolicBp}/{m.diastolicBp} mmHg</strong>
                          ) : (
                            '--'
                          )}
                        </td>
                        <td data-label="Đường huyết">
                          {m.bloodSugar != null ? (
                            <strong>{m.bloodSugar} {m.bloodSugarUnit || 'mg/dL'}</strong>
                          ) : (
                            '--'
                          )}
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
