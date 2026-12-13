import React, { useState, useEffect, useRef } from 'react';
import { AlertCircle, ArrowLeft, Eye, EyeOff, KeyRound, Stethoscope, UserPlus } from 'lucide-react';
import hospitalHero from '../assets/hospital-hero.jpg';
import { HOSPITAL_NAME } from './Navbar';
import { authApi, userApi } from '../services/api';

const OTP_DURATION_SECONDS = 300; // 5 phút

export default function AuthPage({
  onLoginSuccess,
  onBack,
  showToast,
  resetSignal = 0,
}) {
  const [step, setStep] = useState('login'); // 'login' | 'register' | 'otp'
  const [identifier, setIdentifier] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);

  // Register parent state
  const [regForm, setRegForm] = useState({
    username: '',
    fullName: '',
    phone: '',
    email: '',
    password: '',
    confirmPassword: '',
  });

  // OTP state (6 digits)
  const [otpDigits, setOtpDigits] = useState(['', '', '', '', '', '']);
  const [maskedEmail, setMaskedEmail] = useState('');
  const [pendingUsername, setPendingUsername] = useState('');
  const [serverOtp, setServerOtp] = useState(null);
  const [secondsLeft, setSecondsLeft] = useState(OTP_DURATION_SECONDS);
  const otpRefs = useRef([]);

  const [loading, setLoading] = useState(false);
  const [errorMsg, setErrorMsg] = useState('');

  useEffect(() => {
    if (resetSignal > 0) {
      setStep('login');
      setErrorMsg('');
    }
  }, [resetSignal]);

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
      const res = await authApi.login({ username: trimmedId, password });

      if (res.data?.requireOtp) {
        setPendingUsername(res.data.username || trimmedId);
        setMaskedEmail(res.data.email || '');
        setServerOtp(res.data?.otp ? String(res.data.otp) : null);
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

  const handleFillServerOtp = () => {
    if (!serverOtp) return;
    const chars = String(serverOtp).replace(/\D/g, '').slice(0, 6).split('');
    if (chars.length === 6) {
      setOtpDigits(chars);
      setErrorMsg('');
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
      });
      if (res.data?.email) {
        setMaskedEmail(res.data.email);
      }
      setServerOtp(res.data?.otp ? String(res.data.otp) : null);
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

  const handleRegisterParent = async (e) => {
    e.preventDefault();
    setErrorMsg('');
    if (!regForm.username.trim() || !regForm.email.trim() || !regForm.password) {
      setErrorMsg('Vui lòng nhập đầy đủ tên đăng nhập, email và mật khẩu.');
      return;
    }
    if (regForm.password !== regForm.confirmPassword) {
      setErrorMsg('Mật khẩu xác nhận không khớp.');
      return;
    }
    setLoading(true);
    try {
      await userApi.register({
        username: regForm.username.trim(),
        fullName: regForm.fullName.trim() || regForm.username.trim(),
        phone: regForm.phone.trim(),
        email: regForm.email.trim(),
        password: regForm.password,
        confirmPassword: regForm.confirmPassword,
      });
      showToast?.('Đăng ký tài khoản phụ huynh thành công! Vui lòng đăng nhập.');
      setIdentifier(regForm.username.trim());
      setPassword('');
      setRegForm({
        username: '',
        fullName: '',
        phone: '',
        email: '',
        password: '',
        confirmPassword: '',
      });
      setStep('login');
    } catch (err) {
      setErrorMsg(err.message || 'Không thể đăng ký tài khoản.');
    } finally {
      setLoading(false);
    }
  };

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

              {serverOtp && (
                <div className="inline-alert inline-alert-info">
                  <span>
                    Mã OTP: <strong>{serverOtp}</strong>
                  </span>
                  <button
                    type="button"
                    className="btn btn-secondary btn-sm"
                    onClick={handleFillServerOtp}
                    style={{ marginLeft: 'auto', padding: '4px 10px', fontSize: '0.78rem' }}
                  >
                    Điền nhanh
                  </button>
                </div>
              )}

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
                  Đăng ký phụ huynh
                </button>
              </div>

              <div style={{ display: 'flex', alignItems: 'center', gap: '8px', marginBottom: '6px' }}>
                <UserPlus size={20} color="#0284C7" />
                <h1 className="auth-title" style={{ margin: 0 }}>
                  Đăng ký Phụ huynh
                </h1>
              </div>
              <p className="auth-subtitle">
                Tạo tài khoản để quản lý hồ sơ bé và đặt lịch nhanh hơn
              </p>

              {errorMsg && (
                <div className="inline-alert inline-alert-error" style={{ marginBottom: '14px' }}>
                  <AlertCircle size={16} style={{ flexShrink: 0, marginTop: '2px' }} />
                  <span>{errorMsg}</span>
                </div>
              )}

              <form onSubmit={handleRegisterParent} className="form-stack">
                <div className="form-field">
                  <label className="form-label" htmlFor="regUsername">Tên đăng nhập *</label>
                  <input
                    id="regUsername"
                    type="text"
                    className="form-control"
                    value={regForm.username}
                    onChange={(e) => setRegForm({ ...regForm, username: e.target.value })}
                    placeholder="phuhuynh_an"
                    required
                  />
                </div>
                <div className="form-field">
                  <label className="form-label" htmlFor="regFullName">Họ tên phụ huynh *</label>
                  <input
                    id="regFullName"
                    type="text"
                    className="form-control"
                    value={regForm.fullName}
                    onChange={(e) => setRegForm({ ...regForm, fullName: e.target.value })}
                    placeholder="Nguyễn Thị Lan"
                    required
                  />
                </div>
                <div className="form-grid-2">
                  <div className="form-field">
                    <label className="form-label" htmlFor="regPhone">Số điện thoại</label>
                    <input
                      id="regPhone"
                      type="tel"
                      className="form-control"
                      value={regForm.phone}
                      onChange={(e) => setRegForm({ ...regForm, phone: e.target.value })}
                      placeholder="0912345678"
                    />
                  </div>
                  <div className="form-field">
                    <label className="form-label" htmlFor="regEmail">Email *</label>
                    <input
                      id="regEmail"
                      type="email"
                      className="form-control"
                      value={regForm.email}
                      onChange={(e) => setRegForm({ ...regForm, email: e.target.value })}
                      placeholder="phuhuynh@example.com"
                      required
                    />
                  </div>
                </div>
                <div className="form-grid-2">
                  <div className="form-field">
                    <label className="form-label" htmlFor="regPassword">Mật khẩu *</label>
                    <input
                      id="regPassword"
                      type="password"
                      className="form-control"
                      value={regForm.password}
                      onChange={(e) => setRegForm({ ...regForm, password: e.target.value })}
                      required
                    />
                  </div>
                  <div className="form-field">
                    <label className="form-label" htmlFor="regConfirmPassword">Xác nhận mật khẩu *</label>
                    <input
                      id="regConfirmPassword"
                      type="password"
                      className="form-control"
                      value={regForm.confirmPassword}
                      onChange={(e) => setRegForm({ ...regForm, confirmPassword: e.target.value })}
                      required
                    />
                  </div>
                </div>
                <button type="submit" className="btn btn-primary btn-block" disabled={loading}>
                  {loading ? 'Đang tạo tài khoản...' : 'Tạo tài khoản phụ huynh'}
                </button>
              </form>

              {onBack && (
                <button
                  type="button"
                  className="btn btn-ghost btn-block"
                  style={{ marginTop: '12px' }}
                  onClick={onBack}
                >
                  <ArrowLeft size={16} />
                  <span>Quay lại đặt lịch không cần đăng nhập</span>
                </button>
              )}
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
                  Đăng ký phụ huynh
                </button>
              </div>

              <div style={{ display: 'flex', alignItems: 'center', gap: '8px', marginBottom: '6px' }}>
                <Stethoscope size={20} color="#0284C7" />
                <h1 className="auth-title" style={{ margin: 0 }}>
                  Đăng nhập hệ thống
                </h1>
              </div>
              <p className="auth-subtitle">
                Dành cho Phụ huynh / Bệnh nhân, Bác sĩ và Quản trị viên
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
                    Tài khoản / Email
                  </label>
                  <input
                    id="loginIdentifier"
                    type="text"
                    className="form-control"
                    value={identifier}
                    onChange={(e) => setIdentifier(e.target.value)}
                    placeholder="Nhập tài khoản hoặc email"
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
