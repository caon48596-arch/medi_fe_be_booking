import React, { useEffect, useState } from 'react';
import { CheckCircle2, Plus, Syringe, Trash2, X } from 'lucide-react';
import { childApi } from '../services/api';
import { formatDateVN, getTodayVN } from '../utils/formatters';

export default function ChildVaccinationModal({ childId, childName, onClose, showToast }) {
  const [items, setItems] = useState([]);
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [form, setForm] = useState({
    vaccineName: '',
    doseNumber: '',
    scheduledDate: '',
    administeredDate: '',
    status: 'PLANNED',
    notes: '',
  });

  const loadVaccinations = async (isCancelled = () => false) => {
    setLoading(true);
    try {
      const res = await childApi.listVaccinations(childId);
      if (isCancelled()) return;
      setItems(Array.isArray(res.data) ? res.data : []);
    } catch (err) {
      if (isCancelled()) return;
      showToast?.(err.message || 'Không tải được lịch tiêm chủng của bé.', 'error');
    } finally {
      if (!isCancelled()) {
        setLoading(false);
      }
    }
  };

  useEffect(() => {
    if (!childId) return undefined;
    let cancelled = false;
    loadVaccinations(() => cancelled);
    return () => {
      cancelled = true;
    };
  }, [childId]);

  const handleAdd = async (e) => {
    e.preventDefault();
    if (!form.vaccineName.trim()) {
      showToast?.('Vui lòng nhập tên vắc-xin.', 'error');
      return;
    }
    setSaving(true);
    try {
      await childApi.createVaccination(childId, {
        vaccineName: form.vaccineName.trim(),
        doseNumber: form.doseNumber.trim(),
        scheduledDate: form.scheduledDate || null,
        administeredDate: form.administeredDate || null,
        status: form.status,
        notes: form.notes.trim(),
      });
      setForm({
        vaccineName: '',
        doseNumber: '',
        scheduledDate: '',
        administeredDate: '',
        status: 'PLANNED',
        notes: '',
      });
      await loadVaccinations();
      showToast?.('Đã lưu mũi tiêm vào lịch tiêm chủng.');
    } catch (err) {
      showToast?.(err.message || 'Không thể lưu mũi tiêm.', 'error');
    } finally {
      setSaving(false);
    }
  };

  const handleToggleDone = async (item) => {
    const nextStatus = item.status === 'DONE' ? 'PLANNED' : 'DONE';
    const todayIso = getTodayVN();
    try {
      await childApi.updateVaccination(childId, item.id, {
        status: nextStatus,
        administeredDate:
          nextStatus === 'DONE' ? item.administeredDate || todayIso : null,
      });
      await loadVaccinations();
      showToast?.(
        nextStatus === 'DONE' ? 'Đã đánh dấu đã tiêm.' : 'Đã chuyển về trạng thái dự kiến.'
      );
    } catch (err) {
      showToast?.(err.message || 'Không thể cập nhật mũi tiêm.', 'error');
    }
  };

  const handleDelete = async (item) => {
    if (!window.confirm(`Xóa mũi tiêm "${item.vaccineName}"?`)) return;
    try {
      await childApi.deleteVaccination(childId, item.id);
      await loadVaccinations();
      showToast?.('Đã xóa mũi tiêm.');
    } catch (err) {
      showToast?.(err.message || 'Không thể xóa mũi tiêm.', 'error');
    }
  };

  return (
    <div className="modal-backdrop" role="dialog" aria-modal="true">
      <div className="modal-card" style={{ maxWidth: '680px' }}>
        <div className="modal-header">
          <h3 className="modal-title" style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
            <Syringe size={18} color="#244d54" />
            <span>Lịch tiêm chủng • {childName || `Bé #${childId}`}</span>
          </h3>
          <button type="button" className="modal-close" onClick={onClose} aria-label="Đóng">
            <X size={18} />
          </button>
        </div>

        <form onSubmit={handleAdd} className="form-stack" style={{ marginBottom: '18px' }}>
          <div className="form-grid-2">
            <div className="form-field">
              <label className="form-label" htmlFor="vacNameInput">Tên vắc-xin *</label>
              <input
                id="vacNameInput"
                type="text"
                className="form-control"
                value={form.vaccineName}
                onChange={(e) => setForm({ ...form, vaccineName: e.target.value })}
                placeholder="Ví dụ: 6 trong 1, Sởi - Rubella..."
                required
              />
            </div>

            <div className="form-field">
              <label className="form-label" htmlFor="vacDoseInput">Mũi / Liều</label>
              <input
                id="vacDoseInput"
                type="text"
                className="form-control"
                value={form.doseNumber}
                onChange={(e) => setForm({ ...form, doseNumber: e.target.value })}
                placeholder="Ví dụ: Mũi 1, Nhắc lại..."
              />
            </div>

            <div className="form-field">
              <label className="form-label" htmlFor="vacScheduledDate">Ngày dự kiến</label>
              <input
                id="vacScheduledDate"
                type="date"
                className="form-control"
                value={form.scheduledDate}
                onChange={(e) => setForm({ ...form, scheduledDate: e.target.value })}
              />
            </div>

            <div className="form-field">
              <label className="form-label" htmlFor="vacAdministeredDate">Ngày đã tiêm</label>
              <input
                id="vacAdministeredDate"
                type="date"
                className="form-control"
                value={form.administeredDate}
                onChange={(e) => {
                  const val = e.target.value;
                  setForm({
                    ...form,
                    administeredDate: val,
                    status: val ? 'DONE' : form.status,
                  });
                }}
              />
            </div>

            <div className="form-field">
              <label className="form-label" htmlFor="vacStatusSelect">Trạng thái</label>
              <select
                id="vacStatusSelect"
                className="form-control"
                value={form.status}
                onChange={(e) => setForm({ ...form, status: e.target.value })}
              >
                <option value="PLANNED">Dự kiến tiêm</option>
                <option value="DONE">Đã tiêm</option>
              </select>
            </div>

            <div className="form-field">
              <label className="form-label" htmlFor="vacNotesInput">Ghi chú</label>
              <input
                id="vacNotesInput"
                type="text"
                className="form-control"
                value={form.notes}
                onChange={(e) => setForm({ ...form, notes: e.target.value })}
                placeholder="Cơ sở tiêm, phản ứng sau tiêm..."
              />
            </div>
          </div>

          <div style={{ display: 'flex', justifyContent: 'flex-end' }}>
            <button type="submit" className="btn btn-primary btn-sm" disabled={saving}>
              <Plus size={14} />
              <span>{saving ? 'Đang lưu...' : 'Thêm mũi tiêm'}</span>
            </button>
          </div>
        </form>

        {loading ? (
          <div className="empty-box">Đang tải lịch tiêm chủng...</div>
        ) : items.length === 0 ? (
          <div className="empty-box">
            Chưa có mũi tiêm nào được ghi nhận. Phụ huynh hoặc bác sĩ tự nhập thông tin tiêm chủng thực tế của bé.
          </div>
        ) : (
          <div className="table-wrap">
            <table className="clean-table">
              <thead>
                <tr>
                  <th>Vắc-xin</th>
                  <th>Ngày dự kiến / Đã tiêm</th>
                  <th>Trạng thái</th>
                  <th>Ghi chú</th>
                  <th style={{ textAlign: 'right' }}>Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {items.map((item) => (
                  <tr key={item.id}>
                    <td data-label="Vắc-xin">
                      <strong>{item.vaccineName}</strong>
                      {item.doseNumber && <div className="td-muted">{item.doseNumber}</div>}
                    </td>
                    <td data-label="Ngày">
                      <div>Dự kiến: {formatDateVN(item.scheduledDate)}</div>
                      <div className="td-muted">Đã tiêm: {formatDateVN(item.administeredDate)}</div>
                    </td>
                    <td data-label="Trạng thái">
                      {item.status === 'DONE' ? (
                        <span className="badge badge-completed">Đã tiêm</span>
                      ) : (
                        <span className="badge badge-empty">Dự kiến</span>
                      )}
                    </td>
                    <td data-label="Ghi chú">
                      <div>{item.notes || '--'}</div>
                      {item.recordedBy && (
                        <div className="td-muted">Nhập bởi: {item.recordedBy}</div>
                      )}
                    </td>
                    <td className="actions-cell">
                      <button
                        type="button"
                        className="btn btn-outline-primary btn-sm"
                        onClick={() => handleToggleDone(item)}
                      >
                        <CheckCircle2 size={13} />
                        <span>{item.status === 'DONE' ? 'Chuyển dự kiến' : 'Đã tiêm'}</span>
                      </button>
                      <button
                        type="button"
                        className="btn btn-danger btn-sm"
                        onClick={() => handleDelete(item)}
                        title="Xóa mũi tiêm"
                      >
                        <Trash2 size={13} />
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        <div className="modal-footer">
          <button type="button" className="btn btn-secondary btn-sm" onClick={onClose}>
            Đóng
          </button>
        </div>
      </div>
    </div>
  );
}
