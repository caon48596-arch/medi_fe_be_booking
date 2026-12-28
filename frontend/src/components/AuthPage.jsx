import React, { useState, useEffect, useRef } from 'react';
import {
  AlertCircle,
  ArrowLeft,
  CheckCircle2,
  Eye,
  EyeOff,
  KeyRound,
  Mail,
  Stethoscope,
} from 'lucide-react';
import hospitalHero from '../assets/hospital-hero.jpg';
import { HOSPITAL_NAME } from './Navbar';
import { authApi } from '../services/api';

const OTP_DURATION_SECONDS = 300; // 5 phút
const OTP_COOLDOWN_SECONDS = 60;

export default function AuthPage({
  onLoginSuccess,
  showToast,
  resetSignal = 0,
}) {
  const [mode, setMode] = useState('login'); // 'login' | 'register' | 'reset'
  const [step, setStep] = useState('form'); // 'form' | 'otp' (only for login 2FA)

  // Login state
  const [identifier, setIdentifier] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);

  // Login OTP state (6 digits)
  const [otpDigits, setOtpDigits] = useState(['', '', '', '', '', '']);
  const [maskedEmail, setMaskedEmail] = useState('');
  const [pendingUsername, setPendingUsername] = useState('');
  const [secondsLeft, setSecondsLeft] = useState(OTP_DURATION_SECONDS);
  const otpRefs = useRef([]);

  // Doctor register state (chuyên khoa do Admin gán sau)
  const [regForm, setRegForm] = useState({
    email: '',
    fullName: '',
    password: '',
    otp: '',
  });
  const [showRegPassword, setShowRegPassword] = useState(false);
  const [regCooldown, setRegCooldown] = useState(0);
  const [regOtpSent, setRegOtpSent] = useState(false);

  // Doctor password reset state
  const [resetForm, setResetForm] = useState({
    email: '',
    otp: '',
    newPassword: '',
  });
  const [showResetPassword, setShowResetPassword] = useState(false);
  const [resetCooldown, setResetCooldown] = useState(0);
  const [resetOtpSent, setResetOtpSent] = useState(false);

  const [loading, setLoading] = useState(false);
  const [sendingOtp, setSendingOtp] = useState(false);
  const [errorMsg, setErrorMsg] = useState('');
  const [infoMsg, setInfoMsg] = useState('');

  useEffect(() => {
    setMode('login');
    setStep('form');
    setErrorMsg('');
    setInfoMsg('');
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

  useEffect(() => {
    if (regCooldown <= 0) return undefined;
    const timer = setInterval(() => {
      setRegCooldown((prev) => (prev > 0 ? prev - 1 : 0));
    }, 1000);
    return () => clearInterval(timer);
  }, [regCooldown]);

  useEffect(() => {
    if (resetCooldown <= 0) return undefined;
    const timer = setInterval(() => {
      setResetCooldown((prev) => (prev > 0 ? prev - 1 : 0));
    }, 1000);
    return () => clearInterval(timer);
  }, [resetCooldown]);

  const formatCountdown = (sec) => {
    const m = Math.floor(sec / 60);
    const s = sec % 60;
    return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
  };

  const switchMode = (nextMode) => {
    setMode(nextMode);
    setStep('form');
    setErrorMsg('');
    setInfoMsg('');
  };

  const handleLoginSubmit = async (e) => {
    e.preventDefault();
    setErrorMsg('');
    setInfoMsg('');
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
        portal: 'DOCTOR',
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

      const resolvedRole = res.data?.roles?.[0] || 'ROLE_DOCTOR';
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
      otpRefs.current[Math.min(chars.length, 5)]?.focus();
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
    }
  };

  const handleVerifyLoginOtp = async (e) => {
    e.preventDefault();
    setErrorMsg('');
    const code = otpDigits.join('');
    if (code.length !== 6) {
      setErrorMsg('Vui lòng nhập đầy đủ mã OTP gồm 6 chữ số.');
      return;
    }

    setLoading(true);
    try {
      const res = await authApi.verifyLoginOtp({
        username: pendingUsername || identifier.trim(),
        otp: Number(code),
      });
      const resolvedRole = res.data?.roles?.[0] || 'ROLE_DOCTOR';
      showToast?.('Xác thực thành công! Chào mừng trở lại.');
      onLoginSuccess(res.data?.username || pendingUsername, resolvedRole);
    } catch (err) {
      setErrorMsg(err.message || 'Mã OTP không đúng hoặc đã hết hạn.');
    } finally {
      setLoading(false);
    }
  };

  const handleResendLoginOtp = async () => {
    setErrorMsg('');
    setLoading(true);
    try {
      const res = await authApi.login({
        username: pendingUsername || identifier.trim(),
        password,
        portal: 'DOCTOR',
      });
      setOtpDigits(['', '', '', '', '', '']);
      setSecondsLeft(OTP_DURATION_SECONDS);
      showToast?.(res.message || 'Đã gửi lại mã OTP mới tới email.');
    } catch (err) {
      setErrorMsg(err.message || 'Không thể gửi lại mã OTP.');
    } finally {
      setLoading(false);
    }
  };

  const handleSendRegisterOtp = async () => {
    setErrorMsg('');
    setInfoMsg('');
    const email = regForm.email.trim();
    if (!email || !email.includes('@')) {
      setErrorMsg('Vui lòng nhập địa chỉ email bác sĩ hợp lệ trước khi gửi OTP.');
      return;
    }
    setSendingOtp(true);
    try {
      const res = await authApi.sendDoctorRegisterOtp(email);
      setRegOtpSent(true);
      setRegCooldown(res.data?.cooldownSeconds || OTP_COOLDOWN_SECONDS);
      setInfoMsg(res.message || 'Mã OTP 6 số đã được gửi về email.');
      showToast?.('Đã gửi mã OTP xác thực đăng ký.');
    } catch (err) {
      setErrorMsg(err.message || 'Không thể gửi mã OTP đăng ký.');
    } finally {
      setSendingOtp(false);
    }
  };

  const handleDoctorRegisterSubmit = async (e) => {
    e.preventDefault();
    setErrorMsg('');
    setInfoMsg('');
    if (!regForm.email.trim() || !regForm.fullName.trim() || !regForm.password) {
      setErrorMsg('Vui lòng nhập đầy đủ Email, Họ tên và Mật khẩu.');
      return;
    }
    if (regForm.password.length < 6) {
      setErrorMsg('Mật khẩu phải có ít nhất 6 ký tự.');
      return;
    }
    if (!/^\d{6}$/.test(regForm.otp.trim())) {
      setErrorMsg('Vui lòng nhập đúng mã OTP gồm 6 chữ số từ email.');
      return;
    }

    setLoading(true);
    try {
      const res = await authApi.registerDoctorWithOtp({
        email: regForm.email.trim(),
        fullName: regForm.fullName.trim(),
        password: regForm.password,
        otp: regForm.otp.trim(),
      });
      const registeredEmail = res.data?.email || regForm.email.trim();
      showToast?.(res.message || 'Đăng ký Bác sĩ thành công!');
      setIdentifier(registeredEmail);
      setPassword('');
      setRegForm({ email: '', fullName: '', password: '', otp: '' });
      setRegOtpSent(false);
      switchMode('login');
      setInfoMsg(`Đăng ký thành công (${registeredEmail}). Vui lòng đăng nhập.`);
    } catch (err) {
      setErrorMsg(err.message || 'Không thể hoàn tất đăng ký Bác sĩ.');
    } finally {
      setLoading(false);
    }
  };

  const handleSendResetOtp = async () => {
    setErrorMsg('');
    setInfoMsg('');
    const email = resetForm.email.trim();
    if (!email || !email.includes('@')) {
      setErrorMsg('Vui lòng nhập đúng email tài khoản Bác sĩ.');
      return;
    }
    setSendingOtp(true);
    try {
      const res = await authApi.sendDoctorResetOtp(email);
      setResetOtpSent(true);
      setResetCooldown(res.data?.cooldownSeconds || OTP_COOLDOWN_SECONDS);
      setInfoMsg(res.message || 'Mã OTP đặt lại mật khẩu đã được gửi về email.');
      showToast?.('Đã gửi mã OTP đặt lại mật khẩu.');
    } catch (err) {
      setErrorMsg(err.message || 'Không thể gửi mã OTP đặt lại mật khẩu.');
    } finally {
      setSendingOtp(false);
    }
  };

  const handleDoctorResetSubmit = async (e) => {
    e.preventDefault();
    setErrorMsg('');
    setInfoMsg('');
    if (!/^\d{6}$/.test(resetForm.otp.trim())) {
      setErrorMsg('Vui lòng nhập đúng mã OTP 6 chữ số từ email.');
      return;
    }
    if (!resetForm.newPassword || resetForm.newPassword.length < 6) {
      setErrorMsg('Mật khẩu mới phải có ít nhất 6 ký tự.');
      return;
    }

    setLoading(true);
    try {
      const res = await authApi.resetDoctorPassword({
        email: resetForm.email.trim(),
        otp: resetForm.otp.trim(),
        newPassword: resetForm.newPassword,
      });
      const resetEmail = resetForm.email.trim();
      showToast?.(res.message || 'Đặt lại mật khẩu thành công!');
      setIdentifier(resetEmail);
      setPassword('');
      setResetForm({ email: '', otp: '', newPassword: '' });
      setResetOtpSent(false);
      switchMode('login');
      setInfoMsg('Đặt lại mật khẩu thành công. Vui lòng đăng nhập bằng mật khẩu mới.');
    } catch (err) {
      setErrorMsg(err.message || 'Không thể đặt lại mật khẩu.');
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="home-auth-stage">
      <img
        src={hospitalHero}
        alt={`Không gian ${HOSPITAL_NAME}`}
        className="home-auth-bg"
      />
      <div className="home-auth-overlay" aria-hidden="true" />

      <div className="home-auth-center">
        <div className="auth-card auth-card--doctor">
          {mode === 'login' && step === 'otp' ? (
            <form onSubmit={handleVerifyLoginOtp} className="otp-panel">
              <div className="otp-icon" aria-hidden="true">
                <KeyRound size={22} />
              </div>
              <h1 className="auth-title">Xác thực mã OTP</h1>
              <p className="auth-subtitle" style={{ marginBottom: '8px' }}>
                Nhập mã 6 số đã gửi tới email <strong>{maskedEmail || 'đã đăng ký'}</strong>
              </p>

              {errorMsg && (
                <div className="inline-alert inline-alert-error">
                  <AlertCircle size={16} style={{ flexShrink: 0, marginTop: '2px' }} />
                  <span>{errorMsg}</span>
                </div>
              )}

              <div className="otp-grid" role="group" aria-label="Mã OTP 6 chữ số">
                {otpDigits.map((digit, idx) => (
                  <input
                    key={idx}
                    ref={(el) => {
                      otpRefs.current[idx] = el;
                    }}
                    type="text"
                    inputMode="numeric"
                    maxLength={6}
                    className="otp-box"
                    value={digit}
                    onChange={(e) => handleOtpChange(idx, e.target.value)}
                    onKeyDown={(e) => handleOtpKeyDown(idx, e)}
                    aria-label={`Số thứ ${idx + 1}`}
                  />
                ))}
              </div>

              <div className="otp-meta">
                <span>
                  Hiệu lực: <strong>{formatCountdown(secondsLeft)}</strong>
                </span>
                <button
                  type="button"
                  className="text-link-btn"
                  onClick={handleResendLoginOtp}
                  disabled={loading || secondsLeft > 240}
                >
                  Gửi lại mã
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
                onClick={() => {
                  setStep('form');
                  setErrorMsg('');
                }}
              >
                <ArrowLeft size={16} />
                <span>Quay lại đăng nhập</span>
              </button>
            </form>
          ) : (
            <>
              <div className="doctor-auth-heading">
                <Stethoscope size={22} color="#244d54" aria-hidden="true" />
                <h1 className="auth-title" style={{ margin: 0 }}>
                  Cổng Bác sĩ &amp; Quản trị
                </h1>
              </div>

              {mode !== 'reset' && (
                <div className="doctor-auth-tabs" role="tablist" aria-label="Tác vụ Cổng Bác sĩ">
                  <button
                    type="button"
                    role="tab"
                    aria-selected={mode === 'login'}
                    className={`doctor-auth-tab ${mode === 'login' ? 'is-active' : ''}`}
                    onClick={() => switchMode('login')}
                  >
                    Đăng nhập
                  </button>
                  <button
                    type="button"
                    role="tab"
                    aria-selected={mode === 'register'}
                    className={`doctor-auth-tab ${mode === 'register' ? 'is-active' : ''}`}
                    onClick={() => switchMode('register')}
                  >
                    Đăng ký Bác sĩ
                  </button>
                </div>
              )}

              {errorMsg && (
                <div className="inline-alert inline-alert-error" style={{ marginBottom: '12px' }}>
                  <AlertCircle size={16} style={{ flexShrink: 0, marginTop: '2px' }} />
                  <span>{errorMsg}</span>
                </div>
              )}

              {infoMsg && (
                <div className="inline-alert inline-alert-info" style={{ marginBottom: '12px' }}>
                  <CheckCircle2 size={16} style={{ flexShrink: 0, marginTop: '2px' }} />
                  <span>{infoMsg}</span>
                </div>
              )}

              {mode === 'login' && (
                <form onSubmit={handleLoginSubmit} className="form-stack">
                  <div className="form-field">
                    <label className="form-label" htmlFor="doctorLoginIdentifier">
                      Gmail / Tên đăng nhập
                    </label>
                    <input
                      id="doctorLoginIdentifier"
                      type="text"
                      className="form-control"
                      value={identifier}
                      onChange={(e) => setIdentifier(e.target.value)}
                      placeholder="Ví dụ: bs.minh@gmail.com"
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
                      >
                        {showPassword ? <EyeOff size={16} /> : <Eye size={16} />}
                      </button>
                    </div>
                  </div>

                  <div className="auth-forgot-row">
                    <button
                      type="button"
                      className="text-link-btn auth-forgot-link"
                      onClick={() => switchMode('reset')}
                    >
                      Quên mật khẩu?
                    </button>
                  </div>

                  <button
                    type="submit"
                    className="btn btn-primary btn-block"
                    disabled={loading}
                  >
                    {loading ? 'Đang kiểm tra...' : 'Đăng nhập'}
                  </button>
                </form>
              )}

              {mode === 'register' && (
                <form onSubmit={handleDoctorRegisterSubmit} className="form-stack">
                  <div className="form-field">
                    <label className="form-label" htmlFor="docRegEmail">
                      Email bác sĩ (Gmail) *
                    </label>
                    <div className="otp-send-row">
                      <input
                        id="docRegEmail"
                        type="email"
                        className="form-control"
                        value={regForm.email}
                        onChange={(e) => setRegForm((p) => ({ ...p, email: e.target.value }))}
                        placeholder="bacsi@gmail.com"
                        required
                      />
                      <button
                        type="button"
                        className="btn btn-outline-primary otp-send-btn"
                        disabled={sendingOtp || regCooldown > 0}
                        onClick={handleSendRegisterOtp}
                      >
                        <Mail size={15} aria-hidden="true" />
                        <span>
                          {regCooldown > 0
                            ? `${regCooldown}s`
                            : sendingOtp
                            ? 'Đang gửi...'
                            : 'Gửi mã OTP'}
                        </span>
                      </button>
                    </div>
                  </div>

                  <div className="form-field">
                    <label className="form-label" htmlFor="docRegName">
                      Họ tên Bác sĩ *
                    </label>
                    <input
                      id="docRegName"
                      type="text"
                      className="form-control"
                      value={regForm.fullName}
                      onChange={(e) => setRegForm((p) => ({ ...p, fullName: e.target.value }))}
                      placeholder="BS. Nguyễn Văn An"
                      required
                    />
                  </div>

                  <div className="form-field">
                    <label className="form-label" htmlFor="docRegPassword">
                      Mật khẩu (tối thiểu 6 ký tự) *
                    </label>
                    <div className="input-with-action">
                      <input
                        id="docRegPassword"
                        type={showRegPassword ? 'text' : 'password'}
                        className="form-control"
                        value={regForm.password}
                        onChange={(e) => setRegForm((p) => ({ ...p, password: e.target.value }))}
                        placeholder="Nhập mật khẩu"
                        minLength={6}
                        required
                      />
                      <button
                        type="button"
                        className="input-icon-btn"
                        onClick={() => setShowRegPassword((v) => !v)}
                        aria-label={showRegPassword ? 'Ẩn mật khẩu' : 'Hiện mật khẩu'}
                      >
                        {showRegPassword ? <EyeOff size={16} /> : <Eye size={16} />}
                      </button>
                    </div>
                  </div>

                  <div className="form-field">
                    <label className="form-label" htmlFor="docRegOtp">
                      Mã OTP 6 số từ Email *
                    </label>
                    <input
                      id="docRegOtp"
                      type="text"
                      inputMode="numeric"
                      maxLength={6}
                      className="form-control"
                      value={regForm.otp}
                      onChange={(e) =>
                        setRegForm((p) => ({ ...p, otp: e.target.value.replace(/\D/g, '') }))
                      }
                      placeholder={regOtpSent ? 'Nhập 6 chữ số trong hộp thư' : 'Bấm "Gửi mã OTP" ở trên'}
                      required
                    />
                  </div>

                  <button
                    type="submit"
                    className="btn btn-primary btn-block"
                    disabled={loading}
                  >
                    {loading ? 'Đang đăng ký...' : 'Hoàn tất đăng ký Bác sĩ'}
                  </button>
                </form>
              )}

              {mode === 'reset' && (
                <form onSubmit={handleDoctorResetSubmit} className="form-stack">
                  <div className="form-field">
                    <label className="form-label" htmlFor="docResetEmail">
                      Email tài khoản Bác sĩ *
                    </label>
                    <div className="otp-send-row">
                      <input
                        id="docResetEmail"
                        type="email"
                        className="form-control"
                        value={resetForm.email}
                        onChange={(e) => setResetForm((p) => ({ ...p, email: e.target.value }))}
                        placeholder="Ví dụ: bs.minh@gmail.com"
                        required
                      />
                      <button
                        type="button"
                        className="btn btn-outline-primary otp-send-btn"
                        disabled={sendingOtp || resetCooldown > 0}
                        onClick={handleSendResetOtp}
                      >
                        <Mail size={15} aria-hidden="true" />
                        <span>
                          {resetCooldown > 0
                            ? `${resetCooldown}s`
                            : sendingOtp
                            ? 'Đang gửi...'
                            : 'Gửi mã OTP'}
                        </span>
                      </button>
                    </div>
                  </div>

                  <div className="form-field">
                    <label className="form-label" htmlFor="docResetOtp">
                      Mã OTP 6 số từ Email *
                    </label>
                    <input
                      id="docResetOtp"
                      type="text"
                      inputMode="numeric"
                      maxLength={6}
                      className="form-control"
                      value={resetForm.otp}
                      onChange={(e) =>
                        setResetForm((p) => ({ ...p, otp: e.target.value.replace(/\D/g, '') }))
                      }
                      placeholder={resetOtpSent ? 'Nhập 6 chữ số trong hộp thư' : 'Bấm "Gửi mã OTP" ở trên'}
                      required
                    />
                  </div>

                  <div className="form-field">
                    <label className="form-label" htmlFor="docResetPassword">
                      Mật khẩu mới (tối thiểu 6 ký tự) *
                    </label>
                    <div className="input-with-action">
                      <input
                        id="docResetPassword"
                        type={showResetPassword ? 'text' : 'password'}
                        className="form-control"
                        value={resetForm.newPassword}
                        onChange={(e) =>
                          setResetForm((p) => ({ ...p, newPassword: e.target.value }))
                        }
                        placeholder="Nhập mật khẩu mới"
                        minLength={6}
                        required
                      />
                      <button
                        type="button"
                        className="input-icon-btn"
                        onClick={() => setShowResetPassword((v) => !v)}
                        aria-label={showResetPassword ? 'Ẩn mật khẩu' : 'Hiện mật khẩu'}
                      >
                        {showResetPassword ? <EyeOff size={16} /> : <Eye size={16} />}
                      </button>
                    </div>
                  </div>

                  <button
                    type="submit"
                    className="btn btn-primary btn-block"
                    disabled={loading}
                  >
                    {loading ? 'Đang cập nhật...' : 'Đặt lại mật khẩu'}
                  </button>

                  <button
                    type="button"
                    className="btn btn-ghost btn-block"
                    onClick={() => switchMode('login')}
                  >
                    <ArrowLeft size={16} />
                    <span>Quay lại đăng nhập</span>
                  </button>
                </form>
              )}
            </>
          )}
        </div>
      </div>
    </div>
  );
}
