import React, { useState, useRef, useEffect } from 'react';
import { AlertCircle, CheckCircle2 } from 'lucide-react';
import Navbar from './components/Navbar';
import MobileBottomNav from './components/MobileBottomNav';
import Footer from './components/Footer';
import AuthPage from './components/AuthPage';
import ClinicHomePage from './components/ClinicHomePage';
import UserSection from './components/UserSection';
import DoctorSection from './components/DoctorSection';
import AdminSection from './components/AdminSection';
import StaffSection from './components/StaffSection';
import ParentChildrenSection from './components/ParentChildrenSection';
import { userApi, doctorApi } from './services/api';

function getInitialUser() {
  const savedUser = localStorage.getItem('EMEDICAL_USER');
  const savedRole = localStorage.getItem('EMEDICAL_ROLE');
  if (
    !savedUser ||
    (savedRole !== 'ROLE_USER' &&
      savedRole !== 'ROLE_DOCTOR' &&
      savedRole !== 'ROLE_STAFF' &&
      savedRole !== 'ROLE_ADMIN')
  ) {
    return { user: null, role: null };
  }
  return { user: savedUser, role: savedRole };
}

export default function App() {
  const initial = getInitialUser();
  const [currentUser, setCurrentUser] = useState(initial.user);
  const [currentRole, setCurrentRole] = useState(initial.role);
  const [currentView, setCurrentView] = useState(() => {
    if (!initial.user) return 'home';
    if (initial.role === 'ROLE_ADMIN') return 'admin';
    if (initial.role === 'ROLE_DOCTOR') return 'doctor';
    if (initial.role === 'ROLE_STAFF') return 'staff';
    return 'home';
  });
  const [preselectedChildId, setPreselectedChildId] = useState(null);
  const [preselectedSpecialty, setPreselectedSpecialty] = useState(null);
  const [preselectedBodyRegions, setPreselectedBodyRegions] = useState([]);
  const [authPortal, setAuthPortal] = useState('PATIENT'); // 'PATIENT' | 'DOCTOR'
  const [authResetSignal, setAuthResetSignal] = useState(0);

  // Mobile Bottom Nav coordination state
  const [doctorMobileTab, setDoctorMobileTab] = useState('queue'); // 'queue' | 'exam' | 'rx' | 'slots'
  const [doctorHistorySignal, setDoctorHistorySignal] = useState(0);
  const [adminActiveTab, setAdminActiveTab] = useState('overview'); // 'overview' | 'appointments' | 'doctors' | 'staff' | 'patients' | 'catalog'
  const [staffActiveTab, setStaffActiveTab] = useState('consultations');

  const [toast, setToast] = useState(null);
  const toastTimerRef = useRef(null);

  useEffect(() => {
    const handleUnauthorized = () => {
      const hadSession = Boolean(
        localStorage.getItem('EMEDICAL_USER') || localStorage.getItem('EMEDICAL_ROLE')
      );
      localStorage.removeItem('EMEDICAL_USER');
      localStorage.removeItem('EMEDICAL_ROLE');
      setCurrentUser(null);
      setCurrentRole(null);
      setPreselectedChildId(null);
      if (hadSession) {
        setAuthPortal('PATIENT');
        setCurrentView('auth');
        setAuthResetSignal((prev) => prev + 1);
        showToast('Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại.', 'error');
      }
    };
    window.addEventListener('emedical:unauthorized', handleUnauthorized);
    return () => {
      window.removeEventListener('emedical:unauthorized', handleUnauthorized);
      if (toastTimerRef.current) {
        clearTimeout(toastTimerRef.current);
      }
    };
  }, []);

  const showToast = (message, type = 'success') => {
    if (toastTimerRef.current) {
      clearTimeout(toastTimerRef.current);
    }
    setToast({ message, type });
    toastTimerRef.current = setTimeout(() => {
      setToast(null);
    }, 3500);
  };

  const handleNavigate = (nextView) => {
    if (nextView === 'auth-doctor' || nextView === 'auth') {
      setAuthPortal('DOCTOR');
      setCurrentView('auth');
      setAuthResetSignal((prev) => prev + 1);
      return;
    }
    if (nextView === 'home') {
      if (currentRole === 'ROLE_ADMIN') {
        setCurrentView('admin');
      } else if (currentRole === 'ROLE_DOCTOR') {
        setCurrentView('doctor');
      } else if (currentRole === 'ROLE_STAFF') {
        setCurrentView('staff');
      } else {
        setCurrentView('home');
      }
      return;
    }
    if (nextView === 'patient-booking' || nextView === 'patient-lookup') {
      setCurrentView(nextView);
      return;
    }
    if (nextView === 'parent-children' && currentRole !== 'ROLE_USER') {
      setCurrentView('auth');
      setAuthResetSignal((prev) => prev + 1);
      return;
    }
    if (nextView === 'doctor' && currentRole !== 'ROLE_DOCTOR') {
      setCurrentView('auth');
      setAuthResetSignal((prev) => prev + 1);
      return;
    }
    if (nextView === 'staff' && currentRole !== 'ROLE_STAFF') {
      setCurrentView('auth');
      setAuthResetSignal((prev) => prev + 1);
      return;
    }
    if (nextView === 'admin' && currentRole !== 'ROLE_ADMIN') {
      setCurrentView('auth');
      setAuthResetSignal((prev) => prev + 1);
      return;
    }
    setCurrentView(nextView);
  };

  const handleDoctorMobileTab = (tab) => {
    setCurrentView('doctor');
    if (tab === 'history') {
      setDoctorHistorySignal((prev) => prev + 1);
      return;
    }
    setDoctorMobileTab(tab);
  };

  const handleAdminTabChange = (tab) => {
    setCurrentView('admin');
    setAdminActiveTab(tab);
  };

  const handleLoginSuccess = (username, role) => {
    const normalizedRole =
      role === 'ROLE_ADMIN'
        ? 'ROLE_ADMIN'
        : role === 'ROLE_DOCTOR'
        ? 'ROLE_DOCTOR'
        : role === 'ROLE_STAFF'
        ? 'ROLE_STAFF'
        : 'ROLE_USER';
    setCurrentUser(username);
    setCurrentRole(normalizedRole);
    localStorage.setItem('EMEDICAL_USER', username);
    localStorage.setItem('EMEDICAL_ROLE', normalizedRole);

    if (normalizedRole === 'ROLE_ADMIN') {
      setAdminActiveTab('overview');
      setCurrentView('admin');
    } else if (normalizedRole === 'ROLE_DOCTOR') {
      setDoctorMobileTab('queue');
      setCurrentView('doctor');
    } else if (normalizedRole === 'ROLE_STAFF') {
      setStaffActiveTab('consultations');
      setCurrentView('staff');
    } else {
      setCurrentView('parent-children');
    }
  };

  const handleLogout = async () => {
    try {
      if (currentRole === 'ROLE_DOCTOR') {
        await doctorApi.logout(currentUser);
      } else if (currentUser) {
        await userApi.logout(currentUser);
      }
    } catch {
      // Ignore network/server logout error on client cleanup
    } finally {
      setCurrentUser(null);
      setCurrentRole(null);
      setPreselectedChildId(null);
      localStorage.removeItem('EMEDICAL_USER');
      localStorage.removeItem('EMEDICAL_ROLE');
      setCurrentView('home');
      setAuthResetSignal((prev) => prev + 1);
      showToast('Đã đăng xuất khỏi hệ thống.');
    }
  };

  const isHomeAuthView = currentView === 'auth';

  return (
    <div className="app-shell">
      <Navbar
        currentView={currentView}
        onNavigate={handleNavigate}
        currentUser={currentUser}
        currentRole={currentRole}
        onLogout={handleLogout}
        doctorMobileTab={doctorMobileTab}
        adminActiveTab={adminActiveTab}
      />

      <main
        className={`main-content ${isHomeAuthView ? 'main-content--home-auth' : ''} ${
          currentView === 'home' ? 'main-content--home' : ''
        } ${currentView === 'doctor' ? 'main-content--his' : ''}`}
      >
        {isHomeAuthView && (
          <AuthPage
            onLoginSuccess={handleLoginSuccess}
            onBack={() => handleNavigate('patient-booking')}
            showToast={showToast}
            defaultPortal={authPortal}
            resetSignal={authResetSignal}
          />
        )}

        {currentView === 'home' && (
          <ClinicHomePage
            onBookNow={() => handleNavigate('patient-booking')}
            onBookSpecialty={(selection) => {
              if (selection && typeof selection === 'object') {
                setPreselectedSpecialty(selection.specialtyId || null);
                setPreselectedBodyRegions(
                  Array.isArray(selection.regions) ? selection.regions : []
                );
              } else {
                setPreselectedSpecialty(selection);
                setPreselectedBodyRegions([]);
              }
              handleNavigate('patient-booking');
            }}
            onLookup={() => handleNavigate('patient-lookup')}
          />
        )}

        {(currentView === 'patient-booking' ||
          currentView === 'patient-lookup') && (
          <UserSection
            activeView={currentView}
            setActiveView={setCurrentView}
            showToast={showToast}
            currentUser={currentUser}
            currentRole={currentRole}
            preselectedChildId={preselectedChildId}
            onClearPreselectedChild={() => setPreselectedChildId(null)}
            preselectedSpecialty={preselectedSpecialty}
            onClearPreselectedSpecialty={() => setPreselectedSpecialty(null)}
            preselectedBodyRegions={preselectedBodyRegions}
            onClearPreselectedBodyRegions={() => setPreselectedBodyRegions([])}
          />
        )}

        {currentView === 'parent-children' && currentRole === 'ROLE_USER' && (
          <ParentChildrenSection
            currentUser={currentUser}
            showToast={showToast}
            onBookForChild={(child) => {
              setPreselectedChildId(child.id);
              setCurrentView('patient-booking');
            }}
          />
        )}

        {currentView === 'doctor' && currentRole === 'ROLE_DOCTOR' && (
          <DoctorSection
            currentUser={currentUser}
            showToast={showToast}
            mobileTab={doctorMobileTab}
            onMobileTabChange={setDoctorMobileTab}
            historySignal={doctorHistorySignal}
          />
        )}

        {currentView === 'staff' && currentRole === 'ROLE_STAFF' && (
          <StaffSection
            currentUser={currentUser}
            showToast={showToast}
            activeTab={staffActiveTab}
            onTabChange={setStaffActiveTab}
          />
        )}

        {currentView === 'admin' && currentRole === 'ROLE_ADMIN' && (
          <AdminSection
            currentUser={currentUser}
            showToast={showToast}
            activeTab={adminActiveTab}
            onTabChange={setAdminActiveTab}
          />
        )}
      </main>

      <Footer onOpenDoctorPortal={() => handleNavigate('auth-doctor')} />

      <MobileBottomNav
        currentView={currentView}
        currentUser={currentUser}
        currentRole={currentRole}
        onNavigate={handleNavigate}
        doctorMobileTab={doctorMobileTab}
        onDoctorMobileTab={handleDoctorMobileTab}
        adminActiveTab={adminActiveTab}
        onAdminTabChange={handleAdminTabChange}
      />

      {toast && (
        <div className="toast" role="status" aria-live="polite">
          {toast.type === 'error' ? (
            <AlertCircle size={18} color="#FCA5A5" style={{ flexShrink: 0 }} />
          ) : (
            <CheckCircle2 size={18} color="#6dddbd" style={{ flexShrink: 0 }} />
          )}
          <span>{toast.message}</span>
        </div>
      )}
    </div>
  );
}
