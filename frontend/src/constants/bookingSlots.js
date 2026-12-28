export const DEFAULT_SPECIALTIES = [
  'Nội tổng quát',
  'Nhi',
];

export const buildFixed30MinSlots = (startHour, startMin, endHour, endMin) => {
  const list = [];
  let cursor = startHour * 60 + startMin;
  const limit = endHour * 60 + endMin;
  while (cursor + 30 <= limit) {
    const h1 = String(Math.floor(cursor / 60)).padStart(2, '0');
    const m1 = String(cursor % 60).padStart(2, '0');
    const next = cursor + 30;
    const h2 = String(Math.floor(next / 60)).padStart(2, '0');
    const m2 = String(next % 60).padStart(2, '0');
    list.push({ startTime: `${h1}:${m1}`, endTime: `${h2}:${m2}` });
    cursor = next;
  }
  return list;
};

export const FIXED_SLOT_SECTIONS = [
  {
    key: 'MORNING',
    label: 'Buổi Sáng (07:30 – 12:00)',
    slots: buildFixed30MinSlots(7, 30, 12, 0),
  },
  {
    key: 'AFTERNOON',
    label: 'Buổi Chiều (12:00 – 18:00)',
    slots: buildFixed30MinSlots(12, 0, 18, 0),
  },
  {
    key: 'EVENING',
    label: 'Buổi Tối (18:00 – 20:00)',
    slots: buildFixed30MinSlots(18, 0, 20, 0),
  },
];
