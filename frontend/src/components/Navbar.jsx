import React from 'react';
import { Cross, LogIn, LogOut, User } from 'lucide-react';

export const HOSPITAL_NAME = 'Phòng khám Đa khoa An Tâm';

const getMobileScreenTitle = (currentView, currentRole, doctorMobileTab, adminActiveTab) => {
  if (currentView === 'auth') return 'Đăng nhập / Đăng ký';
  if (currentRole === 'ROLE_DOCTOR') {
    if (doctorMobileTab === 'slots') return 'Quản lý khung giờ';
    if (doctorMobileTab === 'exam' || doctorMobileTab === 'rx') return 'Bàn khám HIS';
    return 'Hàng đợi khám';
  }
  if (currentRole === 'ROLE_ADMIN') {
    if (adminActiveTab === 'appointments') return 'Quản lý lịch hẹn';
    if (adminActiveTab === 'doctors') return 'Quản lý bác sĩ';
    if (adminActiveTab === 'patients') return 'Danh sách bệnh nhân';
    if (adminActiveTab === 'catalog') return 'Danh mục bệnh';
    return 'Tổng quan quản trị';
  }
  if (currentView === 'patient-booking') return 'Đặt lịch khám';
  if (currentView === 'patient-lookup') return 'Tra cứu lịch hẹn';
  if (currentView === 'parent-children') return 'Hồ sơ & Sức khỏe';
  return 'Phòng khám An Tâm';
};

export default function Navbar({
  currentView,
  onNavigate,
  currentUser,
  currentRole,
  onLogout,
  doctorMobileTab,
  adminActiveTab,
}) {
  const mobileTitle = getMobileScreenTitle(
    currentView,
    currentRole,
    doctorMobileTab,
    adminActiveTab
  );

  return (
    <header className="navbar">
      <div className="navbar-inner">
        {/* Bên trái: Logo + Tên phòng khám (Desktop) / Tiêu đề màn hình (Mobile App Top Bar) */}
        <button
          type="button"
          className="navbar-brand"
          onClick={() => onNavigate('home')}
        >
          <span className="navbar-logo" aria-hidden="true">
            <Cross size={18} strokeWidth={2.5} />
          </span>
          <span className="navbar-hospital-name navbar-title-desktop">{HOSPITAL_NAME}</span>
          <span className="navbar-hospital-name navbar-title-mobile">{mobileTitle}</span>
        </button>

        {/* Bên phải: Menu Web đầy đủ trên Desktop (>= 768px) + Nút tài khoản gọn trên Mobile */}
        <div className="navbar-actions">
          {!currentUser ? (
            <>
              <button
                type="button"
                className={`nav-tab-btn desktop-only-nav ${currentView === 'home' ? 'active' : ''}`}
                onClick={() => onNavigate('home')}
              >
                Trang chủ
              </button>
              <button
                type="button"
                className={`nav-tab-btn desktop-only-nav ${currentView === 'patient-booking' ? 'active' : ''}`}
                onClick={() => onNavigate('patient-booking')}
              >
                Đặt lịch khám
              </button>
              <button
                type="button"
                className={`nav-tab-btn desktop-only-nav ${currentView === 'patient-lookup' ? 'active' : ''}`}
                onClick={() => onNavigate('patient-lookup')}
              >
                Tra cứu lịch hẹn
              </button>
              <button
                type="button"
                className="btn btn-outline-primary btn-sm navbar-auth-btn"
                onClick={() => onNavigate('auth-doctor')}
              >
                <span>Dành cho Bác sĩ</span>
              </button>
              <button
                type="button"
                className="btn btn-primary btn-sm navbar-auth-btn"
                onClick={() => onNavigate('auth')}
              >
                <LogIn size={15} />
                <span>Đăng nhập</span>
              </button>
            </>
          ) : (
            <>
              {currentRole === 'ROLE_ADMIN' ? (
                <button
                  type="button"
                  className={`nav-tab-btn desktop-only-nav ${currentView === 'admin' ? 'active' : ''}`}
                  onClick={() => onNavigate('admin')}
                >
                  Quản trị hệ thống
                </button>
              ) : currentRole === 'ROLE_DOCTOR' ? (
                <button
                  type="button"
                  className={`nav-tab-btn desktop-only-nav ${currentView === 'doctor' ? 'active' : ''}`}
                  onClick={() => onNavigate('doctor')}
                >
                  Bàn khám HIS
                </button>
              ) : (
                <>
                  <button
                    type="button"
                    className={`nav-tab-btn desktop-only-nav ${currentView === 'home' ? 'active' : ''}`}
                    onClick={() => onNavigate('home')}
                  >
                    Trang chủ
                  </button>
                  <button
                    type="button"
                    className={`nav-tab-btn desktop-only-nav ${currentView === 'parent-children' ? 'active' : ''}`}
                    onClick={() => onNavigate('parent-children')}
                  >
                    Hồ sơ bé
                  </button>
                  <button
                    type="button"
                    className={`nav-tab-btn desktop-only-nav ${currentView === 'patient-booking' ? 'active' : ''}`}
                    onClick={() => onNavigate('patient-booking')}
                  >
                    Đặt lịch khám
                  </button>
                  <button
                    type="button"
                    className={`nav-tab-btn desktop-only-nav ${currentView === 'patient-lookup' ? 'active' : ''}`}
                    onClick={() => onNavigate('patient-lookup')}
                  >
                    Tra cứu lịch hẹn
                  </button>
                </>
              )}

              <div className="nav-user-chip" title={currentUser}>
                <User size={15} />
                <span>
                  {currentRole === 'ROLE_ADMIN'
                    ? `Admin · ${currentUser}`
                    : currentRole === 'ROLE_DOCTOR'
                    ? `BS. ${currentUser}`
                    : currentUser}
                </span>
              </div>

              <button
                type="button"
                className="btn btn-secondary btn-sm navbar-auth-btn"
                onClick={onLogout}
              >
                <LogOut size={15} />
                <span>Đăng xuất</span>
              </button>
            </>
          )}
        </div>
      </div>
    </header>
  );
}
