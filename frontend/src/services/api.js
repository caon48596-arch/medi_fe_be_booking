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
export const normalizeBaseUrl = (rawUrl) => {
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
export const getBaseUrl = () => {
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

export const setBaseUrl = (url) => {
  const normalized = normalizeBaseUrl(url);
  if (!normalized) {
    localStorage.removeItem(STORAGE_KEY);
  } else {
    localStorage.setItem(STORAGE_KEY, normalized);
  }
};

export const getDirectServerPortUrl = (port = 8080) => {
  if (typeof window === 'undefined') return `http://localhost:${port}`;
  return `${window.location.protocol}//${window.location.hostname}:${port}`;
};

export const getEffectiveApiUrl = () => {
  const base = getBaseUrl();
  if (base) return `${base}/api`;
  if (typeof window !== 'undefined') return `${window.location.origin}/api`;
  return '/api';
};

export const createClient = (overrideBaseUrl = null) => {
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
            'API trả về HTML thay vì JSON. Vui lòng kiểm tra cấu hình Nginx Reverse Proxy (/api/) hoặc chọn kết nối cổng :8080 trong phần Cài đặt.'
          )
        );
      }
      return response.data;
    },
    (error) => {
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

// ==================== SYSTEM HEALTH API ====================
export const healthApi = {
  check: (overrideBaseUrl = null) => createClient(overrideBaseUrl).get('/api/health'),
};

// ==================== USER APIs ====================
export const userApi = {
  // Đăng ký bệnh nhân nội bộ (không yêu cầu OTP khi đăng ký)
  register: (data) => createClient().post('/api/user/register', data),
  // Đăng nhập bệnh nhân (bước 1: gửi user/pass để nhận OTP; bước 2: gửi kèm otp để hoàn tất)
  login: (data) => createClient().post('/api/user/login', data),
  // Xác nhận OTP đăng nhập bệnh nhân
  verifyLoginOtp: (data) =>
    createClient().post('/api/user/verify-login-otp', {
      username: data.username,
      email: data.email,
      otp: Number(data.otp),
    }),
  verifyOtp: (data) =>
    createClient().post('/api/user/verify-otp', {
      email: data.email,
      username: data.username,
      otp: Number(data.otp),
    }),
  logout: (username) => createClient().post('/api/user/logout', { username }),
  getAppointments: (username, id) => {
    const params = {};
    if (username) params.username = username;
    if (id) params.id = id;
    return createClient().get('/api/user/get', { params });
  },
  bookAppointment: (data) => createClient().post('/api/user/booking', data),
  getUser: (id) => createClient().get(`/api/user/getuser/${id}`),
  getProfile: (username) =>
    createClient().get('/api/user/profile', { params: username ? { username } : {} }),
  getAllUsers: () => createClient().get('/api/user/all'),
  updateUser: (id, data) => createClient().put(`/api/user/updateUser/${id}`, data),
  deleteUser: (id) => createClient().delete(`/api/user/deleteUser/${id}`),
};

// ==================== DOCTOR APIs ====================
export const doctorApi = {
  // Đăng ký bác sĩ nội bộ (không yêu cầu OTP khi đăng ký)
  register: (data) => createClient().post('/api/doctor/register', data),
  // Đăng nhập bác sĩ (bước 1: gửi user/pass để nhận OTP; bước 2: gửi kèm otp để hoàn tất)
  login: (data) => createClient().post('/api/doctor/login', data),
  // Xác nhận OTP đăng nhập bác sĩ
  verifyLoginOtp: (data) =>
    createClient().post('/api/doctor/verify-login-otp', {
      username: data.username,
      email: data.email,
      otp: Number(data.otp),
    }),
  verifyOtp: (data) =>
    createClient().post('/api/doctor/verify-otp', {
      email: data.email,
      username: data.username,
      otp: Number(data.otp),
    }),
  logout: (username) => createClient().post('/api/doctor/logout', { username }),
  getMe: () => createClient().get('/api/doctor/me'),
  getAll: () => createClient().get('/api/doctor/list'),
  getSlots: (username) =>
    createClient().get(`/api/doctor/${encodeURIComponent(username)}/slots`),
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
};

// ==================== DOCTOR SLOTS APIs ====================
export const slotApi = {
  create: (data) => createClient().post('/api/doctor-slots/create', data),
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
  update: (data) => createClient().put('/api/doctor-slots/update', data),
  delete: (doctorSlotId) =>
    createClient().delete(`/api/doctor-slots/delete/${doctorSlotId}`),
};

// ==================== APPOINTMENT APIs ====================
export const appointmentApi = {
  create: (data) => createClient().post('/api/appointment/create', data),
  read: (patienId = null) =>
    createClient().get('/api/appointment/read', {
      params: patienId ? { patientId: patienId } : {},
    }),
  update: (data) => createClient().put('/api/appointment/update', data),
  cancel: (id) => createClient().post(`/api/appointment/cancel/${id}`),
  delete: (id) => createClient().delete(`/api/appointment/delete/${id}`),
  publicBook: (data) => createClient().post('/api/appointment/public/book', data),
  publicLookup: (appointmentId, phone) =>
    createClient().get('/api/appointment/public/lookup', {
      params: { appointmentId, phone },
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
  getById: (id) => createClient().get(`/api/medical-records/${id}`),
  getByAppointment: (appointmentId) =>
    createClient().get(`/api/medical-records/by-appointment/${appointmentId}`),
  getPatientHistory: (params = {}) =>
    createClient().get('/api/medical-records/patient-history', { params }),
  update: (data) => createClient().put('/api/medical-records/update', data),
  delete: (medicalRecordId) =>
    createClient().delete(`/api/medical-records/delete/${medicalRecordId}`),
};

// ==================== UNIFIED STAFF AUTH (DOCTOR / ADMIN) ====================
export const authApi = {
  login: (data) => createClient().post('/api/auth/login', data),
  verifyLoginOtp: (data) => createClient().post('/api/auth/verify-login-otp', data),
};

// ==================== CATALOG APIs (KHOA -> BỆNH -> TRIỆU CHỨNG) ====================
export const catalogApi = {
  getTree: () => createClient().get('/api/catalog/tree'),
  suggestDepartment: (payloadOrSymptoms = [], freeTextArg = '') => {
    const payload = Array.isArray(payloadOrSymptoms)
      ? { symptoms: payloadOrSymptoms, freeText: freeTextArg }
      : {
          age:
            payloadOrSymptoms?.age !== '' &&
            payloadOrSymptoms?.age !== null &&
            payloadOrSymptoms?.age !== undefined
              ? Number(payloadOrSymptoms.age)
              : null,
          ageMonths:
            payloadOrSymptoms?.ageMonths !== '' &&
            payloadOrSymptoms?.ageMonths !== null &&
            payloadOrSymptoms?.ageMonths !== undefined
              ? Number(payloadOrSymptoms.ageMonths)
              : null,
          symptoms: Array.isArray(payloadOrSymptoms?.symptoms) ? payloadOrSymptoms.symptoms : [],
          freeText: payloadOrSymptoms?.freeText || '',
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
  getAppointments: () => createClient().get('/api/admin/appointments'),
  updateAppointmentStatus: (id, status) =>
    createClient().put(`/api/admin/appointments/${id}/status`, { status }),
  cancelAppointment: (id) => createClient().post(`/api/admin/appointments/${id}/cancel`),
  getCatalogTree: () => createClient().get('/api/admin/catalog/tree'),
  createDepartment: (data) => createClient().post('/api/admin/catalog/departments', data),
  updateDepartment: (id, data) => createClient().put(`/api/admin/catalog/departments/${id}`, data),
  deleteDepartment: (id) => createClient().delete(`/api/admin/catalog/departments/${id}`),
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
