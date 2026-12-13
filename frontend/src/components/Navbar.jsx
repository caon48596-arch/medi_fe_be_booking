import React from 'react';
import { Cross, LogIn, LogOut, User } from 'lucide-react';

export const HOSPITAL_NAME = 'Phòng khám Đa khoa An Tâm';

export default function Navbar({
  currentView,
  onNavigate,
  currentUser,
  currentRole,
  onLogout,
}) {
  return (
    <header className="navbar">
      <div className="navbar-inner">
        {/* Bên trái: Logo + Tên phòng khám (bấm vào luôn quay về Trang chủ) */}
        <button
          type="button"
          className="navbar-brand"
          onClick={() => onNavigate('home')}
        >
          <span className="navbar-logo" aria-hidden="true">
            <Cross size={18} strokeWidth={2.5} />
          </span>
          <span className="navbar-hospital-name">{HOSPITAL_NAME}</span>
        </button>

        {/* Bên phải: Khi chưa đăng nhập cho phép đặt lịch / tra cứu & nút đăng nhập Bác sĩ/Quản trị */}
        <div className="navbar-actions">
          {!currentUser ? (
            <>
              <button
                type="button"
                className={`nav-tab-btn ${currentView === 'home' ? 'active' : ''}`}
                onClick={() => onNavigate('home')}
              >
                Trang chủ
              </button>
              <button
                type="button"
                className={`nav-tab-btn ${currentView === 'patient-booking' ? 'active' : ''}`}
                onClick={() => onNavigate('patient-booking')}
              >
                Đặt lịch khám
              </button>
              <button
                type="button"
                className={`nav-tab-btn ${currentView === 'patient-lookup' ? 'active' : ''}`}
                onClick={() => onNavigate('patient-lookup')}
              >
                Tra cứu lịch hẹn
              </button>
              <button
                type="button"
                className="btn btn-primary btn-sm"
                onClick={() => onNavigate('auth')}
              >
                <LogIn size={16} />
                <span>Đăng nhập / Đăng ký</span>
              </button>
            </>
          ) : (
            <>
              {currentRole === 'ROLE_ADMIN' ? (
                <button
                  type="button"
                  className={`nav-tab-btn ${currentView === 'admin' ? 'active' : ''}`}
                  onClick={() => onNavigate('admin')}
                >
                  Quản trị hệ thống
                </button>
              ) : currentRole === 'ROLE_DOCTOR' ? (
                <button
                  type="button"
                  className={`nav-tab-btn ${currentView === 'doctor' ? 'active' : ''}`}
                  onClick={() => onNavigate('doctor')}
                >
                  Slot bác sĩ
                </button>
              ) : (
                <>
                  <button
                    type="button"
                    className={`nav-tab-btn ${currentView === 'home' ? 'active' : ''}`}
                    onClick={() => onNavigate('home')}
                  >
                    Trang chủ
                  </button>
                  <button
                    type="button"
                    className={`nav-tab-btn ${currentView === 'parent-children' ? 'active' : ''}`}
                    onClick={() => onNavigate('parent-children')}
                  >
                    Hồ sơ bé
                  </button>
                  <button
                    type="button"
                    className={`nav-tab-btn ${currentView === 'patient-booking' ? 'active' : ''}`}
                    onClick={() => onNavigate('patient-booking')}
                  >
                    Đặt lịch khám
                  </button>
                  <button
                    type="button"
                    className={`nav-tab-btn ${currentView === 'patient-lookup' ? 'active' : ''}`}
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
                    : `PH. ${currentUser}`}
                </span>
              </div>

              <button
                type="button"
                className="btn btn-secondary btn-sm"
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
