export const normalizeVietnamese = (text = '') =>
  String(text)
    .toLowerCase()
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/đ/g, 'd')
    .replace(/\s+/g, ' ')
    .trim();

export const SYMPTOM_CATALOG = [
  // Hô hấp & Tai mũi họng (Nội tổng quát)
  { label: 'Hô hấp & Tai mũi họng', group: 'Hô hấp & Tai mũi họng', specialty: 'Nội tổng quát' },
  { label: 'Ho khan', group: 'Hô hấp & Tai mũi họng', specialty: 'Nội tổng quát' },
  { label: 'Ho có đờm', group: 'Hô hấp & Tai mũi họng', specialty: 'Nội tổng quát' },
  { label: 'Đau họng', group: 'Hô hấp & Tai mũi họng', specialty: 'Nội tổng quát' },
  { label: 'Sổ mũi', group: 'Hô hấp & Tai mũi họng', specialty: 'Nội tổng quát' },
  { label: 'Khó thở', group: 'Hô hấp & Tai mũi họng', specialty: 'Nội tổng quát' },
  { label: 'Viêm xoang', group: 'Hô hấp & Tai mũi họng', specialty: 'Nội tổng quát' },
  { label: 'Cảm cúm', group: 'Hô hấp & Tai mũi họng', specialty: 'Nội tổng quát' },

  // Đầu & Thần kinh (Nội tổng quát)
  { label: 'Đầu & Thần kinh', group: 'Đầu & Thần kinh', specialty: 'Nội tổng quát' },
  { label: 'Đau đầu', group: 'Đầu & Thần kinh', specialty: 'Nội tổng quát' },
  { label: 'Chóng mặt', group: 'Đầu & Thần kinh', specialty: 'Nội tổng quát' },
  { label: 'Mất ngủ', group: 'Đầu & Thần kinh', specialty: 'Nội tổng quát' },
  { label: 'Đau nửa đầu', group: 'Đầu & Thần kinh', specialty: 'Nội tổng quát' },
  { label: 'Tê bì tay chân', group: 'Đầu & Thần kinh', specialty: 'Nội tổng quát' },

  // Tim mạch & Huyết áp (Nội tổng quát)
  { label: 'Tim mạch & Huyết áp', group: 'Tim mạch & Huyết áp', specialty: 'Nội tổng quát' },
  { label: 'Huyết áp cao', group: 'Tim mạch & Huyết áp', specialty: 'Nội tổng quát' },
  { label: 'Hồi hộp, tim đập nhanh', group: 'Tim mạch & Huyết áp', specialty: 'Nội tổng quát' },
  { label: 'Đau tức ngực', group: 'Tim mạch & Huyết áp', specialty: 'Nội tổng quát' },
  { label: 'Tụt huyết áp', group: 'Tim mạch & Huyết áp', specialty: 'Nội tổng quát' },

  // Tiêu hóa (Nội tổng quát)
  { label: 'Tiêu hóa', group: 'Tiêu hóa', specialty: 'Nội tổng quát' },
  { label: 'Đau dạ dày', group: 'Tiêu hóa', specialty: 'Nội tổng quát' },
  { label: 'Đầy hơi', group: 'Tiêu hóa', specialty: 'Nội tổng quát' },
  { label: 'Khó tiêu', group: 'Tiêu hóa', specialty: 'Nội tổng quát' },
  { label: 'Tiêu chảy', group: 'Tiêu hóa', specialty: 'Nội tổng quát' },
  { label: 'Đau bụng', group: 'Tiêu hóa', specialty: 'Nội tổng quát' },
  { label: 'Ợ chua, trào ngược', group: 'Tiêu hóa', specialty: 'Nội tổng quát' },

  // Cơ xương khớp (Nội tổng quát)
  { label: 'Cơ xương khớp', group: 'Cơ xương khớp', specialty: 'Nội tổng quát' },
  { label: 'Đau vai gáy', group: 'Cơ xương khớp', specialty: 'Nội tổng quát' },
  { label: 'Đau lưng', group: 'Cơ xương khớp', specialty: 'Nội tổng quát' },
  { label: 'Đau khớp gối', group: 'Cơ xương khớp', specialty: 'Nội tổng quát' },
  { label: 'Nhức mỏi chân tay', group: 'Cơ xương khớp', specialty: 'Nội tổng quát' },

  // Nhi khoa & Khám tổng quát
  { label: 'Sốt cao (trẻ em)', group: 'Nhi khoa', specialty: 'Nhi' },
  { label: 'Sốt & Tai mũi họng', group: 'Nhi khoa', specialty: 'Nhi' },
  { label: 'Hô hấp & Ho ở bé', group: 'Nhi khoa', specialty: 'Nhi' },
  { label: 'Dị ứng & Da liễu', group: 'Nhi khoa', specialty: 'Nhi' },
  { label: 'Tiêu hóa & Dinh dưỡng', group: 'Nhi khoa', specialty: 'Nhi' },
  { label: 'Tiêm chủng & Khám định kỳ', group: 'Nhi khoa', specialty: 'Nhi' },
  { label: 'Tiêm chủng', group: 'Nhi khoa', specialty: 'Nhi' },
  { label: 'Trẻ biếng ăn, chậm lớn', group: 'Nhi khoa', specialty: 'Nhi' },
  { label: 'Khám sức khỏe định kỳ', group: 'Khám tổng quát', specialty: 'Nội tổng quát' },
  { label: 'Khám tổng quát', group: 'Khám tổng quát', specialty: 'Nội tổng quát' },
];
