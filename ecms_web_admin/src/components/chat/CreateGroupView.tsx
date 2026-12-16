// src/components/chat/CreateGroupView.tsx
import { useEffect, useMemo, useState } from 'react';
import {
  FaBook,
  FaCheckCircle,
  FaSearch,
  FaSpinner,
  FaTimes,
  FaUsers,
} from 'react-icons/fa';
import { useAuth } from '@/hooks/useAuth';
import { courseApi } from '@/services/api/course';
import type { CourseResponse } from '@/services/types/course/course';
import type {
  ChatConversationDetailResponse,
  ChatConversationResponse,
  ChatUserSearchResponse,
} from '@/services/types/chat';
import UserPicker from './UserPicker';

type CreateMode = 'custom' | 'course';

interface Props {
  /** Gọi API tạo nhóm thường (GROUP) — useChat().createGroupConversation */
  onCreate: (
    name: string,
    memberAccountIds: number[],
  ) => Promise<ChatConversationDetailResponse>;
  /** Gọi API tạo / mở nhóm chat theo khóa học — useChat().openCourseGroupConversation */
  onCreateCourseGroup?: (
    courseId: number,
  ) => Promise<ChatConversationDetailResponse>;
  /** Danh sách hội thoại hiện có để nhận biết khóa học nào đã có nhóm */
  existingConversations?: ChatConversationResponse[];
  /** Điều hướng sau khi tạo / mở xong */
  onCreated: (conversation: ChatConversationDetailResponse) => void;
}

const extractErrorMessage = (err: unknown, fallback: string): string => {
  const e = err as {
    response?: { data?: { message?: string } };
    message?: string;
  };
  return e?.response?.data?.message || e?.message || fallback;
};

const CreateGroupView = ({
  onCreate,
  onCreateCourseGroup,
  existingConversations = [],
  onCreated,
}: Props) => {
  const { user, isInstructor } = useAuth();
  const showCourseSection = isInstructor() && Boolean(onCreateCourseGroup);

  const [mode, setMode] = useState<CreateMode>('custom');

  // ── State tạo nhóm thường ──────────────────────────────────────
  const [name, setName] = useState('');
  const [selected, setSelected] = useState<ChatUserSearchResponse[]>([]);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  // ── State tạo nhóm theo khóa học (Giảng viên) ─────────────────
  const [courses, setCourses] = useState<CourseResponse[]>([]);
  const [loadingCourses, setLoadingCourses] = useState(false);
  const [coursesLoaded, setCoursesLoaded] = useState(false);
  const [courseKeyword, setCourseKeyword] = useState('');
  const [creatingCourseId, setCreatingCourseId] = useState<number | null>(null);
  const [courseError, setCourseError] = useState<string | null>(null);

  const selectedIds = selected.map((u) => u.accountId);
  const canSubmit = name.trim().length > 0 && selected.length > 0 && !submitting;

  // Map courseId -> conversation hiện có (nếu khóa đó đã từng tạo nhóm chat)
  const existingCourseGroupMap = useMemo(() => {
    const map = new Map<number, ChatConversationResponse>();
    for (const c of existingConversations) {
      if (c.conversationType === 'GROUP' && c.courseId != null) {
        map.set(c.courseId, c);
      }
    }
    return map;
  }, [existingConversations]);

  // Tải danh sách "Khóa học của tôi" khi giảng viên chuyển sang tab Khóa học
  useEffect(() => {
    if (!showCourseSection || mode !== 'course' || coursesLoaded) return;

    let cancelled = false;
    const loadMyCourses = async () => {
      setLoadingCourses(true);
      setCourseError(null);
      try {
        const authUser = user as {
          teacherId?: number;
          instructorId?: number;
          accountId?: number;
        } | null;
        const teacherId =
          authUser?.teacherId ?? authUser?.instructorId ?? authUser?.accountId;

        const params: Record<string, unknown> = { page: 0, size: 100 };
        if (teacherId != null) {
          params.teacherId = teacherId;
        }

        const pageData = await courseApi.search(params);
        if (cancelled) return;

        const list = (pageData?.content ?? []).filter(
          (c) => c.status !== 'CANCELLED',
        );
        setCourses(list);
        setCoursesLoaded(true);
      } catch (err) {
        if (!cancelled) {
          setCourseError(
            extractErrorMessage(err, 'Không tải được danh sách khóa học'),
          );
        }
      } finally {
        if (!cancelled) setLoadingCourses(false);
      }
    };

    void loadMyCourses();
    return () => {
      cancelled = true;
    };
  }, [showCourseSection, mode, coursesLoaded, user]);

  const filteredCourses = useMemo(() => {
    const kw = courseKeyword.trim().toLowerCase();
    if (!kw) return courses;
    return courses.filter(
      (c) =>
        c.title.toLowerCase().includes(kw) ||
        (c.code || '').toLowerCase().includes(kw),
    );
  }, [courses, courseKeyword]);

  const toggle = (u: ChatUserSearchResponse) => {
    setError(null);
    setSelected((prev) =>
      prev.some((x) => x.accountId === u.accountId)
        ? prev.filter((x) => x.accountId !== u.accountId)
        : [...prev, u],
    );
  };

  const handleSubmit = async () => {
    if (!canSubmit) {
      setError(
        name.trim().length === 0
          ? 'Vui lòng nhập tên nhóm'
          : 'Vui lòng chọn ít nhất 1 thành viên',
      );
      return;
    }
    setSubmitting(true);
    setError(null);
    try {
      const conv = await onCreate(name.trim(), selectedIds);
      setName('');
      setSelected([]);
      onCreated(conv);
    } catch (err) {
      setError(extractErrorMessage(err, 'Không thể tạo nhóm chat'));
    } finally {
      setSubmitting(false);
    }
  };

  const handleCreateForCourse = async (course: CourseResponse) => {
    if (!onCreateCourseGroup || creatingCourseId !== null) return;
    setCreatingCourseId(course.id);
    setCourseError(null);
    try {
      const conv = await onCreateCourseGroup(course.id);
      onCreated(conv);
    } catch (err) {
      setCourseError(
        extractErrorMessage(err, 'Không thể tạo nhóm chat cho khóa học này'),
      );
    } finally {
      setCreatingCourseId(null);
    }
  };

  const tabClass = (active: boolean) =>
    `flex h-7 flex-1 items-center justify-center gap-1.5 rounded-lg border-0 bg-transparent text-[11.5px] font-semibold transition-all ${
      active
        ? 'bg-white text-brand-700 shadow-[0_1px_3px_rgba(15,23,42,0.12)]'
        : 'text-slate-500 hover:text-slate-700'
    }`;

  return (
    <div className="flex min-h-0 flex-1 flex-col bg-white">
      {/* Thanh chuyển chế độ cho Giảng viên */}
      {showCourseSection && (
        <div className="shrink-0 border-b border-slate-100 px-3 pb-2 pt-2.5">
          <div className="flex gap-0.5 rounded-xl bg-slate-100 p-[3px]">
            <button
              type="button"
              onClick={() => setMode('custom')}
              className={tabClass(mode === 'custom')}
            >
              <FaUsers size={11} /> Nhóm tùy chọn
            </button>
            <button
              type="button"
              onClick={() => setMode('course')}
              className={tabClass(mode === 'course')}
            >
              <FaBook size={10} /> Khóa học của tôi
            </button>
          </div>
        </div>
      )}

      {/* ════════ CHẾ ĐỘ 1: TẠO NHÓM THƯỜNG ════════ */}
      {mode === 'custom' && (
        <>
          <div className="shrink-0 border-b border-slate-100 px-3 pb-2.5 pt-2.5">
            <label className="mb-1 block text-[10.5px] font-bold text-slate-500">
              Tên nhóm <span className="text-rose-500">*</span>
            </label>
            <div className="relative">
              <FaUsers
                size={11}
                className="pointer-events-none absolute left-2.5 top-1/2 -translate-y-1/2 text-slate-400"
              />
              <input
                type="text"
                value={name}
                onChange={(e) => {
                  setName(e.target.value);
                  setError(null);
                }}
                onKeyDown={(e) => {
                  if (e.key === 'Enter' && canSubmit) void handleSubmit();
                }}
                maxLength={255}
                autoFocus
                placeholder="VD: Nhóm K12 - Luyện đề"
                className="h-9 w-full rounded-[10px] border border-slate-200 bg-slate-50 pl-8 pr-2.5 text-xs text-slate-700 outline-none transition placeholder:text-slate-400 focus:border-brand focus:bg-white focus:ring-[3px] focus:ring-brand/15"
              />
            </div>

            {selected.length > 0 && (
              <div className="mt-2 flex max-h-[76px] flex-wrap gap-1 overflow-y-auto">
                <span className="self-center text-[10.5px] font-semibold text-slate-500">
                  Đã chọn {selected.length}:
                </span>
                {selected.map((u) => (
                  <span
                    key={u.accountId}
                    className="inline-flex items-center gap-1 rounded-full bg-brand/10 py-0.5 pl-2 pr-1 text-[10.5px] font-semibold leading-4 text-brand-700"
                  >
                    <span className="max-w-[120px] truncate">
                      {u.fullName || u.email || `User #${u.accountId}`}
                    </span>
                    <button
                      type="button"
                      onClick={() =>
                        setSelected((prev) =>
                          prev.filter((x) => x.accountId !== u.accountId),
                        )
                      }
                      className="rounded-full border-0 bg-transparent p-0.5 transition-colors hover:bg-brand/20"
                      title="Bỏ chọn"
                    >
                      <FaTimes size={8} />
                    </button>
                  </span>
                ))}
              </div>
            )}
          </div>

          <UserPicker
            selectedIds={selectedIds}
            onToggle={toggle}
            placeholder="Tìm người để thêm vào nhóm..."
            idleHint="Nhập ít nhất 2 ký tự để tìm thành viên"
          />

          <div className="shrink-0 border-t border-slate-200 bg-white px-3 pb-3 pt-2.5">
            {error && (
              <div className="mb-1.5 text-[11px] font-semibold text-rose-500">
                {error}
              </div>
            )}
            <button
              type="button"
              onClick={handleSubmit}
              disabled={!canSubmit}
              className="inline-flex h-9 w-full cursor-pointer items-center justify-center gap-2 rounded-xl border-0 !bg-brand px-3 text-xs font-bold !text-white shadow-sm transition-colors hover:!bg-brand-600 disabled:cursor-not-allowed disabled:opacity-45"
            >
              {submitting ? (
                <FaSpinner className="animate-spin" size={12} />
              ) : (
                <FaUsers size={12} />
              )}
              <span>
                Tạo nhóm
                {selected.length > 0 ? ` (${selected.length} thành viên)` : ''}
              </span>
            </button>
          </div>
        </>
      )}

      {/* ════════ CHẾ ĐỘ 2: TẠO NHÓM THEO KHÓA HỌC CỦA TÔI ════════ */}
      {mode === 'course' && showCourseSection && (
        <div className="flex min-h-0 flex-1 flex-col">
          <div className="shrink-0 border-b border-slate-100 px-3 pb-2.5 pt-2.5">
            <div className="mb-2 rounded-xl border border-brand/15 bg-brand/5 px-2.5 py-2 text-[11px] leading-relaxed text-slate-600">
              Chọn khóa học bên dưới — hệ thống sẽ{' '}
              <span className="font-semibold text-brand-700">
                tự động tạo nhóm và thêm giảng viên cùng toàn bộ học viên
              </span>{' '}
              của lớp vào phòng chat.
            </div>

            <div className="relative">
              <FaSearch
                size={11}
                className="pointer-events-none absolute left-2.5 top-1/2 -translate-y-1/2 text-slate-400"
              />
              <input
                type="text"
                value={courseKeyword}
                onChange={(e) => setCourseKeyword(e.target.value)}
                placeholder="Tìm theo tên hoặc mã khóa học..."
                className="h-9 w-full rounded-[10px] border border-slate-200 bg-slate-50 pl-8 pr-2.5 text-xs text-slate-700 outline-none transition placeholder:text-slate-400 focus:border-brand focus:bg-white focus:ring-[3px] focus:ring-brand/15"
              />
            </div>
          </div>

          {courseError && (
            <div className="shrink-0 border-b border-rose-100 bg-rose-50 px-3 py-1.5 text-[11px] font-semibold text-rose-600">
              {courseError}
            </div>
          )}

          <div className="min-h-0 flex-1 overflow-y-auto px-3 py-2">
            {loadingCourses ? (
              <div className="flex items-center justify-center gap-2 py-8 text-xs text-slate-400">
                <FaSpinner className="animate-spin" size={13} />
                <span>Đang tải khóa học của bạn...</span>
              </div>
            ) : filteredCourses.length === 0 ? (
              <div className="py-8 text-center text-xs text-slate-400">
                {courseKeyword.trim()
                  ? 'Không tìm thấy khóa học phù hợp'
                  : 'Bạn chưa phụ trách khóa học nào'}
              </div>
            ) : (
              <div className="flex flex-col gap-1.5">
                {filteredCourses.map((course) => {
                  const isCreating = creatingCourseId === course.id;
                  const alreadyExists = existingCourseGroupMap.has(course.id);

                  return (
                    <div
                      key={course.id}
                      className="flex items-center gap-2.5 rounded-xl border border-slate-200/80 bg-white p-2.5 transition-colors hover:border-brand/30 hover:bg-slate-50/70"
                    >
                      <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-brand/10 text-base">
                        📚
                      </div>

                      <div className="min-w-0 flex-1">
                        <div
                          className="truncate text-[12.5px] font-semibold text-slate-800"
                          title={course.title}
                        >
                          {course.title}
                        </div>
                        <div className="mt-0.5 flex flex-wrap items-center gap-1.5 text-[10.5px] text-slate-500">
                          {course.code && (
                            <span className="rounded bg-slate-100 px-1.5 py-0.2 font-mono font-medium text-slate-600">
                              {course.code}
                            </span>
                          )}
                          <span>{course.currentStudents ?? 0} học viên</span>
                          {alreadyExists && (
                            <span className="inline-flex items-center gap-0.5 font-semibold text-emerald-600">
                              <FaCheckCircle size={9} /> Đã có nhóm
                            </span>
                          )}
                        </div>
                      </div>

                      <button
                        type="button"
                        disabled={creatingCourseId !== null}
                        onClick={() => void handleCreateForCourse(course)}
                        className={`inline-flex h-8 shrink-0 cursor-pointer items-center gap-1.5 rounded-lg border-0 px-2.5 text-[11px] font-bold transition-colors disabled:cursor-not-allowed disabled:opacity-50 ${
                          alreadyExists
                            ? 'bg-slate-100 text-slate-700 hover:bg-slate-200'
                            : '!bg-brand !text-white hover:!bg-brand-600'
                        }`}
                        title={
                          alreadyExists
                            ? 'Đồng bộ thành viên và mở nhóm chat của khóa học'
                            : 'Tạo nhóm chat và tự động thêm giảng viên + học viên'
                        }
                      >
                        {isCreating ? (
                          <FaSpinner className="animate-spin" size={11} />
                        ) : (
                          <FaUsers size={11} />
                        )}
                        <span>{alreadyExists ? 'Mở nhóm' : 'Tạo nhóm'}</span>
                      </button>
                    </div>
                  );
                })}
              </div>
            )}
          </div>
        </div>
      )}
    </div>
  );
};

export default CreateGroupView;