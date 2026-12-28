import axios from 'axios';

const STORAGE_KEY = 'EMEDICAL_API_URL';

const isLocalHostname = (hostname) =>
  !hostname ||
  hostname === 'localhost' ||
  hostname === '127.0.0.1' ||
  hostname === '[::1]';

const pointsToLocalhost = (url) =>
  /^https?:\/\/(localhost|127\.0\.0\.1|\[::1\])(?::\d+)?(\/|$)/i.test(url);

// Chuẩn hóa Base URL: bỏ dấu '/' dư ở cuối và bỏ hậu tố '/api' (vì các route đã có tiền tố '/api/...')
const normalizeBaseUrl = (rawUrl) => {
  if (!rawUrl || !rawUrl.trim()) return '';
  let cleaned = rawUrl.trim().replace(/\/+$/, '');

  // Hỗ trợ cú pháp rút gọn ":8080" -> tự động ghép với IP/Domain của máy chủ EC2 hiện tại
  if (cleaned.startsWith(':') && typeof window !== 'undefined') {
    cleaned = `${window.location.protocol}//${window.location.hostname}${cleaned}`;
  }

  if (cleaned.toLowerCase().endsWith('/api')) {
    cleaned = cleaned.slice(0, -4).replace(/\/+$/, '');
  }

  return cleaned;
};

// Tự động xác định API Base URL tương thích với mọi máy chủ EC2, Nginx Reverse Proxy, Docker, JAR và Local
const getBaseUrl = () => {
  const onRemoteServer =
    typeof window !== 'undefined' && !isLocalHostname(window.location.hostname);

  const custom =
    typeof window !== 'undefined' ? localStorage.getItem(STORAGE_KEY) : null;
  if (custom && custom.trim()) {
    const normalizedCustom = normalizeBaseUrl(custom);
    // Tránh lỗi kẹt URL localhost cũ khi ứng dụng đang chạy trên IP/Domain EC2 thực tế
    if (!(onRemoteServer && pointsToLocalhost(normalizedCustom))) {
      return normalizedCustom;
    }
  }

  const runtimeUrl =
    typeof window !== 'undefined' && window.__EMEDICAL_CONFIG__?.API_URL
      ? normalizeBaseUrl(window.__EMEDICAL_CONFIG__.API_URL)
      : '';
  if (runtimeUrl && !(onRemoteServer && pointsToLocalhost(runtimeUrl))) {
    return runtimeUrl;
  }

  const envUrl = import.meta.env.VITE_API_URL
    ? normalizeBaseUrl(import.meta.env.VITE_API_URL)
    : '';
  if (envUrl && !(onRemoteServer && pointsToLocalhost(envUrl))) {
    return envUrl;
  }

  // Mặc định '' (Same-Origin): tự động gọi tới <origin hiện tại>/api/...
  // Tương thích tức thì với mọi IP Public EC2 / Elastic IP / Domain qua Nginx (:80/:443), Spring Boot JAR (:8080) hoặc Vite Proxy (:5173)
  return '';
};

const createClient = (overrideBaseUrl = null) => {
  const resolvedBaseUrl =
    overrideBaseUrl !== null ? normalizeBaseUrl(overrideBaseUrl) : getBaseUrl();

  const instance = axios.create({
    baseURL: resolvedBaseUrl,
    withCredentials: true, // Gửi và lưu Cookie Session (SESSION / JSESSIONID) với Spring Session Redis
    headers: {
      'Content-Type': 'application/json',
      Accept: 'application/json',
    },
  });

  // Interceptor tự động kiểm tra định dạng phản hồi và chuẩn hóa thông báo lỗi
  instance.interceptors.response.use(
    (response) => {
      const contentType = response.headers?.['content-type'] || '';
      if (
        typeof response.data === 'string' &&
        (contentType.includes('text/html') ||
          response.data.trim().toLowerCase().startsWith('<!doctype html'))
      ) {
        return Promise.reject(
          new Error(
            'API trả về HTML thay vì JSON. Vui lòng kiểm tra cấu hình Nginx Reverse Proxy (/api/) hoặc dịch vụ Backend.'
          )
        );
      }
      return response.data;
    },
    (error) => {
      const status = error.response?.status;
      const reqUrl = String(error.config?.url || '');
      const isAuthLoginEndpoint =
        reqUrl.includes('/auth/login') ||
        reqUrl.includes('/user/login') ||
        reqUrl.includes('/doctor/login');
      if (status === 401 && !isAuthLoginEndpoint && typeof window !== 'undefined') {
        window.dispatchEvent(new CustomEvent('emedical:unauthorized'));
      }
      const targetEndpoint = resolvedBaseUrl || (typeof window !== 'undefined' ? window.location.origin : 'máy chủ');
      const message =
        error.response?.data?.message ||
        error.response?.data?.error ||
        (error.message === 'Network Error'
          ? `Không thể kết nối đến máy chủ Backend (${targetEndpoint}/api). Vui lòng kiểm tra dịch vụ Backend hoặc cấu hình Reverse Proxy trên máy chủ.`
          : error.message) ||
        'Lỗi kết nối tới máy chủ';
      return Promise.reject(new Error(message));
    }
  );

  return instance;
};

// ==================== USER APIs ====================
export const userApi = {
  // Đăng ký bệnh nhân nội bộ (không yêu cầu OTP khi đăng ký)
  register: (data) => createClient().post('/api/user/register', data),
  logout: (username) => createClient().post('/api/user/logout', { username }),
  getAppointments: (username, id) => {
    const params = {};
    if (username) params.username = username;
    if (id) params.id = id;
    return createClient().get('/api/user/get', { params });
  },
  bookAppointment: (data) => createClient().post('/api/user/booking', data),
  getProfile: (username) =>
    createClient().get('/api/user/profile', { params: username ? { username } : {} }),
  getAllUsers: () => createClient().get('/api/user/all'),
};

// ==================== DOCTOR APIs ====================
export const doctorApi = {
  logout: (username) => createClient().post('/api/doctor/logout', { username }),
  getMe: () => createClient().get('/api/doctor/me'),
  getAll: () => createClient().get('/api/doctor/list'),
  getAppointments: (doctorId) =>
    createClient().get(`/api/doctor/${doctorId}/appointments`),
  confirmAppointment: (doctorId, appointmentId) =>
    createClient().post(`/api/doctor/${doctorId}/appointments/${appointmentId}/confirm`),
  startExam: (doctorId, appointmentId) =>
    createClient().post(`/api/doctor/${doctorId}/appointments/${appointmentId}/start-exam`),
  completeAppointment: (doctorId, appointmentId) =>
    createClient().post(`/api/doctor/${doctorId}/appointments/${appointmentId}/complete`),
  rejectAppointment: (doctorId, appointmentId) =>
    createClient().post(`/api/doctor/${doctorId}/appointments/${appointmentId}/reject`),
  markNoShow: (doctorId, appointmentId) =>
    createClient().post(`/api/doctor/${doctorId}/appointments/${appointmentId}/no-show`),
};

// ==================== CONSULTATION & STAFF OPERATIONS APIs ====================
export const consultationApi = {
  submitPublic: (data) => createClient().post('/api/consultations/public', data),
};

export const staffApi = {
  getConsultations: () => createClient().get('/api/staff/consultations'),
  updateConsultation: (id, data) => createClient().put(`/api/staff/consultations/${id}`, data),
  getNoShows: () => createClient().get('/api/staff/no-shows'),
  requeueNoShow: (id, note) => createClient().post(`/api/staff/no-shows/${id}/requeue`, { note }),
  cancelNoShow: (id, reason) => createClient().post(`/api/staff/no-shows/${id}/cancel`, { reason }),
  getPrescriptions: () => createClient().get('/api/staff/prescriptions'),
  dispensePrescription: (id) => createClient().post(`/api/staff/prescriptions/${id}/dispense`),
  getInventory: () => createClient().get('/api/staff/inventory'),
  createMedicine: (data) => createClient().post('/api/staff/inventory', data),
  updateMedicine: (id, data) => createClient().put(`/api/staff/inventory/${id}`, data),
  deleteMedicine: (id) => createClient().delete(`/api/staff/inventory/${id}`),
};

// ==================== DOCTOR SLOTS APIs ====================
export const slotApi = {
  read: (doctorId = null) =>
    createClient().get('/api/doctor-slots/read', {
      params: doctorId ? { doctorId } : {},
    }),
  getAvailable: (department, date) =>
    createClient().get('/api/doctor-slots/available', {
      params: {
        ...(department && department !== 'ALL' ? { department } : {}),
        date,
      },
    }),
  batchSync: (data) => createClient().post('/api/doctor-slots/batch-sync', data),
};

// ==================== APPOINTMENT APIs ====================
export const appointmentApi = {
  publicBook: (data) => createClient().post('/api/appointment/public/book', data),
  publicLookup: (appointmentId, phone) =>
    createClient().get('/api/appointment/public/lookup', {
      params: { appointmentId, phone },
    }),
  publicLookupByPhone: (phone) =>
    createClient().get('/api/appointment/public/by-phone', {
      params: { phone },
    }),
  publicCancel: (appointmentId, phone) =>
    createClient().post('/api/appointment/public/cancel', { appointmentId, phone }),
  publicReschedule: (appointmentId, phone, newSlotId) =>
    createClient().post('/api/appointment/public/reschedule', {
      appointmentId,
      phone,
      newSlotId,
    }),
};

// ==================== MEDICAL RECORDS APIs ====================
export const medicalRecordsApi = {
  create: (data) => createClient().post('/api/medical-records/create', data),
  read: (medicalRecordId = null) =>
    createClient().get('/api/medical-records/read', {
      params: medicalRecordId ? { medicalRecordId } : {},
    }),
  getPatientHistory: (params = {}) =>
    createClient().get('/api/medical-records/patient-history', { params }),
  update: (data) => createClient().put('/api/medical-records/update', data),
};

// ==================== UNIFIED STAFF AUTH (DOCTOR / ADMIN) ====================
export const authApi = {
  login: (data) => createClient().post('/api/auth/login', data),
  verifyLoginOtp: (data) => createClient().post('/api/auth/verify-login-otp', data),
  sendDoctorRegisterOtp: (email) =>
    createClient().post('/api/auth/doctor/send-register-otp', { email }),
  registerDoctorWithOtp: (data) =>
    createClient().post('/api/auth/doctor/register', data),
  sendDoctorResetOtp: (email) =>
    createClient().post('/api/auth/doctor/send-reset-otp', { email }),
  resetDoctorPassword: (data) =>
    createClient().post('/api/auth/doctor/reset-password', data),
};

// ==================== CATALOG APIs (KHOA -> BỆNH -> TRIỆU CHỨNG) ====================
export const catalogApi = {
  getTree: () => createClient().get('/api/catalog/tree'),
  suggestDepartment: (payloadData = {}) => {
    const payload = {
      age:
        payloadData?.age !== '' &&
        payloadData?.age !== null &&
        payloadData?.age !== undefined
          ? Number(payloadData.age)
          : null,
      ageMonths:
        payloadData?.ageMonths !== '' &&
        payloadData?.ageMonths !== null &&
        payloadData?.ageMonths !== undefined
          ? Number(payloadData.ageMonths)
          : null,
      symptoms: Array.isArray(payloadData?.symptoms) ? payloadData.symptoms : [],
      freeText: payloadData?.freeText || '',
    };
    return createClient().post('/api/catalog/suggest-department', payload);
  },
};

// ==================== CHILD PROFILE APIs (HỒ SƠ BÉ - PHỤ HUYNH) ====================
export const childApi = {
  list: () => createClient().get('/api/children'),
  get: (id) => createClient().get(`/api/children/${id}`),
  create: (data) => createClient().post('/api/children', data),
  update: (id, data) => createClient().put(`/api/children/${id}`, data),
  delete: (id) => createClient().delete(`/api/children/${id}`),
  book: (id, data) => createClient().post(`/api/children/${id}/book`, data),
  listVaccinations: (id) => createClient().get(`/api/children/${id}/vaccinations`),
  createVaccination: (id, data) => createClient().post(`/api/children/${id}/vaccinations`, data),
  updateVaccination: (id, vacId, data) =>
    createClient().put(`/api/children/${id}/vaccinations/${vacId}`, data),
  deleteVaccination: (id, vacId) =>
    createClient().delete(`/api/children/${id}/vaccinations/${vacId}`),
};

// ==================== ADULT HEALTH METRICS & FOLLOW-UPS (PART 3C) ====================
export const healthMetricsApi = {
  create: (data) => createClient().post('/api/health-metrics', data),
  listMy: () => createClient().get('/api/health-metrics'),
  delete: (id) => createClient().delete(`/api/health-metrics/${id}`),
  getByPatient: (patientUserId) =>
    createClient().get(`/api/health-metrics/patient/${patientUserId}`),
  listFollowUps: () => createClient().get('/api/health-metrics/follow-ups'),
};

// ==================== ADMIN APIs ====================
export const adminApi = {
  getDoctors: () => createClient().get('/api/admin/doctors'),
  createDoctor: (data) => createClient().post('/api/admin/doctors', data),
  updateDoctor: (id, data) => createClient().put(`/api/admin/doctors/${id}`, data),
  toggleDoctorActive: (id) => createClient().post(`/api/admin/doctors/${id}/toggle-active`),
  deleteDoctor: (id) => createClient().delete(`/api/admin/doctors/${id}`),
  getStaff: () => createClient().get('/api/admin/staff'),
  createStaff: (data) => createClient().post('/api/admin/staff', data),
  toggleStaffActive: (id) => createClient().post(`/api/admin/staff/${id}/toggle-active`),
  getAppointments: () => createClient().get('/api/admin/appointments'),
  updateAppointmentStatus: (id, status) =>
    createClient().put(`/api/admin/appointments/${id}/status`, { status }),
  cancelAppointment: (id) => createClient().post(`/api/admin/appointments/${id}/cancel`),
  getCatalogTree: () => createClient().get('/api/admin/catalog/tree'),
  updateDepartment: (id, data) => createClient().put(`/api/admin/catalog/departments/${id}`, data),
  createDisease: (data) => createClient().post('/api/admin/catalog/diseases', data),
  updateDisease: (id, data) => createClient().put(`/api/admin/catalog/diseases/${id}`, data),
  deleteDisease: (id, confirm = false) =>
    createClient().delete(`/api/admin/catalog/diseases/${id}`, {
      params: confirm ? { confirm: true } : {},
    }),
  createSymptom: (data) => createClient().post('/api/admin/catalog/symptoms', data),
  updateSymptom: (id, data) => createClient().put(`/api/admin/catalog/symptoms/${id}`, data),
  deleteSymptom: (id) => createClient().delete(`/api/admin/catalog/symptoms/${id}`),
};
