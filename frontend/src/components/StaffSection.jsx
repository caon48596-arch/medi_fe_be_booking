import React, { useEffect, useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  MessageCircle,
  Package,
  PhoneCall,
  Pill,
  Plus,
  Printer,
  RefreshCw,
  Trash2,
} from 'lucide-react';
import MedicalDocumentPrintModal from './MedicalDocumentPrintModal';
import { staffApi } from '../services/api';
import {
  formatDateVN,
  formatTimeShort,
  getStatusBadge,
  parsePrescriptionItems,
} from '../utils/formatters';

export default function StaffSection({
  currentUser,
  showToast,
  activeTab: controlledTab,
  onTabChange,
}) {
  const [internalTab, setInternalTab] = useState('consultations');
  const activeTab = controlledTab || internalTab;
  const setActiveTab = (next) => {
    setInternalTab(next);
    onTabChange?.(next);
  };

  const [consultations, setConsultations] = useState([]);
  const [noShows, setNoShows] = useState([]);
  const [prescriptions, setPrescriptions] = useState([]);
  const [inventory, setInventory] = useState([]);
  const [loading, setLoading] = useState(false);

  const [replyDrafts, setReplyDrafts] = useState({});
  const [noShowNotes, setNoShowNotes] = useState({});
  const [newMed, setNewMed] = useState({
    name: '',
    unit: 'Viên',
    stockQuantity: '50',
    lowStockThreshold: '20',
    note: '',
  });
  const [busyKey, setBusyKey] = useState('');
  const [printRecord, setPrintRecord] = useState(null);

  const loadAll = async () => {
    setLoading(true);
    try {
      const [cRes, nRes, pRes, iRes] = await Promise.all([
        staffApi.getConsultations().catch(() => ({ data: [] })),
        staffApi.getNoShows().catch(() => ({ data: [] })),
        staffApi.getPrescriptions().catch(() => ({ data: [] })),
        staffApi.getInventory().catch(() => ({ data: [] })),
      ]);
      const cList = Array.isArray(cRes.data) ? cRes.data : [];
      setConsultations(cList);
      const drafts = {};
      cList.forEach((item) => {
        drafts[item.id] = item.staffReply || '';
      });
      setReplyDrafts((prev) => ({ ...drafts, ...prev }));
      setNoShows(Array.isArray(nRes.data) ? nRes.data : []);
      setPrescriptions(Array.isArray(pRes.data) ? pRes.data : []);
      setInventory(Array.isArray(iRes.data) ? iRes.data : []);
    } catch (err) {
      showToast?.(err.message || 'Không tải được dữ liệu vận hành quầy.', 'error');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadAll();
  }, []);

  const handleUpdateConsultation = async (item, nextStatus) => {
    setBusyKey(`consult-${item.id}`);
    try {
      const res = await staffApi.updateConsultation(item.id, {
        status: nextStatus,
        staffReply: replyDrafts[item.id] || '',
      });
      setConsultations((prev) =>
        prev.map((row) => (row.id === item.id ? res.data : row))
      );
      showToast?.(
        nextStatus === 'CONTACTED'
          ? 'Đã đánh dấu đã liên hệ tư vấn.'
          : 'Đã lưu ghi chú tư vấn.'
      );
    } catch (err) {
      showToast?.(err.message || 'Không cập nhật được yêu cầu tư vấn.', 'error');
    } finally {
      setBusyKey('');
    }
  };

  const handleRequeueNoShow = async (app) => {
    const id = app.appoinments_id;
    setBusyKey(`requeue-${id}`);
    try {
      const res = await staffApi.requeueNoShow(id, noShowNotes[id] || '');
      showToast?.(
        res.message || `Đã xếp lại lịch #${id} sau 10 số trong hàng đợi.`
      );
      await loadAll();
    } catch (err) {
      showToast?.(err.message || 'Không thể xếp lại hàng đợi.', 'error');
    } finally {
      setBusyKey('');
    }
  };

  const handleCancelNoShow = async (app) => {
    const id = app.appoinments_id;
    setBusyKey(`cancel-${id}`);
    try {
      await staffApi.cancelNoShow(id, noShowNotes[id] || 'Không liên hệ được bệnh nhân');
      showToast?.(`Đã hủy số #${id} do vắng mặt.`);
      await loadAll();
    } catch (err) {
      showToast?.(err.message || 'Không thể hủy số vắng mặt.', 'error');
    } finally {
      setBusyKey('');
    }
  };

  const handleDispense = async (record) => {
    const id = record.medical_id;
    setBusyKey(`rx-${id}`);
    try {
      const res = await staffApi.dispensePrescription(id);
      setPrescriptions((prev) =>
        prev.map((item) => (item.medical_id === id ? res.data : item))
      );
      showToast?.(`Đã xác nhận cấp phát thuốc đơn #${id}.`);
    } catch (err) {
      showToast?.(err.message || 'Không cập nhật được trạng thái cấp phát.', 'error');
    } finally {
      setBusyKey('');
    }
  };

  const handleAddMedicine = async (e) => {
    e.preventDefault();
    if (!newMed.name.trim()) {
      showToast?.('Vui lòng nhập tên thuốc.', 'error');
      return;
    }
    setBusyKey('add-med');
    try {
      const res = await staffApi.createMedicine({
        name: newMed.name.trim(),
        unit: newMed.unit.trim() || 'Viên',
        stockQuantity: Number(newMed.stockQuantity || 0),
        lowStockThreshold: Number(newMed.lowStockThreshold || 20),
        note: newMed.note.trim(),
      });
      setInventory((prev) => [...prev, res.data].sort((a, b) => a.name.localeCompare(b.name)));
      setNewMed({ name: '', unit: 'Viên', stockQuantity: '50', lowStockThreshold: '20', note: '' });
      showToast?.('Đã thêm thuốc mới vào kho.');
    } catch (err) {
      showToast?.(err.message || 'Không thể thêm thuốc.', 'error');
    } finally {
      setBusyKey('');
    }
  };

  const handleAdjustStock = async (item, delta) => {
    const nextQty = Math.max(0, Number(item.stockQuantity || 0) + delta);
    setBusyKey(`med-${item.id}`);
    try {
      const res = await staffApi.updateMedicine(item.id, {
        ...item,
        stockQuantity: nextQty,
      });
      setInventory((prev) =>
        prev.map((row) => (row.id === item.id ? res.data : row))
      );
    } catch (err) {
      showToast?.(err.message || 'Không cập nhật được tồn kho.', 'error');
    } finally {
      setBusyKey('');
    }
  };

  const handleDeleteMedicine = async (item) => {
    setBusyKey(`del-${item.id}`);
    try {
      await staffApi.deleteMedicine(item.id);
      setInventory((prev) => prev.filter((row) => row.id !== item.id));
      showToast?.(`Đã xóa ${item.name} khỏi danh mục kho.`);
    } catch (err) {
      showToast?.(err.message || 'Không thể xóa thuốc.', 'error');
    } finally {
      setBusyKey('');
    }
  };

  const pendingConsultCount = consultations.filter((c) => c.status === 'PENDING').length;
  const pendingNoShowCount = noShows.filter((n) => n.status === 'NO_SHOW_PENDING_CALL').length;
  const pendingRxCount = prescriptions.filter((r) => r.pharmacyStatus !== 'DISPENSED').length;

  return (
    <div className="page-stack">
      <div className="page-header">
        <div>
          <h1 className="page-title">Quầy Lễ tân / CSKH &amp; Nhà thuốc</h1>
          <p className="page-subtitle">
            Xin chào <strong>{currentUser}</strong> — xử lý tư vấn online, hàng đợi gọi lại và cấp phát kho thuốc.
          </p>
        </div>

        <button
          type="button"
          className="btn btn-secondary btn-sm"
          onClick={loadAll}
          disabled={loading}
        >
          <RefreshCw size={15} />
          <span>Làm mới</span>
        </button>
      </div>

      <div className="segmented-tabs staff-tabs" role="tablist" aria-label="Nghiệp vụ Nhân viên quầy">
        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'consultations'}
          className={`segmented-tab ${activeTab === 'consultations' ? 'active' : ''}`}
          onClick={() => setActiveTab('consultations')}
        >
          <MessageCircle size={16} />
          <span>Tư vấn Online ({pendingConsultCount})</span>
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'noshows'}
          className={`segmented-tab ${activeTab === 'noshows' ? 'active' : ''}`}
          onClick={() => setActiveTab('noshows')}
        >
          <PhoneCall size={16} />
          <span>Gọi lại / Vắng mặt ({pendingNoShowCount})</span>
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'pharmacy'}
          className={`segmented-tab ${activeTab === 'pharmacy' ? 'active' : ''}`}
          onClick={() => setActiveTab('pharmacy')}
        >
          <Pill size={16} />
          <span>Đơn thuốc &amp; Kho ({pendingRxCount})</span>
        </button>
      </div>

      {/* TAB 1: TƯ VẤN ONLINE */}
      {activeTab === 'consultations' && (
        <div className="card">
          <div className="card-header">
            <h2 className="card-title">Yêu cầu Tư vấn Online từ Trang chủ ({consultations.length})</h2>
          </div>

          {consultations.length === 0 ? (
            <div className="empty-box">Chưa có yêu cầu tư vấn online nào.</div>
          ) : (
            <div className="staff-card-list">
              {consultations.map((item) => {
                const isContacted = item.status === 'CONTACTED';
                return (
                  <article key={item.id} className="staff-work-card">
                    <div className="staff-work-top">
                      <div>
                        <a href={`tel:${item.phone}`} className="staff-phone-link">
                          <PhoneCall size={15} />
                          <span>{item.phone}</span>
                        </a>
                        <span className="td-muted" style={{ marginLeft: '10px' }}>
                          {item.createdAt ? String(item.createdAt).replace('T', ' ').slice(0, 16) : '--'}
                        </span>
                      </div>
                      <span className={`badge ${isContacted ? 'badge-completed' : 'badge-empty'}`}>
                        {isContacted ? 'Đã liên hệ' : 'Chờ xử lý'}
                      </span>
                    </div>

                    <p className="staff-work-body">
                      <strong>Nội dung / Triệu chứng:</strong>{' '}
                      {item.symptomNote || 'Khách yêu cầu gọi lại tư vấn chung.'}
                    </p>

                    <div className="form-field">
                      <label className="form-label" htmlFor={`reply-${item.id}`}>
                        Ghi chú câu trả lời / giải pháp tư vấn
                      </label>
                      <input
                        id={`reply-${item.id}`}
                        type="text"
                        className="form-control"
                        value={replyDrafts[item.id] ?? item.staffReply ?? ''}
                        onChange={(e) =>
                          setReplyDrafts((prev) => ({ ...prev, [item.id]: e.target.value }))
                        }
                        placeholder="Nhập nội dung đã tư vấn cho bệnh nhân..."
                      />
                    </div>

                    <div className="staff-work-actions">
                      <button
                        type="button"
                        className="btn btn-secondary btn-sm"
                        disabled={busyKey === `consult-${item.id}`}
                        onClick={() => handleUpdateConsultation(item, item.status)}
                      >
                        Lưu ghi chú
                      </button>
                      <button
                        type="button"
                        className="btn btn-primary btn-sm"
                        disabled={busyKey === `consult-${item.id}`}
                        onClick={() => handleUpdateConsultation(item, 'CONTACTED')}
                      >
                        <CheckCircle2 size={15} />
                        <span>{isContacted ? 'Cập nhật Đã liên hệ' : 'Đánh dấu Đã liên hệ'}</span>
                      </button>
                    </div>
                  </article>
                );
              })}
            </div>
          )}
        </div>
      )}

      {/* TAB 2: HÀNG ĐỢI GỌI LẠI (VẮNG MẶT) */}
      {activeTab === 'noshows' && (
        <div className="card">
          <div className="card-header">
            <div>
              <h2 className="card-title">Hàng đợi gọi lại bệnh nhân vắng mặt ({noShows.length})</h2>
              <p className="td-muted">
                Liên hệ được sẽ xếp lùi <strong>+10 số</strong> sau lượt đang khám hiện tại; không liên hệ được sẽ hủy số &amp; mở lại slot.
              </p>
            </div>
          </div>

          {noShows.length === 0 ? (
            <div className="empty-box">Hiện không có bệnh nhân vắng mặt cần CSKH gọi lại.</div>
          ) : (
            <div className="staff-card-list">
              {noShows.map((app) => {
                const id = app.appoinments_id;
                const badge = getStatusBadge(app.status);
                const isPendingCall = app.status === 'NO_SHOW_PENDING_CALL';
                return (
                  <article key={id} className="staff-work-card">
                    <div className="staff-work-top">
                      <div>
                        <strong>#{id} · {app.patientName || 'Bệnh nhân'}</strong>
                        <span className="td-muted" style={{ marginLeft: '10px' }}>
                          {formatDateVN(app.date)} · {formatTimeShort(app.startTime)} · BS. {app.doctorUsername || '--'}
                        </span>
                      </div>
                      <span className={badge.className}>{badge.label}</span>
                    </div>

                    <div className="staff-work-meta">
                      <span>SĐT: <strong><a href={`tel:${app.phone}`}>{app.phone || '--'}</a></strong></span>
                      <span>Thứ tự cũ: <strong>{app.queueOrder ? `#${app.queueOrder}` : '--'}</strong></span>
                      <span>Ghi chú: {app.noShowNote || '--'}</span>
                    </div>

                    {isPendingCall && (
                      <>
                        <input
                          type="text"
                          className="form-control"
                          value={noShowNotes[id] || ''}
                          onChange={(e) =>
                            setNoShowNotes((prev) => ({ ...prev, [id]: e.target.value }))
                          }
                          placeholder="Ghi chú kết quả gọi điện (tùy chọn)..."
                        />
                        <div className="staff-work-actions">
                          <button
                            type="button"
                            className="btn btn-mint btn-sm"
                            disabled={busyKey === `requeue-${id}`}
                            onClick={() => handleRequeueNoShow(app)}
                          >
                            Liên hệ được — Xếp lại sau 10 số
                          </button>
                          <button
                            type="button"
                            className="btn btn-danger-outline btn-sm"
                            disabled={busyKey === `cancel-${id}`}
                            onClick={() => handleCancelNoShow(app)}
                          >
                            Không liên hệ được — Hủy số
                          </button>
                        </div>
                      </>
                    )}
                  </article>
                );
              })}
            </div>
          )}
        </div>
      )}

      {/* TAB 3: ĐƠN THUỐC & KHO THUỐC */}
      {activeTab === 'pharmacy' && (
        <div className="page-stack" style={{ gap: '18px' }}>
          <div className="card">
            <div className="card-header">
              <h2 className="card-title">Đơn thuốc từ Bác sĩ ({prescriptions.length})</h2>
            </div>

            {prescriptions.length === 0 ? (
              <div className="empty-box">Chưa có đơn thuốc nào chờ cấp phát.</div>
            ) : (
              <div className="staff-card-list">
                {prescriptions.map((rec) => {
                  const isDispensed = rec.pharmacyStatus === 'DISPENSED';
                  const items = parsePrescriptionItems(rec.prescriptionItemsJson).filter(
                    (it) => it && it.drugName
                  );
                  return (
                    <article key={rec.medical_id} className="staff-work-card">
                      <div className="staff-work-top">
                        <div>
                          <strong>Đơn #{rec.medical_id} · {rec.patientName || 'Bệnh nhân'}</strong>
                          <span className="td-muted" style={{ marginLeft: '10px' }}>
                            SĐT: <strong>{rec.patientPhone || '--'}</strong> · BS. {rec.doctorName || '--'} · {formatDateVN(rec.examDate || rec.created_at)}
                          </span>
                        </div>
                        <span className={`badge ${isDispensed ? 'badge-completed' : 'badge-empty'}`}>
                          {isDispensed ? 'Đã phát thuốc' : 'Chờ phát thuốc'}
                        </span>
                      </div>

                      <p className="staff-work-body">
                        <strong>Chẩn đoán:</strong> {rec.diagnosis || '--'}
                      </p>

                      {items.length > 0 ? (
                        <div className="table-wrap">
                          <table className="clean-table staff-rx-table">
                            <thead>
                              <tr>
                                <th>Tên thuốc</th>
                                <th style={{ width: '130px' }}>SL / Đơn vị</th>
                                <th>Liều dùng / Cách dùng</th>
                              </tr>
                            </thead>
                            <tbody>
                              {items.map((it, idx) => {
                                const doseParts = [];
                                if (it.morning) doseParts.push(`Sáng ${it.morning}`);
                                if (it.noon) doseParts.push(`Trưa ${it.noon}`);
                                if (it.afternoon) doseParts.push(`Chiều ${it.afternoon}`);
                                if (it.evening) doseParts.push(`Tối ${it.evening}`);
                                const doseText = [doseParts.join(', '), it.usage]
                                  .filter(Boolean)
                                  .join(' — ');
                                return (
                                  <tr key={`${rec.medical_id}-rx-${idx}`}>
                                    <td data-label="Tên thuốc"><strong>{it.drugName}</strong></td>
                                    <td data-label="SL / Đơn vị">
                                      {it.totalQty || '--'} {it.unit || ''}
                                    </td>
                                    <td data-label="Cách dùng">{doseText || '--'}</td>
                                  </tr>
                                );
                              })}
                            </tbody>
                          </table>
                        </div>
                      ) : (
                        <p className="staff-work-body" style={{ whiteSpace: 'pre-wrap' }}>
                          <strong>Đơn thuốc:</strong> {rec.prescription || '--'}
                        </p>
                      )}

                      {rec.followUpDate && (
                        <p className="staff-work-body">
                          <strong>Tái khám:</strong> {formatDateVN(rec.followUpDate)}
                          {rec.followUpTime ? ` lúc ${rec.followUpTime}` : ''}
                          {rec.followUpNote ? ` — ${rec.followUpNote}` : ''}
                        </p>
                      )}

                      <div className="staff-work-actions">
                        <button
                          type="button"
                          className="btn btn-outline-primary btn-sm"
                          onClick={() => setPrintRecord(rec)}
                        >
                          <Printer size={15} />
                          <span>In đơn</span>
                        </button>

                        {!isDispensed ? (
                          <button
                            type="button"
                            className="btn btn-primary btn-sm"
                            disabled={busyKey === `rx-${rec.medical_id}`}
                            onClick={() => handleDispense(rec)}
                          >
                            <CheckCircle2 size={15} />
                            <span>Đã phát thuốc</span>
                          </button>
                        ) : (
                          <span className="td-muted" style={{ alignSelf: 'center' }}>
                            Đã phát bởi {rec.dispensedBy || '--'}
                          </span>
                        )}
                      </div>
                    </article>
                  );
                })}
              </div>
            )}
          </div>

          <div className="card">
            <div className="card-header">
              <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                <Package size={19} color="#244d54" />
                <h2 className="card-title">Danh mục &amp; Kiểm kê kho thuốc ({inventory.length})</h2>
              </div>
            </div>

            <form onSubmit={handleAddMedicine} className="inventory-add-form">
              <input
                type="text"
                className="form-control"
                placeholder="Tên thuốc mới *"
                value={newMed.name}
                onChange={(e) => setNewMed((p) => ({ ...p, name: e.target.value }))}
                required
              />
              <input
                type="text"
                className="form-control"
                placeholder="Đơn vị (Viên/Lọ)"
                value={newMed.unit}
                onChange={(e) => setNewMed((p) => ({ ...p, unit: e.target.value }))}
              />
              <input
                type="number"
                className="form-control"
                min="0"
                placeholder="Số lượng tồn"
                value={newMed.stockQuantity}
                onChange={(e) => setNewMed((p) => ({ ...p, stockQuantity: e.target.value }))}
              />
              <input
                type="number"
                className="form-control"
                min="0"
                placeholder="Ngưỡng cảnh báo"
                value={newMed.lowStockThreshold}
                onChange={(e) => setNewMed((p) => ({ ...p, lowStockThreshold: e.target.value }))}
              />
              <button type="submit" className="btn btn-primary btn-sm" disabled={busyKey === 'add-med'}>
                <Plus size={16} />
                <span>Thêm thuốc</span>
              </button>
            </form>

            <div className="table-wrap" style={{ marginTop: '14px' }}>
              <table className="clean-table">
                <thead>
                  <tr>
                    <th>Tên thuốc</th>
                    <th>Đơn vị</th>
                    <th>Tồn kho</th>
                    <th>Trạng thái</th>
                    <th style={{ textAlign: 'right' }}>Kiểm kê</th>
                  </tr>
                </thead>
                <tbody>
                  {inventory.map((item) => {
                    const low = Number(item.stockQuantity) <= Number(item.lowStockThreshold);
                    return (
                      <tr key={item.id}>
                        <td data-label="Tên thuốc">
                          <strong>{item.name}</strong>
                          {item.note && <div className="td-muted">{item.note}</div>}
                        </td>
                        <td data-label="Đơn vị">{item.unit}</td>
                        <td data-label="Tồn kho"><strong>{item.stockQuantity}</strong></td>
                        <td data-label="Trạng thái">
                          {low ? (
                            <span className="badge badge-cancelled">
                              <AlertTriangle size={12} /> Sắp hết (&le; {item.lowStockThreshold})
                            </span>
                          ) : (
                            <span className="badge badge-completed">Đủ hàng</span>
                          )}
                        </td>
                        <td data-label="Kiểm kê" className="actions-cell">
                          <button
                            type="button"
                            className="btn btn-secondary btn-sm"
                            disabled={busyKey === `med-${item.id}`}
                            onClick={() => handleAdjustStock(item, -1)}
                          >
                            -1
                          </button>
                          <button
                            type="button"
                            className="btn btn-secondary btn-sm"
                            disabled={busyKey === `med-${item.id}`}
                            onClick={() => handleAdjustStock(item, 10)}
                          >
                            +10
                          </button>
                          <button
                            type="button"
                            className="btn btn-danger-outline btn-sm"
                            disabled={busyKey === `del-${item.id}`}
                            onClick={() => handleDeleteMedicine(item)}
                            title="Xóa thuốc"
                          >
                            <Trash2 size={14} />
                          </button>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}

      {printRecord && (
        <MedicalDocumentPrintModal
          record={printRecord}
          appointment={null}
          onClose={() => setPrintRecord(null)}
        />
      )}
    </div>
  );
}
