import React from 'react';
import {
  Baby,
  CalendarCheck,
  CalendarPlus,
  Clock,
  History,
  Home,
  LayoutDashboard,
  ListChecks,
  LogIn,
  Search,
  Stethoscope,
  UserCheck,
  Users,
} from 'lucide-react';

export default function MobileBottomNav({
  currentView,
  currentUser,
  currentRole,
  onNavigate,
  doctorMobileTab,
  onDoctorMobileTab,
  adminActiveTab,
  onAdminTabChange,
}) {
  if (currentView === 'auth') {
    return null;
  }

  let items = [];
  if (currentRole === 'ROLE_DOCTOR') {
    items = [
      {
        id: 'queue',
        label: 'Hàng đợi',
        icon: ListChecks,
        active: doctorMobileTab === 'queue',
        onClick: () => onDoctorMobileTab?.('queue'),
      },
      {
        id: 'exam',
        label: 'Khám bệnh',
        icon: Stethoscope,
        active: doctorMobileTab === 'exam' || doctorMobileTab === 'rx',
        onClick: () => onDoctorMobileTab?.('exam'),
      },
      {
        id: 'history',
        label: 'Lịch sử',
        icon: History,
        active: false,
        onClick: () => onDoctorMobileTab?.('history'),
      },
      {
        id: 'slots',
        label: 'Khung giờ',
        icon: Clock,
        active: doctorMobileTab === 'slots',
        onClick: () => onDoctorMobileTab?.('slots'),
      },
    ];
  } else if (currentRole === 'ROLE_ADMIN') {
    items = [
      {
        id: 'overview',
        label: 'Tổng quan',
        icon: LayoutDashboard,
        active: adminActiveTab === 'overview',
        onClick: () => onAdminTabChange?.('overview'),
      },
      {
        id: 'appointments',
        label: 'Lịch hẹn',
        icon: CalendarCheck,
        active: adminActiveTab === 'appointments',
        onClick: () => onAdminTabChange?.('appointments'),
      },
      {
        id: 'doctors',
        label: 'Bác sĩ',
        icon: UserCheck,
        active: adminActiveTab === 'doctors',
        onClick: () => onAdminTabChange?.('doctors'),
      },
      {
        id: 'patients',
        label: 'Bệnh nhân',
        icon: Users,
        active: adminActiveTab === 'patients',
        onClick: () => onAdminTabChange?.('patients'),
      },
    ];
  } else {
    items = [
      {
        id: 'home',
        label: 'Trang chủ',
        icon: Home,
        active: currentView === 'home',
        onClick: () => onNavigate?.('home'),
      },
      {
        id: 'patient-booking',
        label: 'Đặt lịch',
        icon: CalendarPlus,
        active: currentView === 'patient-booking',
        onClick: () => onNavigate?.('patient-booking'),
      },
      {
        id: 'patient-lookup',
        label: 'Lịch hẹn',
        icon: Search,
        active: currentView === 'patient-lookup',
        onClick: () => onNavigate?.('patient-lookup'),
      },
      currentUser
        ? {
            id: 'parent-children',
            label: 'Hồ sơ & Bé',
            icon: Baby,
            active: currentView === 'parent-children',
            onClick: () => onNavigate?.('parent-children'),
          }
        : {
            id: 'auth',
            label: 'Tài khoản',
            icon: LogIn,
            active: currentView === 'auth',
            onClick: () => onNavigate?.('auth'),
          },
    ];
  }

  return (
    <nav className="mobile-bottom-nav" aria-label="Điều hướng chính trên di động">
      {items.map((item) => {
        const Icon = item.icon;
        return (
          <button
            key={item.id}
            type="button"
            className={`mobile-bottom-nav-item ${item.active ? 'active' : ''}`}
            onClick={item.onClick}
          >
            <Icon size={19} strokeWidth={item.active ? 2.4 : 2} />
            <span>{item.label}</span>
          </button>
        );
      })}
    </nav>
  );
}
