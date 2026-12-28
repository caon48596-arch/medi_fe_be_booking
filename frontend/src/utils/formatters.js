export const getNowVNParts = () => {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Ho_Chi_Minh',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  }).formatToParts(new Date());
  const map = Object.fromEntries(parts.map((p) => [p.type, p.value]));
  return {
    date: `${map.year}-${map.month}-${map.day}`,
    time: `${map.hour === '24' ? '00' : map.hour}:${map.minute}`,
  };
};

export const getTodayVN = () => getNowVNParts().date;

export const formatDateVN = (isoDate) => {
  if (!isoDate) return '--';
  const parts = String(isoDate).split('-');
  if (parts.length !== 3) return isoDate;
  return `${parts[2]}/${parts[1]}/${parts[0]}`;
};

export const formatTimeShort = (timeStr) => {
  if (!timeStr) return '--:--';
  return String(timeStr).slice(0, 5);
};

export const formatPatientAge = (age, ageMonths, emptyText = '--') => {
  if (age === 0 && ageMonths != null) {
    return `${ageMonths} tháng tuổi`;
  }
  if (age === 1 && ageMonths != null) {
    return `${12 + Number(ageMonths)} tháng tuổi`;
  }
  if (age != null) {
    return `${age} tuổi`;
  }
  return emptyText;
};

export const getStatusBadge = (status, pendingLabel = 'Chờ xác nhận') => {
  if (status === 'COMPLETED') {
    return { label: 'Đã khám', className: 'badge badge-completed' };
  }
  if (status === 'IN_PROGRESS') {
    return { label: 'Đang khám', className: 'badge his-badge-progress' };
  }
  if (status === 'NO_SHOW_PENDING_CALL') {
    return { label: 'Chờ CSKH gọi lại', className: 'badge badge-empty' };
  }
  if (status === 'NO_SHOW_CANCELLED') {
    return { label: 'Hủy do vắng mặt', className: 'badge badge-cancelled' };
  }
  if (status === 'CANCELLED' || (status && status.startsWith('REJECT'))) {
    return { label: 'Đã hủy', className: 'badge badge-cancelled' };
  }
  if (status === 'PENDING' || status === 'REASSIGNED_PENDING') {
    return { label: pendingLabel, className: 'badge badge-empty' };
  }
  return { label: 'Đã xác nhận', className: 'badge badge-confirmed' };
};

export const parsePrescriptionItems = (itemsJson) => {
  if (!itemsJson) return [];
  try {
    const parsed = typeof itemsJson === 'string' ? JSON.parse(itemsJson) : itemsJson;
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
};
