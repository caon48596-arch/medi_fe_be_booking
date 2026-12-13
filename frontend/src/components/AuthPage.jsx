import React, { useState, useEffect, useRef } from 'react';
import {
  AlertCircle,
  ArrowLeft,
  Eye,
  EyeOff,
  KeyRound,
  Stethoscope,
  User,
  UserPlus,
} from 'lucide-react';
import hospitalHero from '../assets/hospital-hero.jpg';
import { HOSPITAL_NAME } from './Navbar';
import { authApi, userApi } from '../services/api';

const OTP_DURATION_SECONDS = 300; // 5 phút
const VN_PHONE_REGEX = /^0[35789]\d{8}$/;

export default function AuthPage({
  onLoginSuccess,
  onBack,
  showToast,
  defaultPortal = 'PATIENT',
  resetSignal = 0,
}) {
  const [portal, setPortal] = useState(defaultPortal === 'DOCTOR' ? 'DOCTOR' : 'PATIENT'); // 'PATIENT' | 'DOCTOR'
  const [step, setStep] = useState('login'); // 'login' | 'register' | 'otp'
  const [identifier, setIdentifier] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);

  // Register patient state (chỉ 4 trường tinh gọn)
  const [regForm, setRegForm] = useState({
    username: '',
    phone: '',
    email: '',
    password: '',
  });
  const [showRegPassword, setShowRegPassword] = useState(false);

  // OTP state (6 digits)
  const [otpDigits, setOtpDigits] = useState(['', '', '', '', '', '']);
  const [maskedEmail, setMaskedEmail] = useState('');
  const [pendingUsername, setPendingUsername] = useState('');
  const [secondsLeft, setSecondsLeft] = useState(OTP_DURATION_SECONDS);
  const otpRefs = useRef([]);

  const [loading, setLoading] = useState(false);
  const [errorMsg, setErrorMsg] = useState('');

  useEffect(() => {
    const nextPortal = defaultPortal === 'DOCTOR' ? 'DOCTOR' : 'PATIENT';
    setPortal(nextPortal);
    setStep('login');
    setErrorMsg('');
  }, [defaultPortal, resetSignal]);

  useEffect(() => {
    if (step !== 'otp') return undefined;
    const timer = setInterval(() => {
      setSecondsLeft((prev) => (prev > 0 ? prev - 1 : 0));
    }, 1000);
    return () => clearInterval(timer);
  }, [step]);

  useEffect(() => {
    if (step === 'otp' && otpRefs.current[0]) {
      otpRefs.current[0].focus();
    }
  }, [step]);

  const formatCountdown = (sec) => {
    const m = Math.floor(sec / 60);
    const s = sec % 60;
    return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
  };

  const handleSwitchPortal = (nextPortal) => {
    setPortal(nextPortal);
    setStep('login');
    setErrorMsg('');
  };

  const handleLoginSubmit = async (e) => {
    e.preventDefault();
    setErrorMsg('');
    const trimmedId = identifier.trim();
    if (!trimmedId || !password) {
      setErrorMsg('Vui lòng nhập đầy đủ tài khoản và mật khẩu.');
      return;
    }

    setLoading(true);
    try {
      const res = await authApi.login({
        username: trimmedId,
        password,
        portal,
      });

      if (res.data?.requireOtp) {
        setPendingUsername(res.data.username || trimmedId);
        setMaskedEmail(res.data.email || '');
        setOtpDigits(['', '', '', '', '', '']);
        setSecondsLeft(OTP_DURATION_SECONDS);
        setStep('otp');
        showToast?.(res.message || 'Mã OTP 6 số đã được gửi tới email của bạn.');
        return;
      }

      const resolvedRole = res.data?.roles?.[0] || 'ROLE_USER';
      onLoginSuccess(res.data?.username || trimmedId, resolvedRole);
    } catch (err) {
      setErrorMsg(err.message || 'Thông tin đăng nhập không hợp lệ.');
    } finally {
      setLoading(false);
    }
  };

  const handleOtpChange = (index, value) => {
    const clean = value.replace(/\D/g, '');
    if (!clean) {
      const next = [...otpDigits];
      next[index] = '';
      setOtpDigits(next);
      return;
    }

    if (clean.length > 1) {
      const chars = clean.slice(0, 6).split('');
      const next = ['', '', '', '', '', ''];
      chars.forEach((ch, idx) => {
        next[idx] = ch;
      });
      setOtpDigits(next);
      const focusIdx = Math.min(chars.length, 5);
      otpRefs.current[focusIdx]?.focus();
      return;
    }

    const next = [...otpDigits];
    next[index] = clean;
    setOtpDigits(next);
    if (index < 5) {
      otpRefs.current[index + 1]?.focus();
    }
  };

  const handleOtpKeyDown = (index, e) => {
    if (e.key === 'Backspace' && !otpDigits[index] && index > 0) {
      otpRefs.current[index - 1]?.focus();
    } else if (e.key === 'ArrowLeft' && index > 0) {
      otpRefs.current[index - 1]?.focus();
    } else if (e.key === 'ArrowRight' && index < 5) {
      otpRefs.current[index + 1]?.focus();
    }
  };

  const handleVerifyOtp = async (e) => {
    e.preventDefault();
    setErrorMsg('');
    const otpCode = otpDigits.join('');
    if (otpCode.length !== 6) {
      setErrorMsg('Vui lòng nhập đầy đủ 6 chữ số OTP.');
      return;
    }
    if (secondsLeft === 0) {
      setErrorMsg('Mã OTP đã hết hạn. Vui lòng bấm gửi lại mã mới.');
      return;
    }

    setLoading(true);
    try {
      const targetUser = pendingUsername || identifier.trim();
      const res = await authApi.verifyLoginOtp({
        username: targetUser,
        email: targetUser,
        otp: Number(otpCode),
      });

      const resolvedRole = res.data?.roles?.[0] || 'ROLE_USER';
      showToast?.('Xác thực OTP thành công.');
      onLoginSuccess(res.data?.username || targetUser, resolvedRole);
    } catch (err) {
      setErrorMsg(err.message || 'Mã OTP không chính xác hoặc đã hết hạn.');
    } finally {
      setLoading(false);
    }
  };

  const handleResendOtp = async () => {
    if (loading) return;
    setErrorMsg('');
    setLoading(true);
    try {
      const res = await authApi.login({
        username: pendingUsername || identifier.trim(),
        password,
        portal,
      });
      if (res.data?.email) {
        setMaskedEmail(res.data.email);
      }
      setOtpDigits(['', '', '', '', '', '']);
      setSecondsLeft(OTP_DURATION_SECONDS);
      showToast?.(res.message || 'Đã gửi lại mã OTP mới về email.');
      otpRefs.current[0]?.focus();
    } catch (err) {
      setErrorMsg(err.message || 'Không thể gửi lại mã OTP.');
    } finally {
      setLoading(false);
    }
  };

  const handleRegisterPatient = async (e) => {
    e.preventDefault();
    setErrorMsg('');
    const cleanUsername = regForm.username.trim();
    const cleanPhone = regForm.phone.replace(/[^0-9]/g, '');
    const cleanEmail = regForm.email.trim();

    if (!cleanUsername || !cleanPhone || !regForm.password) {
      setErrorMsg('Vui lòng nhập tên đăng nhập, số điện thoại và mật khẩu.');
      return;
    }
    if (!VN_PHONE_REGEX.test(cleanPhone)) {
      setErrorMsg('Số điện thoại phải gồm 10 số Việt Nam (bắt đầu bằng 03, 05, 07, 08 hoặc 09).');
      return;
    }

    setLoading(true);
    try {
      await userApi.register({
        username: cleanUsername,
        fullName: cleanUsername,
        phone: cleanPhone,
        email: cleanEmail || null,
        password: regForm.password,
        confirmPassword: regForm.password,
      });
      showToast?.('Đăng ký tài khoản bệnh nhân thành công! Vui lòng đăng nhập.');
      setIdentifier(cleanUsername);
      setPassword('');
      setRegForm({
        username: '',
        phone: '',
        email: '',
        password: '',
      });
      setStep('login');
    } catch (err) {
      setErrorMsg(err.message || 'Không thể đăng ký tài khoản.');
    } finally {
      setLoading(false);
    }
  };

  const isDoctorPortal = portal === 'DOCTOR';

  return (
    <section className="home-auth-stage" aria-label="Đăng nhập và Đăng ký">
      <img
        src={hospitalHero}
        alt={HOSPITAL_NAME}
        className="home-auth-bg"
      />
      <div className="home-auth-overlay" aria-hidden="true" />

      <div className="home-auth-center">
        <div className="auth-card">
          {step === 'otp' ? (
            <form onSubmit={handleVerifyOtp} className="otp-panel">
              <div className="otp-icon">
                <KeyRound size={24} />
              </div>
              <h1 className="auth-title">Xác thực OTP</h1>
              <p className="auth-subtitle" style={{ marginBottom: '12px' }}>
                Nhập mã 6 số đã gửi tới{' '}
                <strong>{maskedEmail || 'email của bạn'}</strong>
              </p>

              {errorMsg && (
                <div className="inline-alert inline-alert-error">
                  <AlertCircle size={16} style={{ flexShrink: 0, marginTop: '2px' }} />
                  <span>{errorMsg}</span>
                </div>
              )}

              <div className="otp-grid" role="group" aria-label="Mã OTP 6 số">
                {otpDigits.map((digit, index) => (
                  <input
                    key={index}
                    ref={(el) => {
                      otpRefs.current[index] = el;
                    }}
                    type="text"
                    inputMode="numeric"
                    maxLength={6}
                    value={digit}
                    onChange={(e) => handleOtpChange(index, e.target.value)}
                    onKeyDown={(e) => handleOtpKeyDown(index, e)}
                    className="otp-box"
                    aria-label={`Số thứ ${index + 1}`}
                  />
                ))}
              </div>

              <div className="otp-meta">
                <span>
                  Hết hạn sau: <strong>{formatCountdown(secondsLeft)}</strong>
                </span>
                <button
                  type="button"
                  className="text-link-btn"
                  onClick={handleResendOtp}
                  disabled={loading}
                >
                  Gửi lại OTP
                </button>
              </div>

              <button
                type="submit"
                className="btn btn-primary btn-block"
                disabled={loading}
              >
                {loading ? 'Đang xác thực...' : 'Xác nhận OTP'}
              </button>

              <button
                type="button"
                className="btn btn-ghost btn-block"
                style={{ marginTop: '10px' }}
                onClick={() => {
                  setStep('login');
                  setErrorMsg('');
                }}
              >
                <ArrowLeft size={16} />
                <span>Quay lại đăng nhập</span>
              </button>
            </form>
          ) : (
            <>
              {/* Bộ chuyển cổng riêng biệt: Bệnh nhân vs Dành cho Bác sĩ (Đăng nhập) */}
              <div className="auth-portal-switcher" role="tablist" aria-label="Chọn cổng truy cập">
                <button
                  type="button"
                  role="tab"
                  aria-selected={!isDoctorPortal}
                  className={`auth-portal-btn ${!isDoctorPortal ? 'active' : ''}`}
                  onClick={() => handleSwitchPortal('PATIENT')}
                >
                  <User size={15} />
                  <span>Bệnh nhân</span>
                </button>
                <button
                  type="button"
                  role="tab"
                  aria-selected={isDoctorPortal}
                  className={`auth-portal-btn ${isDoctorPortal ? 'active' : ''}`}
                  onClick={() => handleSwitchPortal('DOCTOR')}
                >
                  <Stethoscope size={15} />
                  <span>Dành cho Bác sĩ (Đăng nhập)</span>
                </button>
              </div>

              {isDoctorPortal ? (
                <>
                  <div style={{ display: 'flex', alignItems: 'center', gap: '8px', marginBottom: '6px' }}>
                    <Stethoscope size={20} color="#0284C7" />
                    <h1 className="auth-title" style={{ margin: 0 }}>
                      Cổng Bác sĩ &amp; Quản trị
                    </h1>
                  </div>
                  <p className="auth-subtitle">
                    Chỉ dành cho tài khoản bác sĩ / quản trị đã được cấp trong hệ thống.
                  </p>

                  {errorMsg && (
                    <div className="inline-alert inline-alert-error" style={{ marginBottom: '14px' }}>
                      <AlertCircle size={16} style={{ flexShrink: 0, marginTop: '2px' }} />
                      <span>{errorMsg}</span>
                    </div>
                  )}

                  <form onSubmit={handleLoginSubmit} className="form-stack">
                    <div className="form-field">
                      <label className="form-label" htmlFor="doctorLoginIdentifier">
                        Tên đăng nhập / SĐT / Email
                      </label>
                      <input
                        id="doctorLoginIdentifier"
                        type="text"
                        className="form-control"
                        value={identifier}
                        onChange={(e) => setIdentifier(e.target.value)}
                        placeholder="Nhập tài khoản hoặc email bác sĩ"
                        autoComplete="username"
                        required
                      />
                    </div>

                    <div className="form-field">
                      <label className="form-label" htmlFor="doctorLoginPassword">
                        Mật khẩu
                      </label>
                      <div className="input-with-action">
                        <input
                          id="doctorLoginPassword"
                          type={showPassword ? 'text' : 'password'}
                          className="form-control"
                          value={password}
                          onChange={(e) => setPassword(e.target.value)}
                          placeholder="Nhập mật khẩu"
                          autoComplete="current-password"
                          required
                        />
                        <button
                          type="button"
                          className="input-icon-btn"
                          onClick={() => setShowPassword((v) => !v)}
                          aria-label={showPassword ? 'Ẩn mật khẩu' : 'Hiện mật khẩu'}
                          title={showPassword ? 'Ẩn mật khẩu' : 'Hiện mật khẩu'}
                        >
                          {showPassword ? <EyeOff size={16} /> : <Eye size={16} />}
                        </button>
                      </div>
                    </div>

                    <button
                      type="submit"
                      className="btn btn-primary btn-block"
                      disabled={loading}
                    >
                      {loading ? 'Đang kiểm tra...' : 'Đăng nhập cổng Bác sĩ'}
                    </button>
                  </form>
                </>
              ) : step === 'register' ? (
                <>
                  <div className="auth-mode-tabs">
                    <button
                      type="button"
                      className="auth-mode-tab"
                      onClick={() => {
                        setStep('login');
                        setErrorMsg('');
                      }}
                    >
                      Đăng nhập
                    </button>
                    <button
                      type="button"
                      className="auth-mode-tab active"
                      onClick={() => setErrorMsg('')}
                    >
                      Đăng ký
                    </button>
                  </div>

                  <div style={{ display: 'flex', alignItems: 'center', gap: '8px', marginBottom: '6px' }}>
                    <UserPlus size={20} color="#0284C7" />
                    <h1 className="auth-title" style={{ margin: 0 }}>
                      Đăng ký Bệnh nhân
                    </h1>
                  </div>
                  <p className="auth-subtitle">
                    Tạo nhanh tài khoản bằng tên đăng nhập và số điện thoại (email không bắt buộc)
                  </p>

                  {errorMsg && (
                    <div className="inline-alert inline-alert-error" style={{ marginBottom: '14px' }}>
                      <AlertCircle size={16} style={{ flexShrink: 0, marginTop: '2px' }} />
                      <span>{errorMsg}</span>
                    </div>
                  )}

                  <form onSubmit={handleRegisterPatient} className="form-stack">
                    <div className="form-field">
                      <label className="form-label" htmlFor="regUsername">
                        Tên đăng nhập *
                      </label>
                      <input
                        id="regUsername"
                        type="text"
                        className="form-control"
                        value={regForm.username}
                        onChange={(e) => setRegForm({ ...regForm, username: e.target.value })}
                        placeholder="benhnhan_an"
                        autoComplete="username"
                        required
                      />
                    </div>

                    <div className="form-field">
                      <label className="form-label" htmlFor="regPhone">
                        Số điện thoại *
                      </label>
                      <input
                        id="regPhone"
                        type="tel"
                        className="form-control"
                        value={regForm.phone}
                        onChange={(e) => setRegForm({ ...regForm, phone: e.target.value })}
                        placeholder="0912345678"
                        autoComplete="tel"
                        required
                      />
                    </div>

                    <div className="form-field">
                      <label className="form-label" htmlFor="regEmail">
                        Email (không bắt buộc)
                      </label>
                      <input
                        id="regEmail"
                        type="email"
                        className="form-control"
                        value={regForm.email}
                        onChange={(e) => setRegForm({ ...regForm, email: e.target.value })}
                        placeholder="Để trống nếu chưa có email"
                        autoComplete="email"
                      />
                    </div>

                    <div className="form-field">
                      <label className="form-label" htmlFor="regPassword">
                        Mật khẩu *
                      </label>
                      <div className="input-with-action">
                        <input
                          id="regPassword"
                          type={showRegPassword ? 'text' : 'password'}
                          className="form-control"
                          value={regForm.password}
                          onChange={(e) => setRegForm({ ...regForm, password: e.target.value })}
                          placeholder="Nhập mật khẩu"
                          autoComplete="new-password"
                          required
                        />
                        <button
                          type="button"
                          className="input-icon-btn"
                          onClick={() => setShowRegPassword((v) => !v)}
                          aria-label={showRegPassword ? 'Ẩn mật khẩu' : 'Hiện mật khẩu'}
                          title={showRegPassword ? 'Ẩn mật khẩu' : 'Hiện mật khẩu'}
                        >
                          {showRegPassword ? <EyeOff size={16} /> : <Eye size={16} />}
                        </button>
                      </div>
                    </div>

                    <button type="submit" className="btn btn-primary btn-block" disabled={loading}>
                      {loading ? 'Đang tạo tài khoản...' : 'Đăng ký tài khoản'}
                    </button>
                  </form>
                </>
              ) : (
                <>
                  <div className="auth-mode-tabs">
                    <button
                      type="button"
                      className="auth-mode-tab active"
                      onClick={() => setErrorMsg('')}
                    >
                      Đăng nhập
                    </button>
                    <button
                      type="button"
                      className="auth-mode-tab"
                      onClick={() => {
                        setStep('register');
                        setErrorMsg('');
                      }}
                    >
                      Đăng ký
                    </button>
                  </div>

                  <div style={{ display: 'flex', alignItems: 'center', gap: '8px', marginBottom: '6px' }}>
                    <User size={20} color="#0284C7" />
                    <h1 className="auth-title" style={{ margin: 0 }}>
                      Đăng nhập Bệnh nhân
                    </h1>
                  </div>
                  <p className="auth-subtitle">
                    Quản lý lịch hẹn, hồ sơ sức khỏe và đặt lịch khám nhanh chóng
                  </p>

                  {errorMsg && (
                    <div className="inline-alert inline-alert-error" style={{ marginBottom: '14px' }}>
                      <AlertCircle size={16} style={{ flexShrink: 0, marginTop: '2px' }} />
                      <span>{errorMsg}</span>
                    </div>
                  )}

                  <form onSubmit={handleLoginSubmit} className="form-stack">
                    <div className="form-field">
                      <label className="form-label" htmlFor="loginIdentifier">
                        Tên đăng nhập / Số điện thoại / Email
                      </label>
                      <input
                        id="loginIdentifier"
                        type="text"
                        className="form-control"
                        value={identifier}
                        onChange={(e) => setIdentifier(e.target.value)}
                        placeholder="Nhập tên đăng nhập, SĐT hoặc email"
                        autoComplete="username"
                        required
                      />
                    </div>

                    <div className="form-field">
                      <label className="form-label" htmlFor="loginPassword">
                        Mật khẩu
                      </label>
                      <div className="input-with-action">
                        <input
                          id="loginPassword"
                          type={showPassword ? 'text' : 'password'}
                          className="form-control"
                          value={password}
                          onChange={(e) => setPassword(e.target.value)}
                          placeholder="Nhập mật khẩu"
                          autoComplete="current-password"
                          required
                        />
                        <button
                          type="button"
                          className="input-icon-btn"
                          onClick={() => setShowPassword((v) => !v)}
                          aria-label={showPassword ? 'Ẩn mật khẩu' : 'Hiện mật khẩu'}
                          title={showPassword ? 'Ẩn mật khẩu' : 'Hiện mật khẩu'}
                        >
                          {showPassword ? <EyeOff size={16} /> : <Eye size={16} />}
                        </button>
                      </div>
                    </div>

                    <button
                      type="submit"
                      className="btn btn-primary btn-block"
                      disabled={loading}
                    >
                      {loading ? 'Đang kiểm tra...' : 'Đăng nhập'}
                    </button>
                  </form>
                </>
              )}

              {onBack && (
                <button
                  type="button"
                  className="btn btn-ghost btn-block"
                  style={{ marginTop: '12px' }}
                  onClick={onBack}
                >
                  <ArrowLeft size={16} />
                  <span>Quay lại đặt lịch khám</span>
                </button>
              )}
            </>
          )}
        </div>
      </div>
    </section>
  );
}
