import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  AlertCircle,
  AlertTriangle,
  CheckCircle2,
  Eye,
  EyeOff,
  HelpCircle,
  Loader2,
  RefreshCw,
  ScanSearch,
  Sparkles,
  Upload,
  UserCheck,
  Users,
  X,
} from 'lucide-react';
import { faceAttendanceApi } from '../../services/api/faceAttendanceApi';
import type {
  AiMatchItem,
  FaceAttendanceResultResponse,
} from '../../services/types/face';

export interface SessionStudentLookup {
  studentCode?: string;
  fullName?: string;
}

interface FaceAttendanceModalProps {
  isOpen: boolean;
  onClose: () => void;
  courseId: number;
  sessionId: number;
  sessionTitle?: string;
  studentsMap?: Record<number, SessionStudentLookup>;
  onAttendanceUpdated?: (result: FaceAttendanceResultResponse) => void;
  onManualConfirmStudent?: (studentId: number, match: AiMatchItem) => Promise<void> | void;
}

interface ImageDimensions {
  naturalWidth: number;
  naturalHeight: number;
  clientWidth: number;
  clientHeight: number;
}

export const FaceAttendanceModal: React.FC<FaceAttendanceModalProps> = ({
  isOpen,
  onClose,
  courseId,
  sessionId,
  sessionTitle,
  studentsMap = {},
  onAttendanceUpdated,
  onManualConfirmStudent,
}) => {
  const [imageFile, setImageFile] = useState<File | null>(null);
  const [previewUrl, setPreviewUrl] = useState<string | null>(null);
  const [isDragging, setIsDragging] = useState(false);

  const [scanning, setScanning] = useState(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [result, setResult] = useState<FaceAttendanceResultResponse | null>(null);

  const [showOverlay, setShowOverlay] = useState(true);
  const [hoveredFaceIndex, setHoveredFaceIndex] = useState<number | null>(null);
  const [imgDims, setImgDims] = useState<ImageDimensions | null>(null);

  const [confirmingStudentIds, setConfirmingStudentIds] = useState<Record<number, boolean>>({});
  const [manuallyConfirmedIds, setManuallyConfirmedIds] = useState<Record<number, boolean>>({});

  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const imgRef = useRef<HTMLImageElement | null>(null);

  const updateImageDimensions = useCallback(() => {
    const img = imgRef.current;
    if (!img || !img.naturalWidth || !img.clientWidth) return;
    setImgDims({
      naturalWidth: img.naturalWidth,
      naturalHeight: img.naturalHeight,
      clientWidth: img.clientWidth,
      clientHeight: img.clientHeight,
    });
  }, []);

  const resetState = useCallback(() => {
    setPreviewUrl((prev) => {
      if (prev) URL.revokeObjectURL(prev);
      return null;
    });
    setImageFile(null);
    setScanning(false);
    setErrorMsg(null);
    setResult(null);
    setHoveredFaceIndex(null);
    setImgDims(null);
    setConfirmingStudentIds({});
    setManuallyConfirmedIds({});
  }, []);

  useEffect(() => {
    if (!isOpen) {
      resetState();
    }
  }, [isOpen, resetState]);

  useEffect(() => {
    window.addEventListener('resize', updateImageDimensions);
    return () => window.removeEventListener('resize', updateImageDimensions);
  }, [updateImageDimensions]);

  useEffect(() => {
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape' && isOpen && !scanning) {
        onClose();
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, scanning, onClose]);

  if (!isOpen) return null;

  const handleSelectFile = (file?: File) => {
    if (!file) return;
    if (!file.type.startsWith('image/')) {
      setErrorMsg('Vui lòng chọn tệp hình ảnh hợp lệ (JPG, PNG, WEBP).');
      return;
    }
    if (file.size > 10 * 1024 * 1024) {
      setErrorMsg('Dung lượng ảnh lớp học tối đa là 10MB.');
      return;
    }

    setPreviewUrl((prev) => {
      if (prev) URL.revokeObjectURL(prev);
      return URL.createObjectURL(file);
    });
    setImageFile(file);
    setResult(null);
    setErrorMsg(null);
    setManuallyConfirmedIds({});
  };

  const handleRecognize = async () => {
    if (!imageFile || scanning) return;
    setScanning(true);
    setErrorMsg(null);

    try {
      const res = await faceAttendanceApi.recognizeSessionAttendance(
        courseId,
        sessionId,
        imageFile,
        imageFile.name || 'class-attendance.jpg',
      );
      setResult(res);
      onAttendanceUpdated?.(res);
    } catch (err: unknown) {
      const axiosErr = err as { response?: { data?: { message?: string; detail?: string } }; message?: string };
      const message =
        axiosErr?.response?.data?.message ||
        axiosErr?.response?.data?.detail ||
        axiosErr?.message ||
        'Không thể nhận diện khuôn mặt từ ảnh này. Vui lòng thử lại hoặc điểm danh thủ công.';
      setErrorMsg(message);
    } finally {
      setScanning(false);
    }
  };

  const handleConfirmUncertain = async (match: AiMatchItem) => {
    const studentId = match.externalStudentId;
    if (!studentId || !onManualConfirmStudent) return;

    setConfirmingStudentIds((prev) => ({ ...prev, [studentId]: true }));
    try {
      await onManualConfirmStudent(studentId, match);
      setManuallyConfirmedIds((prev) => ({ ...prev, [studentId]: true }));
    } finally {
      setConfirmingStudentIds((prev) => ({ ...prev, [studentId]: false }));
    }
  };

  const scaleX = imgDims ? imgDims.clientWidth / imgDims.naturalWidth : 1;
  const scaleY = imgDims ? imgDims.clientHeight / imgDims.naturalHeight : 1;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 p-4 backdrop-blur-xs">
      <div
        className="flex max-h-[90vh] w-full max-w-5xl flex-col overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-2xl"
        role="dialog"
        aria-modal="true"
      >
        {/* Top Bar */}
        <div className="flex items-center justify-between border-b border-slate-100 bg-slate-50/70 px-6 py-4">
          <div className="flex items-center gap-3">
            <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-indigo-600/10 text-indigo-600">
              <ScanSearch className="h-5 w-5" />
            </div>
            <div>
              <div className="flex items-center gap-2">
                <h3 className="text-base font-semibold text-slate-900">
                  Điểm danh tự động bằng nhận diện khuôn mặt
                </h3>
                <span className="inline-flex items-center gap-1 rounded-full bg-indigo-50 px-2.5 py-0.5 text-[11px] font-medium text-indigo-700 ring-1 ring-inset ring-indigo-600/20">
                  <Sparkles className="h-3 w-3" /> InsightFace AI
                </span>
              </div>
              <p className="mt-0.5 text-xs text-slate-500">
                {sessionTitle ? sessionTitle : `Khóa học #${courseId} • Buổi học #${sessionId}`}
              </p>
            </div>
          </div>

          <button
            type="button"
            onClick={onClose}
            disabled={scanning}
            className="rounded-lg p-1.5 text-slate-400 transition hover:bg-slate-200/60 hover:text-slate-600 disabled:opacity-50"
          >
            <X className="h-5 w-5" />
          </button>
        </div>

        {/* Main Content Grid */}
        <div className="grid flex-1 grid-cols-1 overflow-y-auto lg:grid-cols-12">
          {/* Left Column: Image Upload + Bounding Box Overlay */}
          <div className="flex flex-col justify-between border-b border-slate-100 bg-slate-50/40 p-6 lg:col-span-7 lg:border-b-0 lg:border-r">
            <div className="space-y-3">
              <div className="flex items-center justify-between">
                <span className="text-xs font-semibold uppercase tracking-wider text-slate-500">
                  Ảnh chụp lớp học
                </span>
                <div className="flex items-center gap-2">
                  {result && result.reviewRequiredMatches.length > 0 && (
                    <button
                      type="button"
                      onClick={() => setShowOverlay((v) => !v)}
                      className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-2.5 py-1 text-xs font-medium text-slate-600 transition hover:bg-slate-50"
                    >
                      {showOverlay ? (
                        <>
                          <EyeOff className="h-3.5 w-3.5" /> Ẩn khung AI
                        </>
                      ) : (
                        <>
                          <Eye className="h-3.5 w-3.5" /> Hiện khung AI
                        </>
                      )}
                    </button>
                  )}
                  {previewUrl && !scanning && (
                    <button
                      type="button"
                      onClick={() => fileInputRef.current?.click()}
                      className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-2.5 py-1 text-xs font-medium text-slate-700 transition hover:bg-slate-50"
                    >
                      <RefreshCw className="h-3.5 w-3.5" /> Đổi ảnh khác
                    </button>
                  )}
                </div>
              </div>

              {!previewUrl ? (
                <div
                  onDragOver={(e) => {
                    e.preventDefault();
                    setIsDragging(true);
                  }}
                  onDragLeave={() => setIsDragging(false)}
                  onDrop={(e) => {
                    e.preventDefault();
                    setIsDragging(false);
                    handleSelectFile(e.dataTransfer.files?.[0]);
                  }}
                  onClick={() => fileInputRef.current?.click()}
                  className={`flex min-h-[320px] cursor-pointer flex-col items-center justify-center rounded-2xl border-2 border-dashed p-8 text-center transition ${
                    isDragging
                      ? 'border-indigo-500 bg-indigo-50/60'
                      : 'border-slate-300 bg-white hover:border-indigo-400 hover:bg-indigo-50/20'
                  }`}
                >
                  <div className="mb-3 flex h-12 w-12 items-center justify-center rounded-full bg-indigo-50 text-indigo-600">
                    <Upload className="h-6 w-6" />
                  </div>
                  <p className="text-sm font-semibold text-slate-800">
                    Tải lên ảnh chụp toàn cảnh lớp học
                  </p>
                  <p className="mt-1 max-w-sm text-xs text-slate-500">
                    Kéo thả hoặc nhấn để chọn ảnh (JPG, PNG, WEBP, tối đa 10MB). Hệ thống tự động
                    đối chiếu với học viên đang ghi danh trong lớp.
                  </p>
                </div>
              ) : (
                <div className="relative flex items-center justify-center overflow-hidden rounded-2xl border border-slate-200 bg-slate-950 p-2">
                  <div className="relative inline-block">
                    <img
                      ref={imgRef}
                      src={previewUrl}
                      alt="Ảnh điểm danh lớp học"
                      onLoad={updateImageDimensions}
                      className="max-h-[400px] w-auto rounded-lg object-contain"
                    />

                    {/* Bounding Box Overlay cho các khuôn mặt cần rà soát */}
                    {result &&
                      showOverlay &&
                      imgDims &&
                      result.reviewRequiredMatches.map((item) => {
                        if (!item.bbox || item.bbox.length < 4) return null;
                        const [x1, y1, x2, y2] = item.bbox;
                        const left = x1 * scaleX;
                        const top = y1 * scaleY;
                        const width = (x2 - x1) * scaleX;
                        const height = (y2 - y1) * scaleY;

                        const isUncertain = item.status === 'UNCERTAIN';
                        const isHighlighted = hoveredFaceIndex === item.faceIndex;

                        return (
                          <div
                            key={item.faceIndex}
                            onMouseEnter={() => setHoveredFaceIndex(item.faceIndex)}
                            onMouseLeave={() => setHoveredFaceIndex(null)}
                            style={{ left, top, width, height }}
                            className={`absolute rounded-md border-2 transition-all ${
                              isUncertain
                                ? 'border-amber-400 bg-amber-400/10'
                                : 'border-rose-500 bg-rose-500/10'
                            } ${isHighlighted ? 'ring-2 ring-white scale-[1.02]' : ''}`}
                          >
                            <span
                              className={`absolute -top-5 left-0 whitespace-nowrap rounded px-1.5 py-0.5 text-[10px] font-semibold text-white shadow-xs ${
                                isUncertain ? 'bg-amber-500' : 'bg-rose-600'
                              }`}
                            >
                              {isUncertain
                                ? `${item.studentCode || 'Nghi ngờ'} (${
                                    item.similarity ? `${(item.similarity * 100).toFixed(0)}%` : '?'
                                  })`
                                : `Chưa rõ #${item.faceIndex + 1}`}
                            </span>
                          </div>
                        );
                      })}
                  </div>

                  {scanning && (
                    <div className="absolute inset-0 flex flex-col items-center justify-center bg-slate-950/70 text-white backdrop-blur-xs">
                      <Loader2 className="h-8 w-8 animate-spin text-indigo-400" />
                      <p className="mt-3 text-sm font-medium">
                        Đang phân tích khuôn mặt & đồng bộ điểm danh...
                      </p>
                      <p className="mt-1 text-xs text-slate-300">
                        Quá trình thường mất 1–3 giây tùy số lượng học viên
                      </p>
                    </div>
                  )}
                </div>
              )}

              <input
                ref={fileInputRef}
                type="file"
                accept="image/jpeg,image/png,image/webp"
                className="hidden"
                onChange={(e) => handleSelectFile(e.target.files?.[0])}
              />
            </div>

            {errorMsg && (
              <div className="mt-4 flex items-start gap-2.5 rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-xs text-rose-700">
                <AlertCircle className="mt-0.5 h-4 w-4 shrink-0 text-rose-600" />
                <div>
                  <p className="font-semibold">Lỗi xử lý nhận diện</p>
                  <p className="mt-0.5">{errorMsg}</p>
                </div>
              </div>
            )}
          </div>

          {/* Right Column: Recognition Metrics & Review Queue */}
          <div className="flex flex-col p-6 lg:col-span-5">
            {!result ? (
              <div className="flex flex-1 flex-col items-center justify-center rounded-2xl border border-dashed border-slate-200 bg-slate-50/50 p-6 text-center">
                <Users className="h-9 w-9 text-slate-300" />
                <p className="mt-3 text-sm font-medium text-slate-700">
                  Chưa có dữ liệu quét điểm danh
                </p>
                <p className="mt-1 text-xs text-slate-500">
                  Tải ảnh lớp học bên trái và nhấn{' '}
                  <span className="font-semibold text-slate-700">Bắt đầu nhận diện</span> để hệ
                  thống tự động đánh dấu có mặt.
                </p>
              </div>
            ) : (
              <div className="space-y-5">
                {/* 3 KPI Summary Cards */}
                <div className="grid grid-cols-3 gap-2.5">
                  <div className="rounded-xl border border-slate-200 bg-slate-50/70 p-3">
                    <p className="text-[11px] font-medium text-slate-500">Phát hiện</p>
                    <p className="mt-1 text-xl font-bold text-slate-900">
                      {result.detectedFacesCount}
                    </p>
                    <p className="text-[10px] text-slate-400">khuôn mặt</p>
                  </div>
                  <div className="rounded-xl border border-emerald-200 bg-emerald-50/60 p-3">
                    <p className="text-[11px] font-medium text-emerald-700">Tự động khớp</p>
                    <p className="mt-1 text-xl font-bold text-emerald-700">
                      {result.autoMarkedStudentIds.length}
                    </p>
                    <p className="text-[10px] text-emerald-600">đã lưu PRESENT</p>
                  </div>
                  <div className="rounded-xl border border-amber-200 bg-amber-50/60 p-3">
                    <p className="text-[11px] font-medium text-amber-700">Cần rà soát</p>
                    <p className="mt-1 text-xl font-bold text-amber-700">
                      {result.reviewRequiredMatches.length}
                    </p>
                    <p className="text-[10px] text-amber-600">nghi ngờ / lạ</p>
                  </div>
                </div>

                {/* Section 1: Auto Marked Students */}
                <div>
                  <h4 className="flex items-center gap-1.5 text-xs font-semibold uppercase tracking-wider text-emerald-700">
                    <CheckCircle2 className="h-3.5 w-3.5" />
                    Đã tự động điểm danh ({result.autoMarkedStudentIds.length})
                  </h4>
                  {result.autoMarkedStudentIds.length === 0 ? (
                    <p className="mt-2 rounded-xl border border-slate-100 bg-slate-50 px-3 py-2.5 text-xs text-slate-500">
                      Không có khuôn mặt nào đạt ngưỡng tự động khớp (&ge; 55%).
                    </p>
                  ) : (
                    <div className="mt-2 max-h-36 space-y-1.5 overflow-y-auto pr-1">
                      {result.autoMarkedStudentIds.map((stuId) => {
                        const info = studentsMap[stuId];
                        return (
                          <div
                            key={stuId}
                            className="flex items-center justify-between rounded-xl border border-emerald-100 bg-emerald-50/40 px-3 py-2 text-xs"
                          >
                            <div>
                              <p className="font-medium text-slate-800">
                                {info?.fullName || `Học viên #${stuId}`}
                              </p>
                              {info?.studentCode && (
                                <p className="font-mono text-[11px] text-slate-500">
                                  {info.studentCode}
                                </p>
                              )}
                            </div>
                            <span className="rounded-full bg-emerald-100 px-2 py-0.5 text-[11px] font-semibold text-emerald-700">
                              Có mặt
                            </span>
                          </div>
                        );
                      })}
                    </div>
                  )}
                </div>

                {/* Section 2: Manual Review Queue */}
                <div>
                  <h4 className="flex items-center gap-1.5 text-xs font-semibold uppercase tracking-wider text-amber-700">
                    <AlertTriangle className="h-3.5 w-3.5" />
                    Cần giảng viên kiểm tra ({result.reviewRequiredMatches.length})
                  </h4>

                  {result.reviewRequiredMatches.length === 0 ? (
                    <p className="mt-2 rounded-xl border border-slate-100 bg-slate-50 px-3 py-2.5 text-xs text-slate-500">
                      Tất cả khuôn mặt phát hiện đều đã được xử lý tự động.
                    </p>
                  ) : (
                    <div className="mt-2 max-h-52 space-y-2 overflow-y-auto pr-1">
                      {result.reviewRequiredMatches.map((match) => {
                        const isUncertain = match.status === 'UNCERTAIN';
                        const stuId = match.externalStudentId;
                        const info = stuId ? studentsMap[stuId] : undefined;
                        const isConfirmed = stuId ? manuallyConfirmedIds[stuId] : false;
                        const isConfirming = stuId ? confirmingStudentIds[stuId] : false;

                        return (
                          <div
                            key={match.faceIndex}
                            onMouseEnter={() => setHoveredFaceIndex(match.faceIndex)}
                            onMouseLeave={() => setHoveredFaceIndex(null)}
                            className={`rounded-xl border p-3 text-xs transition ${
                              hoveredFaceIndex === match.faceIndex
                                ? 'border-indigo-400 bg-indigo-50/30'
                                : isUncertain
                                ? 'border-amber-200 bg-amber-50/30'
                                : 'border-rose-200 bg-rose-50/30'
                            }`}
                          >
                            <div className="flex items-start justify-between gap-2">
                              <div>
                                <div className="flex items-center gap-1.5">
                                  {isUncertain ? (
                                    <span className="inline-flex items-center gap-1 rounded bg-amber-100 px-1.5 py-0.5 text-[10px] font-semibold text-amber-800">
                                      Nghi ngờ •{' '}
                                      {match.similarity
                                        ? `${(match.similarity * 100).toFixed(1)}%`
                                        : 'N/A'}
                                    </span>
                                  ) : (
                                    <span className="inline-flex items-center gap-1 rounded bg-rose-100 px-1.5 py-0.5 text-[10px] font-semibold text-rose-700">
                                      <HelpCircle className="h-3 w-3" /> Chưa định danh
                                    </span>
                                  )}
                                  <span className="text-[11px] text-slate-400">
                                    Khuôn mặt #{match.faceIndex + 1}
                                  </span>
                                </div>

                                <p className="mt-1 font-medium text-slate-800">
                                  {isUncertain
                                    ? info?.fullName ||
                                      match.studentCode ||
                                      `Học viên #${match.externalStudentId}`
                                    : 'Không khớp với học viên nào trong lớp'}
                                </p>
                              </div>

                              {isUncertain && stuId && onManualConfirmStudent && (
                                <button
                                  type="button"
                                  disabled={isConfirmed || isConfirming}
                                  onClick={() => handleConfirmUncertain(match)}
                                  className={`shrink-0 rounded-lg px-2.5 py-1.5 text-[11px] font-semibold transition ${
                                    isConfirmed
                                      ? 'bg-emerald-100 text-emerald-700'
                                      : 'bg-amber-600 text-white hover:bg-amber-500 disabled:opacity-50'
                                  }`}
                                >
                                  {isConfirming
                                    ? 'Đang lưu...'
                                    : isConfirmed
                                    ? 'Đã xác nhận'
                                    : 'Xác nhận có mặt'}
                                </button>
                              )}
                            </div>
                          </div>
                        );
                      })}
                    </div>
                  )}
                </div>
              </div>
            )}
          </div>
        </div>

        {/* Footer */}
        <div className="flex items-center justify-between border-t border-slate-100 bg-slate-50/70 px-6 py-3.5">
          <p className="text-[11px] text-slate-400">
            {result?.requestId ? `Trace ID: ${result.requestId}` : 'Ngưỡng khớp tự động: ≥ 55%'}
          </p>
          <div className="flex items-center gap-2.5">
            <button
              type="button"
              onClick={onClose}
              disabled={scanning}
              className="rounded-xl border border-slate-200 bg-white px-4 py-2 text-xs font-medium text-slate-700 transition hover:bg-slate-50 disabled:opacity-50"
            >
              Đóng
            </button>
            <button
              type="button"
              onClick={handleRecognize}
              disabled={!imageFile || scanning}
              className="inline-flex items-center gap-2 rounded-xl bg-indigo-600 px-4 py-2 text-xs font-semibold text-white shadow-xs transition hover:bg-indigo-500 disabled:cursor-not-allowed disabled:opacity-50"
            >
              {scanning ? (
                <>
                  <Loader2 className="h-3.5 w-3.5 animate-spin" />
                  Đang quét lớp học...
                </>
              ) : (
                <>
                  <UserCheck className="h-3.5 w-3.5" />
                  {result ? 'Quét lại ảnh này' : 'Bắt đầu nhận diện'}
                </>
              )}
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};