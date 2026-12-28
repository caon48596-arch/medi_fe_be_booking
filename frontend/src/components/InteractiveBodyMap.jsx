import React, { useRef, useState } from 'react';
import { ArrowRight, Baby, Check, User, X } from 'lucide-react';
import { BODY_MAPS } from '../constants/bodyMapRegions';

export default function InteractiveBodyMap({ onBookSpecialty }) {
  const [mode, setMode] = useState('adult');
  const [selectedIds, setSelectedIds] = useState([]);
  const [focusedId, setFocusedId] = useState(null);

  // Hiệu ứng kéo nghiêng 3D nhẹ trên ảnh WebP (không cần Three.js).
  // Lưu ý: Để xoay trọn 360° nhìn thấy cả mặt sau lưng cần tích hợp file model 3D (.glb) riêng.
  const [tilt, setTilt] = useState({ x: 0, y: 0 });
  const [isDragging, setIsDragging] = useState(false);
  const dragRef = useRef({ active: false, startX: 0, startY: 0, pointerId: null });

  const currentMap = BODY_MAPS[mode] || BODY_MAPS.adult;
  const focusedRegion =
    currentMap.regions.find((r) => r.id === focusedId) || null;
  const selectedRegions = currentMap.regions.filter((r) =>
    selectedIds.includes(r.id)
  );

  const handleSwitchMode = (nextMode) => {
    setMode(nextMode);
    setSelectedIds([]);
    setFocusedId(null);
    setTilt({ x: 0, y: 0 });
  };

  const handleToggleRegion = (regionId) => {
    setFocusedId(regionId);
    setSelectedIds((prev) =>
      prev.includes(regionId)
        ? prev.filter((id) => id !== regionId)
        : [...prev, regionId]
    );
  };

  const handleRemoveSelected = (regionId) => {
    setSelectedIds((prev) => prev.filter((id) => id !== regionId));
    if (focusedId === regionId) {
      setFocusedId(null);
    }
  };

  const handleBook = () => {
    const primarySpecialty =
      selectedRegions[0]?.specialtyId ||
      focusedRegion?.specialtyId ||
      currentMap.defaultSpecialty;
    onBookSpecialty?.({
      specialtyId: primarySpecialty,
      regions: selectedRegions.map((r) => r.name),
    });
  };

  const handlePointerDown = (e) => {
    if (e.target.closest('button')) return;
    dragRef.current = {
      active: true,
      startX: e.clientX,
      startY: e.clientY,
      pointerId: e.pointerId,
    };
    setIsDragging(true);
    try {
      e.currentTarget.setPointerCapture(e.pointerId);
    } catch {
      // Ignore capture errors on older mobile browsers
    }
  };

  const handlePointerMove = (e) => {
    if (!dragRef.current.active) return;
    const dx = e.clientX - dragRef.current.startX;
    const dy = e.clientY - dragRef.current.startY;
    const rotateY = Math.max(-26, Math.min(26, dx * 0.18));
    const rotateX = Math.max(-10, Math.min(10, -dy * 0.08));
    setTilt({ x: rotateX, y: rotateY });
  };

  const handlePointerEnd = (e) => {
    if (!dragRef.current.active) return;
    dragRef.current.active = false;
    setIsDragging(false);
    setTilt({ x: 0, y: 0 });
    try {
      if (dragRef.current.pointerId != null) {
        e.currentTarget.releasePointerCapture(dragRef.current.pointerId);
      }
    } catch {
      // Ignore release errors
    }
  };

  const branch = focusedRegion?.branch;
  const polyPoints = focusedRegion
    ? `${focusedRegion.left},${focusedRegion.top} ${branch.midX},${branch.midY} ${branch.endX},${branch.endY}`
    : '';

  return (
    <section
      className="clinic-bodymap clinic-bodymap--single"
      aria-labelledby="bodymap-title"
    >
      <div className="clinic-bodymap-head-row clinic-bodymap-head-row--compact">
        <div className="clinic-bodymap-head">
          <h2 id="bodymap-title" className="clinic-bodymap-title clinic-bodymap-title--compact">
            Bạn đang khó chịu ở vùng nào?
          </h2>
        </div>

        <div className="clinic-bodymap-toggle" role="tablist" aria-label="Chọn đối tượng khám">
          <button
            type="button"
            role="tab"
            aria-selected={mode === 'adult'}
            className={`bodymap-toggle-btn ${mode === 'adult' ? 'is-active' : ''}`}
            onClick={() => handleSwitchMode('adult')}
          >
            <User size={15} aria-hidden="true" />
            <span>Người lớn</span>
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={mode === 'child'}
            className={`bodymap-toggle-btn ${mode === 'child' ? 'is-active' : ''}`}
            onClick={() => handleSwitchMode('child')}
          >
            <Baby size={15} aria-hidden="true" />
            <span>Trẻ em</span>
          </button>
        </div>
      </div>

      {/* Khung trung tâm duy nhất: Ảnh WebP kéo nghiêng 3D + Chấm tích chọn trực tiếp */}
      <div
        className={`clinic-bodymap-stage clinic-bodymap-img-stage clinic-bodymap-stage--compact ${
          isDragging ? 'is-dragging' : ''
        }`}
        onPointerDown={handlePointerDown}
        onPointerMove={handlePointerMove}
        onPointerUp={handlePointerEnd}
        onPointerCancel={handlePointerEnd}
      >
        <div
          className={`clinic-bodymap-media-wrap clinic-bodymap-tilt-layer ${
            isDragging ? 'is-dragging' : ''
          }`}
          style={{
            transform: `perspective(900px) rotateX(${tilt.x}deg) rotateY(${tilt.y}deg)`,
          }}
        >
          <img
            key={currentMap.image}
            src={currentMap.image}
            alt={currentMap.alt}
            className="clinic-bodymap-img"
            width="720"
            height="960"
            loading="eager"
            decoding="async"
            draggable="false"
          />

          {focusedRegion && (
            <>
              <svg
                className="bodymap-branch-svg"
                viewBox="0 0 100 100"
                preserveAspectRatio="none"
                aria-hidden="true"
              >
                <polyline
                  points={polyPoints}
                  fill="none"
                  stroke="#f59e0b"
                  strokeWidth="0.9"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                />
                <circle cx={branch.endX} cy={branch.endY} r="1.4" fill="#f59e0b" />
              </svg>

              <div
                className={`bodymap-branch-label ${
                  branch.align === 'right' ? 'is-right' : 'is-left'
                }`}
                style={{ top: `${branch.endY}%` }}
                aria-live="polite"
              >
                <strong>{focusedRegion.shortLabel}</strong>
                <span>{focusedRegion.symptoms}</span>
              </div>
            </>
          )}

          {currentMap.regions.map((region) => {
            const isSelected = selectedIds.includes(region.id);
            const isFocused = focusedId === region.id;
            return (
              <button
                key={region.id}
                type="button"
                className={`css-hotspot ${isSelected ? 'is-selected' : ''} ${
                  isFocused ? 'is-active' : ''
                }`}
                style={{ top: `${region.top}%`, left: `${region.left}%` }}
                aria-label={`${isSelected ? 'Bỏ chọn' : 'Chọn'} ${region.name}`}
                aria-pressed={isSelected}
                onMouseEnter={() => setFocusedId(region.id)}
                onFocus={() => setFocusedId(region.id)}
                onClick={(e) => {
                  e.stopPropagation();
                  handleToggleRegion(region.id);
                }}
              >
                <span className="css-hotspot-pulse" aria-hidden="true" />
                <span className="css-hotspot-core" aria-hidden="true">
                  {isSelected && <Check size={13} strokeWidth={3.2} />}
                </span>
              </button>
            );
          })}
        </div>
      </div>

      {/* Bảng tóm tắt vùng đã chọn gọn gàng, thân thiện người lớn tuổi */}
      <div className="bodymap-summary-panel" aria-live="polite">
        {selectedRegions.length === 0 ? (
          <div className="bodymap-summary-empty-row">
            <p className="bodymap-summary-empty">
              Chạm vào vùng đang khó chịu trên hình để chọn
            </p>
            <button
              type="button"
              className="btn btn-mint bodymap-summary-cta"
              onClick={handleBook}
            >
              <span>Đặt lịch khám ngay</span>
              <ArrowRight size={17} aria-hidden="true" />
            </button>
          </div>
        ) : (
          <>
            <div className="bodymap-summary-head">
              <span className="bodymap-summary-title">
                Đã chọn {selectedRegions.length} vùng cần khám
              </span>
              {selectedRegions.length > 1 && (
                <button
                  type="button"
                  className="bodymap-summary-clear"
                  onClick={() => {
                    setSelectedIds([]);
                    setFocusedId(null);
                  }}
                >
                  Bỏ chọn tất cả
                </button>
              )}
            </div>

            <ul className="bodymap-summary-list">
              {selectedRegions.map((region) => (
                <li key={region.id} className="bodymap-summary-row">
                  <div className="bodymap-summary-info">
                    <strong className="bodymap-summary-name">{region.name}</strong>
                    <span className="bodymap-summary-symptom">{region.symptoms}</span>
                  </div>
                  <button
                    type="button"
                    className="bodymap-summary-remove"
                    onClick={() => handleRemoveSelected(region.id)}
                    aria-label={`Bỏ chọn ${region.name}`}
                    title={`Bỏ chọn ${region.name}`}
                  >
                    <X size={16} aria-hidden="true" />
                  </button>
                </li>
              ))}
            </ul>

            <button
              type="button"
              className="btn btn-mint bodymap-summary-cta bodymap-summary-cta--full"
              onClick={handleBook}
            >
              <span>Đặt lịch khám ngay</span>
              <ArrowRight size={17} aria-hidden="true" />
            </button>
          </>
        )}
      </div>
    </section>
  );
}
