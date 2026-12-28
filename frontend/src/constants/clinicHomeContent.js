import { Activity, HeartPulse, Pill, ShieldCheck } from 'lucide-react';

export const BOOKING_STEPS = [
  { num: '01', label: 'Chọn vùng & giờ khám' },
  { num: '02', label: 'Nhập tên & SĐT' },
  { num: '03', label: 'Đến khám đúng giờ' },
];

export const PHARMACY_ITEMS = [
  {
    icon: HeartPulse,
    name: 'Hỗ trợ Huyết áp & Tim mạch',
    badge: 'Theo tư vấn bác sĩ',
    badgeTone: 'teal',
    desc: 'Hỗ trợ ổn định huyết áp và tuần hoàn máu cho người lớn tuổi.',
  },
  {
    icon: ShieldCheck,
    name: 'Chăm sóc Xương khớp',
    badge: 'Đạt chuẩn GPP',
    badgeTone: 'mint',
    desc: 'Hỗ trợ giảm đau mỏi khớp, bổ sung canxi cần thiết.',
  },
  {
    icon: Pill,
    name: 'Vitamin & Đề kháng cho Bé',
    badge: 'Đạt chuẩn GPP',
    badgeTone: 'mint',
    desc: 'Bổ sung vitamin D3, kẽm giúp trẻ ăn ngon, khỏe mạnh.',
  },
  {
    icon: Activity,
    name: 'Gói Kiểm tra Cơ bản',
    badge: 'Theo tư vấn bác sĩ',
    badgeTone: 'teal',
    desc: 'Đo huyết áp, đường huyết và đánh giá sức khỏe định kỳ.',
  },
];
