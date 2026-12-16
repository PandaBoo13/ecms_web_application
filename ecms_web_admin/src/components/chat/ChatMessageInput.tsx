// src/components/chat/ChatMessageInput.tsx
import { useEffect, useRef, useState } from 'react';
import type { ChangeEvent, KeyboardEvent } from 'react';
import {
  FaFileAlt,
  FaImage,
  FaLock,
  FaPaperclip,
  FaPaperPlane,
  FaReply,
  FaSpinner,
  FaTimes,
} from 'react-icons/fa';
import api from '../../services/api/axiosConfig';
import type {
  ChatMessageResponse,
  MessageType,
  SendMessageAttachmentInput,
  SendMessageRequest,
} from '../../services/types/chat';

interface Props {
  onSend: (payload: SendMessageRequest) => void | Promise<void>;
  onTyping?: () => void;
  disabled?: boolean;
  disabledReason?: string;
  replyingTo?: ChatMessageResponse | null;
  onCancelReply?: () => void;
  /** Tuỳ chọn override hàm upload file mặc định (/api/files/upload) */
  onUploadFile?: (file: File) => Promise<SendMessageAttachmentInput>;
}

const MAX_LENGTH = 10000;
const MAX_FILES = 10;

const detectMessageType = (
  attachments: SendMessageAttachmentInput[],
): MessageType => {
  if (attachments.length === 0) return 'TEXT';
  const firstMime = attachments[0].mimeType || '';
  if (firstMime.startsWith('image/')) return 'IMAGE';
  if (firstMime.startsWith('video/')) return 'VIDEO';
  if (firstMime.startsWith('audio/')) return 'AUDIO';
  return 'FILE';
};

const defaultUploadFile = async (
  file: File,
): Promise<SendMessageAttachmentInput> => {
  const formData = new FormData();
  formData.append('file', file);
  const res = await api.post('/api/files/upload', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
  });
  const body = res?.data?.data ?? res?.data;
  const fileUrl: string =
    typeof body === 'string' ? body : body?.fileUrl || body?.url || '';

  if (!fileUrl) {
    throw new Error(`Không lấy được URL sau khi tải lên ${file.name}`);
  }

  const ext = file.name.includes('.')
    ? file.name.split('.').pop()?.toLowerCase()
    : undefined;

  return {
    fileUrl,
    fileName: file.name,
    fileSize: file.size,
    mimeType: file.type || undefined,
    fileFormat: ext,
  };
};

const ChatMessageInput = ({
  onSend,
  onTyping,
  disabled = false,
  disabledReason,
  replyingTo,
  onCancelReply,
  onUploadFile = defaultUploadFile,
}: Props) => {
  const [text, setText] = useState('');
  const [attachments, setAttachments] = useState<SendMessageAttachmentInput[]>([]);
  const [uploading, setUploading] = useState(false);
  const [uploadError, setUploadError] = useState<string | null>(null);
  const [sending, setSending] = useState(false);

  const areaRef = useRef<HTMLTextAreaElement>(null);
  const fileInputRef = useRef<HTMLInputElement>(null);

  // Auto-resize (1 → 4 dòng)
  useEffect(() => {
    const el = areaRef.current;
    if (!el) return;
    el.style.height = 'auto';
    el.style.height = `${Math.min(el.scrollHeight, 96)}px`;
  }, [text]);

  // Focus ô nhập khi bấm Reply
  useEffect(() => {
    if (replyingTo && !disabled) {
      areaRef.current?.focus();
    }
  }, [replyingTo, disabled]);

  const handleFileChange = async (e: ChangeEvent<HTMLInputElement>) => {
    const files = Array.from(e.target.files || []);
    e.target.value = '';
    if (files.length === 0) return;

    const remaining = MAX_FILES - attachments.length;
    if (remaining <= 0) {
      setUploadError(`Chỉ đính kèm tối đa ${MAX_FILES} tệp mỗi lần gửi`);
      return;
    }

    const batch = files.slice(0, remaining);
    setUploading(true);
    setUploadError(null);
    try {
      const uploaded = await Promise.all(batch.map((f) => onUploadFile(f)));
      setAttachments((prev) => [...prev, ...uploaded]);
    } catch (err: any) {
      setUploadError(
        err?.response?.data?.message ||
          err?.message ||
          'Tải tệp đính kèm thất bại',
      );
    } finally {
      setUploading(false);
    }
  };

  const removeAttachment = (index: number) => {
    setAttachments((prev) => prev.filter((_, idx) => idx !== index));
  };

  const canSubmit =
    !disabled &&
    !sending &&
    !uploading &&
    (text.trim().length > 0 || attachments.length > 0);

  const submit = async () => {
    if (!canSubmit) return;
    const trimmed = text.trim();

    const messageType = detectMessageType(attachments);
    const first = attachments[0];

    const payload: SendMessageRequest = {
      messageType,
      content: trimmed || undefined,
      fileUrl: first?.fileUrl,
      fileName: first?.fileName,
      fileSize: first?.fileSize,
      mimeType: first?.mimeType,
      fileFormat: first?.fileFormat,
      attachments: attachments.length > 0 ? attachments : undefined,
      replyToMessageId: replyingTo?.id,
    };

    setSending(true);
    try {
      await onSend(payload);
      setText('');
      setAttachments([]);
      setUploadError(null);
      onCancelReply?.();
    } catch {
      // Lỗi đã được xử lý ở tầng hook — giữ nội dung & file để gửi lại
    } finally {
      setSending(false);
    }
  };

  const handleKeyDown = (e: KeyboardEvent<HTMLTextAreaElement>) => {
    if (e.key !== 'Enter' || e.shiftKey) return;
    // Không gửi khi đang gõ IME (tiếng Việt/Trung/Nhật)
    if (e.nativeEvent.isComposing) return;
    e.preventDefault();
    void submit();
  };

  const replySenderName =
    replyingTo?.sender?.fullName ||
    replyingTo?.sender?.email ||
    'Ai đó';

  return (
    <form
      onSubmit={(e) => {
        e.preventDefault();
        void submit();
      }}
      className="flex shrink-0 flex-col border-t border-slate-200 bg-white px-3 pb-2.5 pt-2"
    >
      {replyingTo && (
        <div className="mb-1.5 flex items-start gap-1.5 rounded-[7px] border-l-2 border-brand bg-slate-50 px-2 py-1.5">
          <FaReply size={10} className="mt-0.5 shrink-0 text-brand-700" />
          <div className="min-w-0 flex-1">
            <div className="text-[10px] font-bold leading-[13px] text-brand-700">
              Trả lời {replySenderName}
            </div>
            <div className="truncate text-[11px] leading-[15px] text-slate-500">
              {replyingTo.isDeleted
                ? 'Tin nhắn đã bị xóa'
                : replyingTo.content ||
                  replyingTo.fileName ||
                  `[${replyingTo.messageType}]`}
            </div>
          </div>
          <button
            type="button"
            onClick={onCancelReply}
            className="shrink-0 border-0 bg-transparent p-0.5 text-slate-400 transition-colors hover:text-rose-500"
            title="Huỷ trả lời"
          >
            <FaTimes size={10} />
          </button>
        </div>
      )}

      {attachments.length > 0 && (
        <div className="mb-1.5 flex flex-wrap gap-1.5">
          {attachments.map((att, idx) => {
            const isImg = att.mimeType?.startsWith('image/');
            return (
              <div
                key={`${att.fileUrl}-${idx}`}
                className="inline-flex max-w-[190px] items-center gap-1.5 rounded-lg border border-slate-200 bg-slate-50 px-2 py-1 text-[11px] text-slate-700"
              >
                {isImg ? (
                  <FaImage size={11} className="shrink-0 text-brand" />
                ) : (
                  <FaFileAlt size={11} className="shrink-0 text-slate-500" />
                )}
                <span className="truncate font-medium">
                  {att.fileName || `Tệp #${idx + 1}`}
                </span>
                <button
                  type="button"
                  onClick={() => removeAttachment(idx)}
                  className="shrink-0 border-0 bg-transparent p-0.5 text-slate-400 hover:text-rose-500"
                  title="Gỡ tệp"
                >
                  <FaTimes size={9} />
                </button>
              </div>
            );
          })}
        </div>
      )}

      {uploadError && (
        <div className="mb-1.5 text-[11px] font-medium text-rose-500">
          {uploadError}
        </div>
      )}

      {disabled && disabledReason && (
        <div className="mb-1.5 flex items-start gap-1.5 rounded-[7px] border border-amber-200 bg-amber-50 px-2 py-1.5 text-[11px] leading-[15px] text-amber-700">
          <FaLock size={10} className="mt-0.5 shrink-0" />
          <span>{disabledReason}</span>
        </div>
      )}

      {text.length > MAX_LENGTH - 1000 && (
        <div className="mb-1 text-right text-[10px] text-amber-600">
          {text.length}/{MAX_LENGTH}
        </div>
      )}

      <div className="flex items-end gap-2">
        <input
          ref={fileInputRef}
          type="file"
          multiple
          onChange={handleFileChange}
          className="hidden"
          disabled={disabled || sending || uploading}
        />

        <button
          type="button"
          onClick={() => fileInputRef.current?.click()}
          disabled={disabled || sending || uploading || attachments.length >= MAX_FILES}
          className="inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-slate-200 bg-white text-slate-500 transition-colors hover:border-brand hover:text-brand disabled:cursor-not-allowed disabled:opacity-45"
          title="Đính kèm tệp hoặc hình ảnh"
        >
          {uploading ? (
            <FaSpinner className="animate-spin" size={12} />
          ) : (
            <FaPaperclip size={12} />
          )}
        </button>

        <textarea
          ref={areaRef}
          rows={1}
          value={text}
          onChange={(e) => {
            setText(e.target.value);
            onTyping?.();
          }}
          onKeyDown={handleKeyDown}
          disabled={disabled || sending}
          maxLength={MAX_LENGTH}
          placeholder={
            disabled
              ? 'Không thể gửi tin nhắn'
              : 'Nhập tin nhắn... (Shift + Enter để xuống dòng)'
          }
          className="min-h-9 max-h-24 flex-1 resize-none rounded-xl border border-slate-200 px-2.5 py-2 text-[13px] leading-[18px] text-slate-800 outline-none transition placeholder:text-slate-400 focus:border-brand focus:ring-[3px] focus:ring-brand/15 disabled:cursor-not-allowed disabled:bg-slate-50 disabled:text-slate-400"
        />

        <button
          type="submit"
          disabled={!canSubmit}
          className="inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-brand text-white transition-colors hover:bg-brand-600 disabled:cursor-not-allowed disabled:opacity-45"
          title="Gửi tin nhắn"
        >
          {sending ? (
            <FaSpinner className="animate-spin" size={12} />
          ) : (
            <FaPaperPlane size={12} />
          )}
        </button>
      </div>
    </form>
  );
};

export default ChatMessageInput;